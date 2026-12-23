package se.lexuslinkwidget.api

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

class LexusApiClientTest {

    private lateinit var server: MockWebServer

    private class InMemoryTokenStore(
        private var email: String = "lexus.driver@example.se",
        private var password: String = "secret123",
    ) : TokenStore {
        private var bundle: TokenBundle? = null
        override fun getTokenBundle(): TokenBundle? = bundle
        override fun saveTokenBundle(bundle: TokenBundle) {
            this.bundle = bundle
        }

        override fun getEmail(): String = email
        override fun getPassword(): String = password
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
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val ref = LexusCrypto.generateClientRef(LexusConstants.CLIENT_VERSION, uuid)
        assertEquals(64, ref.length)
        assertEquals(
            "655611d86676e71b47fb2011a4a687fb6c11d078a0f4324a9e7e1a02dc1ff382",
            ref,
        )
    }

    @Test
    fun seatMode_migratesLegacyLevelsToValidV2WriteModes() {
        assertEquals(SeatMode.HEATER, SeatMode.fromWire("low"))
        assertEquals(SeatMode.HEATER, SeatMode.fromWire("medium"))
        assertEquals(SeatMode.HEATER, SeatMode.fromWire("high"))
        assertEquals(SeatMode.HEATER, SeatMode.fromWire("heater"))
        assertEquals(SeatMode.VENTILATION, SeatMode.fromWire("ventilation"))
        assertEquals(SeatMode.OFF, SeatMode.fromWire("off"))
        assertEquals(SeatMode.OFF, SeatMode.fromWire(null))
        assertEquals("heater", SeatMode.HEATER.wireValue)
        assertEquals("ventilation", SeatMode.VENTILATION.wireValue)
        assertEquals(null, SeatMode.OFF.wireValue)
    }

    @Test
    fun resolveDisplayName_ignoresRawVinNicknameAndFallsBackToModel() {
        val vin = "JTJ00000000000001"
        assertEquals(
            "NX 450h+",
            LexusApiClient.resolveDisplayName(
                vin = vin,
                nickName = vin,
                modelName = "NX 450h+",
                carlineName = "NX",
            ),
        )
        assertEquals(
            "NX 350h AWD",
            LexusApiClient.resolveDisplayName(
                vin = vin,
                nickName = "jtj00000000000001",
                displayModelDescription = "NX 350h AWD",
            ),
        )
        assertEquals(
            "Lexus (000001)",
            LexusApiClient.resolveDisplayName(vin = vin, nickName = vin),
        )
        assertEquals(
            "Lexus (000001)",
            LexusApiClient.resolveDisplayName(vin = vin, nickName = "null", modelName = "null"),
        )
    }

    @Test
    fun getVehicles_treatsJsonNullRegistrationAndYearAsNull() = runTest {
        val uuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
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
                      "vin": "JTJ00000000000002",
                      "nickName": null,
                      "modelName": "NX - NG '21",
                      "modelYear": "2021",
                      "registrationNumber": null
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val baseUrl = server.url("/").toString().trimEnd('/')
        val client = LexusApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)
        val vehicles = client.getVehicles()
        assertEquals(1, vehicles.size)
        assertEquals("NX - NG '21", vehicles[0].displayName)
        assertEquals("2021", vehicles[0].modelYear)
        assertEquals(null, vehicles[0].registrationNumber)
    }

    @Test
    fun climatePayload_serializesTemperatureHeatingAndValidSeatModes() {
        val stopBody = LexusApiClient.buildClimateControlPayload("stop")
        assertEquals("stop", stopBody.getString("command"))
        assertEquals(1, stopBody.length())

        val startBody = LexusApiClient.buildClimateControlPayload(
            command = "start",
            options = ClimateStartOptions(
                temperatureC = 22.0,
                frontDefroster = true,
                rearDefogger = false,
                steeringHeater = true,
                driverSeatMode = SeatMode.HEATER,
                passengerSeatMode = SeatMode.VENTILATION,
                saveSettings = false,
            ),
        )
        assertEquals("start", startBody.getString("command"))
        assertEquals("C", startBody.getJSONObject("temperature").getString("unit"))
        assertEquals(22.0, startBody.getJSONObject("temperature").getDouble("value"), 0.001)

        val heating = startBody.getJSONObject("heatingOptions")
        assertEquals("on", heating.getString("frontDefroster"))
        assertEquals("on", heating.getString("steeringHeater"))
        assertFalse(heating.has("rearDefogger"))

        val seats = startBody.getJSONObject("seatOptions")
        assertEquals("heater", seats.getString("driverSeat"))
        assertEquals("ventilation", seats.getString("passengerSeat"))
        assertFalse(startBody.has("saveSettings"))

        val noSeatsBody = LexusApiClient.buildClimateControlPayload(
            command = "start",
            options = ClimateStartOptions(temperatureC = 21.0),
        )
        assertFalse(noSeatsBody.has("seatOptions"))
        assertFalse(noSeatsBody.has("heatingOptions"))
    }

    @Test
    fun fullLoginAndLexusCommands_sendLexusBrandHeadersAndBodies() = runTest {
        val uuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val fakeIdToken = buildFakeJwt(uuid)

        // 1) ForgeRock callbacks
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "authId": "auth-lexus-1",
                  "callbacks": [
                    {"type": "NameCallback", "output": [{"name": "prompt", "value": "User Name"}], "input": [{"name": "IDToken1", "value": ""}]},
                    {"type": "PasswordCallback", "output": [{"name": "prompt", "value": "Password"}], "input": [{"name": "IDToken2", "value": ""}]}
                  ]
                }
                """.trimIndent(),
            ),
        )
        // 2) ForgeRock tokenId
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"tokenId": "lexus-sso-token"}"""),
        )
        // 3) OAuth authorize redirect
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "com.toyota.oneapp:/oauth2Callback?code=lexus-auth-code"),
        )
        // 4) Access token exchange
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "lexus-acc-1",
                  "refresh_token": "lexus-ref-1",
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
                      "vin": "JTJCKBEZ002000001",
                      "nickName": "JTJCKBEZ002000001",
                      "modelName": "NX 450h+",
                      "modelYear": "2025",
                      "registrationNumber": "LEX123",
                      "extendedCapabilities": {
                        "doorLockUnlockCapable": true,
                        "climateCapable": true,
                        "hazardCapable": true,
                        "frontDriverSeatHeater": true,
                        "frontDriverSeatVentilation": true,
                        "steeringHeater": true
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
                """{"status": {"messages": []}, "payload": {"appRequestNo": "req-lexus-1", "returnCode": "000000"}}""",
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val store = InMemoryTokenStore()
        val client = LexusApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)

        val bundle = client.login("lexus.driver@example.se", "secret123")
        assertEquals(uuid, bundle.uuid)
        assertEquals("lexus-acc-1", bundle.accessToken)

        val vehicles = client.getVehicles()
        assertEquals(1, vehicles.size)
        assertEquals("NX 450h+", vehicles[0].displayName)
        assertTrue(vehicles[0].capabilities.doorLockUnlock)
        assertTrue(vehicles[0].capabilities.climate)
        assertTrue(vehicles[0].capabilities.hazardLights)
        assertTrue(vehicles[0].capabilities.driverSeatHeater)
        assertTrue(vehicles[0].capabilities.driverSeatVentilation)

        assertTrue(client.sendRemoteCommand("JTJCKBEZ002000001", RemoteCommandType.DOOR_LOCK).success)
        assertTrue(client.sendRemoteCommand("JTJCKBEZ002000001", RemoteCommandType.HAZARD_ON).success)
        assertTrue(
            client.startClimate(
                "JTJCKBEZ002000001",
                ClimateStartOptions(
                    temperatureC = 21.5,
                    frontDefroster = true,
                    driverSeatMode = SeatMode.HEATER,
                ),
            ).success,
        )

        // Verify auth requests
        server.takeRequest()
        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        // Verify Lexus-specific brand headers on API call
        val vehiclesReq = server.takeRequest()
        assertEquals("/v2/vehicle/guid", vehiclesReq.path)
        assertEquals("Android", vehiclesReq.getHeader("x-osname"))
        assertEquals("2.26.1", vehiclesReq.getHeader("x-appversion"))
        assertEquals(LexusCrypto.generateClientRef("2.26.1", uuid), vehiclesReq.getHeader("x-client-ref"))
        assertEquals("L", vehiclesReq.getHeader("x-brand"))
        assertEquals("L", vehiclesReq.getHeader("x-appbrand"))
        assertEquals("L", vehiclesReq.getHeader("brand"))
        assertEquals("EU", vehiclesReq.getHeader("x-region"))
        assertEquals("EU", vehiclesReq.getHeader("x-user-region"))
        assertEquals(LexusConstants.API_KEY, vehiclesReq.getHeader("x-api-key"))
        assertEquals(uuid, vehiclesReq.getHeader("x-guid"))
        assertEquals("Bearer lexus-acc-1", vehiclesReq.getHeader("authorization"))

        val lockReq = server.takeRequest()
        assertEquals("/v1/global/remote/command", lockReq.path)
        assertEquals("JTJCKBEZ002000001", lockReq.getHeader("vin"))
        val lockBody = JSONObject(lockReq.body.readUtf8())
        assertEquals("door-lock", lockBody.getString("command"))
        assertFalse(lockBody.has("beepCount"))

        val hazardReq = server.takeRequest()
        assertEquals("hazard-on", JSONObject(hazardReq.body.readUtf8()).getString("command"))

        val climateReq = server.takeRequest()
        assertEquals("/v2/remote/climate-control", climateReq.path)
        val climateBody = JSONObject(climateReq.body.readUtf8())
        assertEquals("start", climateBody.getString("command"))
        assertEquals("heater", climateBody.getJSONObject("seatOptions").getString("driverSeat"))
    }

    @Test
    fun unauthorizedResponse_triggersTokenRefreshAndRetries() = runTest {
        val uuid = "99999999-8888-7777-6666-555555555555"
        val fakeIdToken = buildFakeJwt(uuid)

        val store = InMemoryTokenStore()
        store.saveTokenBundle(
            TokenBundle(
                accessToken = "stale-token",
                refreshToken = "valid-refresh-token",
                uuid = uuid,
                expiresAtEpochMs = System.currentTimeMillis() + 300_000L,
            ),
        )

        // 1) Initial request returns 401
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthorized"}"""))
        // 2) Refresh token exchange succeeds
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "fresh-token",
                  "refresh_token": "fresh-refresh-token",
                  "id_token": "$fakeIdToken",
                  "expires_in": 3600
                }
                """.trimIndent(),
            ),
        )
        // 3) Retried command succeeds
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"status": {"messages": []}, "payload": {"returnCode": "000000"}}""",
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val client = LexusApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)

        val res = client.sendRemoteCommand("JTJCKBEZ002000001", RemoteCommandType.DOOR_UNLOCK)
        assertTrue(res.success)
        assertEquals("fresh-token", store.getTokenBundle()?.accessToken)

        val firstReq = server.takeRequest()
        assertEquals("Bearer stale-token", firstReq.getHeader("authorization"))
        val refreshReq = server.takeRequest()
        assertEquals(LexusConstants.ACCESS_TOKEN_PATH, refreshReq.path)
        val retryReq = server.takeRequest()
        assertEquals("Bearer fresh-token", retryReq.getHeader("authorization"))
    }

    @Test
    fun fetchLiveStatus_wakesClimateStatusAndParsesDuration() = runTest {
        val uuid = "77777777-8888-7777-6666-555555555555"
        val store = InMemoryTokenStore()
        store.saveTokenBundle(
            TokenBundle(
                accessToken = "valid-token",
                refreshToken = "valid-refresh",
                uuid = uuid,
                expiresAtEpochMs = System.currentTimeMillis() + 300_000L,
            ),
        )

        // 1) POST /v1/remote/refresh-climate-status
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"payload":{"returnCode":"000000"}}"""))
        // 2) POST /v1/remote/status
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"payload":{"returnCode":"000000"}}"""))
        // 3) GET /v1/vehicle/status
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"payload":{"doors":{"driver":{"lockStatus":{"status":"locked"}}}}}""",
            ),
        )
        // 4) GET /v1/vehicle/climate-status
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"payload":{"status":"stopped","duration":20,"currentTemperature":{"unit":"C","value":18.5}}}""",
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val client = LexusApiClient(store, apiBaseUrl = baseUrl, authBaseUrl = baseUrl)
        val live = client.fetchLiveStatus("JTJ00000000000001", wakeVehicle = true, wakeDelayMs = 0L)

        assertEquals(true, live.locked)
        assertEquals("stopped", live.climateStatus)
        assertEquals(20, live.climateDurationMinutes)
        assertEquals(18.5, live.currentTempC ?: 0.0, 0.001)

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
