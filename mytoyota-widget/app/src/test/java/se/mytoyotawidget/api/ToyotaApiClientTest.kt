package se.mytoyotawidget.api

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class ToyotaApiClientTest {

    private lateinit var server: MockWebServer

    private class InMemoryTokenStore(
        private var email: String = "driver@example.se",
        private var password: String = "secret123",
        private var brand: ToyotaBrand = ToyotaBrand.TOYOTA,
    ) : TokenStore {
        private var bundle: TokenBundle? = null
        override fun getTokenBundle(): TokenBundle? = bundle
        override fun saveTokenBundle(bundle: TokenBundle) {
            this.bundle = bundle
        }

        override fun getEmail(): String = email
        override fun getPassword(): String = password
        override fun getBrand(): ToyotaBrand = brand
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun generateClientRef_matchesPytoyodaHmacSha256() {
        // Expected hex verified against Python:
        // hmac.new(b"2.26.1", b"12345678-1234-1234-1234-123456789abc", hashlib.sha256).hexdigest()
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val ref = ToyotaCrypto.generateClientRef(ToyotaConstants.CLIENT_VERSION, uuid)
        assertEquals(64, ref.length)
        assertEquals(
            "655611d86676e71b47fb2011a4a687fb6c11d078a0f4324a9e7e1a02dc1ff382",
            ref,
        )
    }

    @Test
    fun resolveDisplayName_ignoresRawVinNicknameAndFallsBackToModel() {
        val vin = "SB100000000000001"
        assertEquals(
            "Corolla Touring Sports",
            ToyotaApiClient.resolveDisplayName(
                vin = vin,
                nickName = vin,
                modelName = "Corolla Touring Sports",
                carlineName = "Corolla",
            ),
        )
        assertEquals(
            "RAV4 Hybrid",
            ToyotaApiClient.resolveDisplayName(
                vin = vin,
                nickName = "sb100000000000001",
                displayModelDescription = "RAV4 Hybrid",
            ),
        )
        assertEquals(
            "Toyota (000001)",
            ToyotaApiClient.resolveDisplayName(vin = vin, nickName = vin),
        )
        assertEquals(
            "Toyota (000001)",
            ToyotaApiClient.resolveDisplayName(vin = vin, nickName = "null", modelName = "null"),
        )
    }

    @Test
    fun getVehicles_treatsJsonNullRegistrationAndYearAsNull() = runTest {
        val uuid = "11111111-2222-3333-4444-555555555555"
        val store = InMemoryTokenStore().apply {
            saveTokenBundle(
                TokenBundle(
                    accessToken = "acc-1",
                    refreshToken = "ref-1",
                    uuid = uuid,
                    expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                ),
            )
        }
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "payload": [
                    {
                      "vin": "SB100000000000002",
                      "nickName": null,
                      "modelName": "RAV4 Hybrid",
                      "modelYear": "2024",
                      "registrationNumber": null
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val baseUrl = server.url("/").toString().trimEnd('/')
        val client = ToyotaApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)
        val vehicles = client.getVehicles()
        assertEquals(1, vehicles.size)
        assertEquals("RAV4 Hybrid", vehicles[0].displayName)
        assertEquals("2024", vehicles[0].modelYear)
        assertEquals(null, vehicles[0].registrationNumber)
    }

    @Test
    fun climatePayload_serializesExactV2Format() {
        val stopBody = ToyotaApiClient.buildClimateControlPayload("stop")
        assertEquals("stop", stopBody.getString("command"))
        assertEquals(1, stopBody.length())

        val startBody = ToyotaApiClient.buildClimateControlPayload(
            command = "start",
            options = ClimateStartOptions(
                temperatureC = 22.5,
                frontDefroster = true,
                rearDefogger = false,
                steeringHeater = true,
                saveSettings = false,
            ),
        )
        assertEquals("start", startBody.getString("command"))
        assertEquals("C", startBody.getJSONObject("temperature").getString("unit"))
        assertEquals(22.5, startBody.getJSONObject("temperature").getDouble("value"), 0.001)
        val heating = startBody.getJSONObject("heatingOptions")
        assertEquals("on", heating.getString("frontDefroster"))
        assertEquals("on", heating.getString("steeringHeater"))
        assertFalse(heating.has("rearDefogger"))
        assertFalse(startBody.has("saveSettings"))
    }

    @Test
    fun fullLoginAndRemoteCommands_sendExpectedHeadersAndBodies() = runTest {
        val uuid = "11111111-2222-3333-4444-555555555555"
        val fakeIdToken = buildFakeJwt(uuid)

        // 1) ForgeRock step 1: returns username + password callbacks
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "authId": "auth-1",
                  "callbacks": [
                    {"type": "NameCallback", "output": [{"name": "prompt", "value": "User Name"}], "input": [{"name": "IDToken1", "value": ""}]},
                    {"type": "PasswordCallback", "output": [{"name": "prompt", "value": "Password"}], "input": [{"name": "IDToken2", "value": ""}]}
                  ]
                }
                """.trimIndent(),
            ),
        )
        // 2) ForgeRock step 2: returns tokenId
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"tokenId": "sso-token-xyz"}"""),
        )
        // 3) Authorize: returns 302 redirect with code
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "com.toyota.oneapp:/oauth2Callback?code=auth-code-999"),
        )
        // 4) Access token exchange
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "acc-token-1",
                  "refresh_token": "ref-token-1",
                  "id_token": "$fakeIdToken",
                  "expires_in": 3600
                }
                """.trimIndent(),
            ),
        )
        // 5) GET /v2/vehicle/guid (nickName intentionally equals VIN to test modelName fallback)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "payload": [
                    {
                      "vin": "JTMW53FV00D000001",
                      "nickName": "JTMW53FV00D000001",
                      "modelName": "RAV4 Hybrid",
                      "modelYear": "2024",
                      "registrationNumber": "ABC123",
                      "extendedCapabilities": {
                        "doorLockUnlockCapable": true,
                        "climateCapable": true,
                        "hazardCapable": true
                      }
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        // 6) POST /v1/global/remote/command (door-lock)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status": {"messages": [{"responseCode": "ONE-GLOBAL-RS-10000"}]}, "payload": {"returnCode": "000000"}}""",
            ),
        )
        // 7) POST /v1/global/remote/command (hazard-on)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status": {"messages": [{"responseCode": "ONE-GLOBAL-RS-10000"}]}}""",
            ),
        )
        // 8) POST /v2/remote/climate-control (start)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status": {"messages": []}, "payload": {"appRequestNo": "req-42", "returnCode": "000000"}}""",
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val store = InMemoryTokenStore()
        val client = ToyotaApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)

        val bundle = client.login("driver@example.se", "secret123")
        assertEquals(uuid, bundle.uuid)
        assertEquals("acc-token-1", bundle.accessToken)

        val vehicles = client.getVehicles()
        assertEquals(1, vehicles.size)
        assertEquals("RAV4 Hybrid", vehicles[0].displayName)
        assertTrue(vehicles[0].capabilities.doorLockUnlock)
        assertTrue(vehicles[0].capabilities.climate)
        assertTrue(vehicles[0].capabilities.hazardLights)

        val lockRes = client.sendRemoteCommand("JTMW53FV00D000001", RemoteCommandType.DOOR_LOCK)
        assertTrue(lockRes.success)

        val hazardRes = client.sendRemoteCommand("JTMW53FV00D000001", RemoteCommandType.HAZARD_ON)
        assertTrue(hazardRes.success)

        val climateRes = client.startClimate(
            "JTMW53FV00D000001",
            ClimateStartOptions(temperatureC = 21.0, frontDefroster = true),
        )
        assertTrue(climateRes.success)

        // Verify recorded HTTP requests
        server.takeRequest() // auth 1
        val auth2 = server.takeRequest()
        val auth2Json = JSONObject(auth2.body.readUtf8())
        assertEquals(
            "driver@example.se",
            auth2Json.getJSONArray("callbacks").getJSONObject(0).getJSONArray("input").getJSONObject(0).getString("value"),
        )
        val authzReq = server.takeRequest()
        assertEquals("iPlanetDirectoryPro=sso-token-xyz", authzReq.getHeader("Cookie"))
        val tokenReq = server.takeRequest()
        assertEquals(ToyotaConstants.TOYOTA_BASIC_AUTH, tokenReq.getHeader("Authorization"))

        val vehiclesReq = server.takeRequest()
        assertEquals("/v2/vehicle/guid", vehiclesReq.path)
        assertEquals("Android", vehiclesReq.getHeader("x-osname"))
        assertEquals("2.26.1", vehiclesReq.getHeader("x-appversion"))
        assertEquals(ToyotaCrypto.generateClientRef("2.26.1", uuid), vehiclesReq.getHeader("x-client-ref"))
        assertEquals("EU", vehiclesReq.getHeader("x-user-region"))
        assertEquals("EU", vehiclesReq.getHeader("x-region"))
        assertEquals(ToyotaConstants.API_KEY, vehiclesReq.getHeader("x-api-key"))
        assertEquals(uuid, vehiclesReq.getHeader("x-guid"))
        assertEquals("Bearer acc-token-1", vehiclesReq.getHeader("authorization"))

        val lockReq = server.takeRequest()
        assertEquals("/v1/global/remote/command", lockReq.path)
        assertEquals("JTMW53FV00D000001", lockReq.getHeader("vin"))
        val lockBody = JSONObject(lockReq.body.readUtf8())
        assertEquals("door-lock", lockBody.getString("command"))
        assertFalse(lockBody.has("beepCount"))

        val hazardReq = server.takeRequest()
        assertEquals("hazard-on", JSONObject(hazardReq.body.readUtf8()).getString("command"))

        val climateReq = server.takeRequest()
        assertEquals("/v2/remote/climate-control", climateReq.path)
        val climateBody = JSONObject(climateReq.body.readUtf8())
        assertEquals("start", climateBody.getString("command"))
        assertEquals(21.0, climateBody.getJSONObject("temperature").getDouble("value"), 0.001)
    }

    @Test
    fun fetchLiveStatus_wakesClimateStatusAndParsesDuration() = runTest {
        val uuid = "44444444-5555-6666-7777-888888888888"
        val store = InMemoryTokenStore()
        store.saveTokenBundle(
            TokenBundle(
                accessToken = "valid-token",
                refreshToken = "valid-refresh",
                uuid = uuid,
                expiresAtEpochMs = System.currentTimeMillis() + 300_000L,
            ),
        )

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"payload":{"returnCode":"000000"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"payload":{"returnCode":"000000"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"payload":{"doors":{"driver":{"lockStatus":{"status":"locked"}}}}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"payload":{"status":"stopped","duration":15,"currentTemperature":{"unit":"C","value":19.0}}}""",
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val client = ToyotaApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)
        val live = client.fetchLiveStatus("SB100000000000001", wakeVehicle = true, wakeDelayMs = 0L)

        assertEquals(true, live.locked)
        assertEquals("stopped", live.climateStatus)
        assertEquals(15, live.climateDurationMinutes)
        assertEquals(19.0, live.currentTempC ?: 0.0, 0.001)

        assertEquals("/v1/remote/refresh-climate-status", server.takeRequest().path)
        assertEquals("/v1/remote/status", server.takeRequest().path)
        assertEquals("/v1/vehicle/status", server.takeRequest().path)
        assertEquals("/v1/vehicle/climate-status", server.takeRequest().path)
    }

    private fun buildFakeJwt(uuid: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray(StandardCharsets.UTF_8))
        val payload = enc.encodeToString("""{"uuid":"$uuid","aud":"oneappsdkclient"}""".toByteArray(StandardCharsets.UTF_8))
        return "$header.$payload.sig"
    }
}
