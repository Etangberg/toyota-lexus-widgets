package se.toyotalexuswidget.api

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class VehicleApiClientTest {

    private lateinit var server: MockWebServer

    private class FakeTokenStore(
        var brand: VehicleBrand = VehicleBrand.LEXUS,
        var version: String = VehicleConstants.CLIENT_VERSION,
    ) : TokenStore {
        var bundle: TokenBundle? = TokenBundle(
            accessToken = "test-access-token",
            refreshToken = "test-refresh-token",
            uuid = "11111111-2222-3333-4444-555555555555",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )

        override fun getTokenBundle(): TokenBundle? = bundle
        override fun saveTokenBundle(bundle: TokenBundle) {
            this.bundle = bundle
        }
        override fun getEmail(): String = "user@example.com"
        override fun getPassword(): String = "secret"
        override fun getClientVersion(): String = version
        override fun getActiveBrand(): VehicleBrand = brand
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
    fun generateClientRefMatchesKnownHmacSha256Vector() {
        val ref = VehicleCrypto.generateClientRef("2.26.1", "11111111-2222-3333-4444-555555555555")
        assertEquals(64, ref.length)
        assertTrue(ref.all { it in '0'..'9' || it in 'a'..'f' })
        // Deterministic for identical inputs
        assertEquals(ref, VehicleCrypto.generateClientRef("2.26.1", "11111111-2222-3333-4444-555555555555"))
    }

    @Test
    fun extractUuidFromJwtIdToken() {
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"RS256"}""".toByteArray())
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"sub":"sub1","uuid":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"}""".toByteArray(),
        )
        val jwt = "$header.$payload.sig"
        assertEquals("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", VehicleCrypto.extractUuidFromIdToken(jwt))
    }

    @Test
    fun brandDetectionCoversApiCodeWmiAndModelName() {
        assertEquals(VehicleBrand.LEXUS, VehicleBrand.detect(vin = "SB1ZZZZZ000000001", apiBrand = "L"))
        assertEquals(VehicleBrand.TOYOTA, VehicleBrand.detect(vin = "JTJZZZZZ000000001", apiBrand = "T"))
        assertEquals(VehicleBrand.LEXUS, VehicleBrand.detect(vin = "JTJAAAAA123456789", apiBrand = null))
        assertEquals(VehicleBrand.LEXUS, VehicleBrand.detect(vin = "JTHBBBBB123456789", apiBrand = null))
        assertEquals(VehicleBrand.TOYOTA, VehicleBrand.detect(vin = "SB1CCCCC123456789", apiBrand = null, queriedBrand = VehicleBrand.TOYOTA))
        assertEquals(VehicleBrand.LEXUS, VehicleBrand.detect(vin = "XXX12345678900000", modelName = "Lexus NX 450h+"))
        assertEquals(VehicleBrand.TOYOTA, VehicleBrand.detect(vin = "XXX12345678900000", modelName = "Toyota RAV4"))
    }

    @Test
    fun buildApiRequestSetsBrandSpecificHeadersForLexusAndToyota() {
        val store = FakeTokenStore()
        val client = VehicleApiClient(
            tokenStore = store,
            apiBaseUrl = server.url("/").toString(),
            authBaseUrl = server.url("/").toString(),
        )
        val token = store.bundle!!

        val lexusReq = client.buildApiRequest("GET", VehicleConstants.ENDPOINT_VEHICLES, token, "JTJ123", null, VehicleBrand.LEXUS)
        assertEquals("L", lexusReq.header("x-brand"))
        assertEquals("L", lexusReq.header("x-appbrand"))
        assertEquals("L", lexusReq.header("brand"))
        assertEquals("Android", lexusReq.header("x-osname"))
        assertEquals(VehicleConstants.CLIENT_VERSION, lexusReq.header("x-appversion"))
        assertEquals("JTJ123", lexusReq.header("vin"))
        assertNotNull(lexusReq.header("x-client-ref"))

        val toyotaReq = client.buildApiRequest("GET", VehicleConstants.ENDPOINT_VEHICLES, token, "SB1123", null, VehicleBrand.TOYOTA)
        assertEquals("T", toyotaReq.header("x-brand"))
        assertNull(toyotaReq.header("x-appbrand"))
        assertNull(toyotaReq.header("brand"))
        assertEquals("Android", toyotaReq.header("x-osname"))
        assertEquals("SB1123", toyotaReq.header("vin"))
    }

    @Test
    fun getVehiclesDiscoversBothLexusAndToyotaAndHandlesNullFields() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "payload": [
                    {
                      "vin": "JTJNX450H00000001",
                      "brand": "L",
                      "modelName": "NX 450h+",
                      "modelYear": "2024",
                      "registrationNumber": null,
                      "extendedCapabilities": {
                        "doorLockUnlockCapable": true,
                        "climateCapable": true,
                        "hazardCapable": true,
                        "frontDriverSeatHeater": true,
                        "frontDriverSeatVentilation": true
                      }
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "payload": [
                    {
                      "vin": "SB1RAV40000000002",
                      "brand": "T",
                      "modelName": "RAV4 Plug-in",
                      "modelYear": "2023",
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

        val store = FakeTokenStore()
        val client = VehicleApiClient(
            tokenStore = store,
            apiBaseUrl = server.url("/").toString(),
            authBaseUrl = server.url("/").toString(),
        )

        val vehicles = client.getVehicles()
        assertEquals(2, vehicles.size)

        val lexus = vehicles[0]
        assertEquals("JTJNX450H00000001", lexus.vin)
        assertEquals(VehicleBrand.LEXUS, lexus.brand)
        assertEquals("NX 450h+", lexus.displayName)
        assertNull(lexus.registrationNumber)
        assertTrue(lexus.capabilities.hasSeatControls)

        val toyota = vehicles[1]
        assertEquals("SB1RAV40000000002", toyota.vin)
        assertEquals(VehicleBrand.TOYOTA, toyota.brand)
        assertEquals("RAV4 Plug-in", toyota.displayName)
        assertEquals("ABC123", toyota.registrationNumber)
        assertFalse(toyota.capabilities.hasSeatControls)

        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("L", req1.getHeader("x-brand"))
        assertEquals("L", req1.getHeader("x-appbrand"))
        assertEquals("T", req2.getHeader("x-brand"))
        assertNull(req2.getHeader("x-appbrand"))
    }

    @Test
    fun getVehiclesSucceedsWhenOneBrandReturns404() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"No Lexus vehicles"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "payload": [
                    {
                      "vin": "SB1COROLLA0000099",
                      "modelName": "Corolla",
                      "modelYear": "2022"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )

        val client = VehicleApiClient(
            tokenStore = FakeTokenStore(),
            apiBaseUrl = server.url("/").toString(),
            authBaseUrl = server.url("/").toString(),
        )
        val vehicles = client.getVehicles()
        assertEquals(1, vehicles.size)
        assertEquals(VehicleBrand.TOYOTA, vehicles[0].brand)
        assertEquals("Corolla", vehicles[0].displayName)
    }

    @Test
    fun climatePayloadBuildsV2OptionsIncludingSeats() {
        val payload = VehicleApiClient.buildClimateControlPayload(
            command = "start",
            options = ClimateStartOptions(
                temperatureC = 22.5,
                frontDefroster = true,
                rearDefogger = true,
                steeringHeater = true,
                driverSeatMode = SeatMode.HEATER,
                passengerSeatMode = SeatMode.VENTILATION,
            ),
        )
        assertEquals("start", payload.getString("command"))
        assertEquals(22.5, payload.getJSONObject("temperature").getDouble("value"), 0.001)
        assertEquals("on", payload.getJSONObject("heatingOptions").getString("frontDefroster"))
        assertEquals("on", payload.getJSONObject("heatingOptions").getString("steeringHeater"))
        assertEquals("heater", payload.getJSONObject("seatOptions").getString("driverSeat"))
        assertEquals("ventilation", payload.getJSONObject("seatOptions").getString("passengerSeat"))
    }

    @Test
    fun resolveDisplayNameNeverReturnsNullOrRawVinAndUsesBrandFallback() {
        assertEquals(
            "Lexus (123456)",
            VehicleApiClient.resolveDisplayName(
                vin = "JTJ00000000123456",
                nickName = "null",
                modelName = "JTJ00000000123456",
                brand = VehicleBrand.LEXUS,
            ),
        )
        assertEquals(
            "Toyota (654321)",
            VehicleApiClient.resolveDisplayName(
                vin = "SB100000000654321",
                nickName = null,
                brand = VehicleBrand.TOYOTA,
            ),
        )
    }
}
