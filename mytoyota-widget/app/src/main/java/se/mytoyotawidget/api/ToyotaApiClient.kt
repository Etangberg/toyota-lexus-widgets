package se.mytoyotawidget.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

interface TokenStore {
    fun getTokenBundle(): TokenBundle?
    fun saveTokenBundle(bundle: TokenBundle)
    fun getEmail(): String
    fun getPassword(): String
    fun getBrand(): ToyotaBrand
    fun getClientVersion(): String = ToyotaConstants.CLIENT_VERSION
}

class ToyotaApiClient(
    private val tokenStore: TokenStore,
    private val apiBaseUrl: String = ToyotaConstants.DEFAULT_API_BASE_URL,
    private val authBaseUrl: String = ToyotaConstants.DEFAULT_AUTH_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    private val noRedirectClient: OkHttpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val RETRY_BACKOFFS_MS = longArrayOf(2_000L, 4_000L, 8_000L)

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        internal fun fillAuthCallbacks(
            currentData: JSONObject,
            username: String,
            password: String,
        ): JSONObject {
            val callbacks = currentData.optJSONArray("callbacks") ?: return currentData
            for (i in 0 until callbacks.length()) {
                val cb = callbacks.getJSONObject(i)
                val type = cb.optString("type", "")
                val outputs = cb.optJSONArray("output")
                val inputs = cb.optJSONArray("input")
                val firstOutput = outputs?.optJSONObject(0)?.optString("value", "") ?: ""

                when {
                    type == "NameCallback" && firstOutput == "User Name" -> {
                        inputs?.optJSONObject(0)?.put("value", username)
                    }
                    type == "PasswordCallback" -> {
                        inputs?.optJSONObject(0)?.put("value", password)
                    }
                    type == "TextOutputCallback" && firstOutput.equals("User Not Found", ignoreCase = true) -> {
                        throw ToyotaAuthException("Account not found. Check your MyToyota email address.")
                    }
                }
            }
            return currentData
        }

        internal fun buildClimateControlPayload(
            command: String,
            options: ClimateStartOptions? = null,
            includeHeating: Boolean = true,
        ): JSONObject {
            val root = JSONObject()
            root.put("command", command)
            if (command == "start" && options != null) {
                val tempObj = JSONObject()
                tempObj.put("unit", "C")
                tempObj.put("value", options.temperatureC)
                root.put("temperature", tempObj)

                if (includeHeating) {
                    val heating = JSONObject()
                    if (options.frontDefroster) heating.put("frontDefroster", "on")
                    if (options.rearDefogger) heating.put("rearDefogger", "on")
                    if (options.steeringHeater) heating.put("steeringHeater", "on")
                    if (heating.length() > 0) {
                        root.put("heatingOptions", heating)
                    }
                }

                if (options.saveSettings) {
                    root.put("saveSettings", true)
                }
            }
            return root
        }

        internal fun resolveDisplayName(
            vin: String,
            nickName: String? = null,
            modelName: String? = null,
            displayModelDescription: String? = null,
            carlineName: String? = null,
            modelDescription: String? = null,
        ): String {
            val candidates = listOf(
                nickName,
                modelName,
                displayModelDescription,
                carlineName,
                modelDescription,
            )
            return candidates
                .mapNotNull { it?.trim() }
                .firstOrNull {
                    it.isNotBlank() &&
                        !it.equals("null", ignoreCase = true) &&
                        !it.equals(vin, ignoreCase = true)
                }
                ?: "Toyota (${vin.takeLast(6)})"
        }

        internal fun JSONObject.optCleanString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            val raw = optString(key, "").trim()
            return raw.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        }

        internal fun buildRemoteCommandPayload(
            command: RemoteCommandType,
            beepCount: Int = 0,
        ): JSONObject = JSONObject().apply {
            put("command", command.wireValue)
            if (beepCount > 0) {
                put("beepCount", beepCount)
            }
        }
    }

    suspend fun login(
        email: String,
        password: String,
        brand: ToyotaBrand = ToyotaBrand.TOYOTA,
    ): TokenBundle = withContext(Dispatchers.IO) {
        val tokenId = performForgeRockAuthentication(email, password)
        val authCode = performAuthorization(tokenId)
        val bundle = exchangeAuthCodeForTokens(authCode)
        tokenStore.saveTokenBundle(bundle)
        bundle
    }

    suspend fun ensureValidToken(forceRefresh: Boolean = false): TokenBundle =
        withContext(Dispatchers.IO) {
            val current = tokenStore.getTokenBundle()
            if (!forceRefresh && current != null && current.isValid()) {
                return@withContext current
            }

            if (current != null && current.refreshToken.isNotBlank()) {
                try {
                    val refreshed = refreshAccessToken(current.refreshToken)
                    tokenStore.saveTokenBundle(refreshed)
                    return@withContext refreshed
                } catch (_: ToyotaAuthException) {
                    // Fall back to full username/password login below.
                }
            }

            val email = tokenStore.getEmail()
            val password = tokenStore.getPassword()
            if (email.isBlank() || password.isBlank()) {
                throw ToyotaAuthException("Not signed in. Open the MyToyota Widget app to sign in.")
            }

            login(email, password, tokenStore.getBrand())
        }

    suspend fun getVehicles(): List<VehicleSummary> = withContext(Dispatchers.IO) {
        val json = requestJson("GET", ToyotaConstants.ENDPOINT_VEHICLES)
        val payload = json.optJSONArray("payload") ?: JSONArray()
        val result = mutableListOf<VehicleSummary>()

        for (i in 0 until payload.length()) {
            val v = payload.optJSONObject(i) ?: continue
            val vin = v.optCleanString("vin") ?: continue

            val displayName = resolveDisplayName(
                vin = vin,
                nickName = v.optCleanString("nickName"),
                modelName = v.optCleanString("modelName"),
                displayModelDescription = v.optCleanString("displayModelDescription"),
                carlineName = v.optCleanString("carlineName"),
                modelDescription = v.optCleanString("modelDescription"),
            )
            val modelYear = v.optCleanString("modelYear")
            val regNo = v.optCleanString("registrationNumber")

            val ext = v.optJSONObject("extendedCapabilities")
            val remote = v.optJSONObject("remoteServiceCapabilities")
            val features = v.optJSONObject("features")

            val doorLock = (ext?.optBoolean("doorLockUnlockCapable", false) == true) ||
                (remote?.optBoolean("dlockUnlockCapable", false) == true) ||
                (features?.optBoolean("doorLockCapable", false) == true)

            val climate = (features?.optBoolean("climateStartEngine", false) == true) ||
                (ext?.optBoolean("climateCapable", false) == true) ||
                (ext?.optBoolean("econnectClimateCapable", false) == true) ||
                (ext?.optBoolean("remoteEngineStartStop", false) == true)

            val hazard = (ext?.optBoolean("hazardCapable", false) == true) ||
                (remote?.optBoolean("hazardCapable", false) == true)

            val capabilities = VehicleCapabilities(
                doorLockUnlock = doorLock,
                climate = climate,
                hazardLights = hazard,
                frontDefroster = ext?.optBoolean("frontDefogger", false) == true,
                rearDefogger = ext?.optBoolean("rearDefogger", false) == true,
                steeringHeater = (ext?.optBoolean("steeringHeater", false) == true) ||
                    (remote?.optBoolean("steeringWheelHeaterCapable", false) == true),
            )

            result.add(
                VehicleSummary(
                    vin = vin,
                    displayName = displayName,
                    modelYear = modelYear,
                    registrationNumber = regNo,
                    capabilities = capabilities,
                ),
            )
        }
        result
    }

    suspend fun sendRemoteCommand(
        vin: String,
        command: RemoteCommandType,
        beepCount: Int = 0,
    ): CommandResult = withContext(Dispatchers.IO) {
        val body = buildRemoteCommandPayload(command, beepCount)
        val json = requestJson(
            method = "POST",
            endpoint = ToyotaConstants.ENDPOINT_REMOTE_COMMAND,
            vin = vin,
            body = body,
        )

        val statusObj = json.optJSONObject("status")
        val firstMessage = statusObj?.optJSONArray("messages")?.optJSONObject(0)
        val responseCode = firstMessage?.optString("responseCode", "")?.takeIf { it.isNotBlank() }
        val desc = firstMessage?.optString("description", "")?.takeIf { it.isNotBlank() }
        val payloadReturnCode = json.optJSONObject("payload")
            ?.optString("returnCode", "")
            ?.takeIf { it.isNotBlank() }

        val label = when (command) {
            RemoteCommandType.DOOR_LOCK -> "Doors locked"
            RemoteCommandType.DOOR_UNLOCK -> "Doors unlocked"
            RemoteCommandType.HAZARD_ON -> "Hazard lights on (60s)"
            RemoteCommandType.HAZARD_OFF -> "Hazard lights off"
        }

        if (payloadReturnCode != null && payloadReturnCode != "000000") {
            return@withContext CommandResult(
                success = false,
                message = desc ?: "Command rejected (code $payloadReturnCode)",
                returnCode = payloadReturnCode,
            )
        }

        CommandResult(
            success = true,
            message = label,
            returnCode = payloadReturnCode ?: responseCode,
        )
    }

    suspend fun startClimate(
        vin: String,
        options: ClimateStartOptions,
    ): CommandResult = sendClimateCommand(vin, "start", options)

    suspend fun stopClimate(vin: String): CommandResult =
        sendClimateCommand(vin, "stop", null)

    private suspend fun sendClimateCommand(
        vin: String,
        command: String,
        options: ClimateStartOptions?,
    ): CommandResult = withContext(Dispatchers.IO) {
        val body = buildClimateControlPayload(command, options)
        val json = requestJson(
            method = "POST",
            endpoint = ToyotaConstants.ENDPOINT_CLIMATE_CONTROL,
            vin = vin,
            body = body,
        )

        val payload = json.optJSONObject("payload")
        val returnCode = payload?.optString("returnCode", "")?.takeIf { it.isNotBlank() }
        val statusMsg = json.optJSONObject("status")
            ?.optJSONArray("messages")
            ?.optJSONObject(0)
            ?.optString("description", "")
            ?.takeIf { it.isNotBlank() }

        val isOk = returnCode == null || returnCode == "000000"
        if (!isOk) {
            val friendly = when (returnCode) {
                "118003" -> "Car rejected climate (check doors locked & key outside)"
                "600000", "200000" -> "Climate precondition failed (code $returnCode)"
                else -> statusMsg ?: "Climate rejected (code $returnCode)"
            }
            return@withContext CommandResult(
                success = false,
                message = friendly,
                returnCode = returnCode,
            )
        }

        val successMsg = if (command == "start") {
            val tempLabel = options?.let { "%.1f°C".format(it.temperatureC) } ?: ""
            "Climate started $tempLabel".trim()
        } else {
            "Climate stopped"
        }

        CommandResult(
            success = true,
            message = successMsg,
            returnCode = returnCode,
        )
    }

    suspend fun fetchClimateStatus(
        vin: String,
        wakeClimate: Boolean = false,
        wakeDelayMs: Long = 2_500L,
    ): VehicleLiveStatus = withContext(Dispatchers.IO) {
        if (wakeClimate) {
            try {
                requestJson("POST", ToyotaConstants.ENDPOINT_REFRESH_CLIMATE_STATUS, vin = vin)
                if (wakeDelayMs > 0L) {
                    delay(wakeDelayMs)
                }
            } catch (_: Exception) {
                // Best-effort climate wake; continue to read cached status.
            }
        }
        readClimateStatusPayload(vin)
    }

    suspend fun fetchLiveStatus(
        vin: String,
        wakeVehicle: Boolean = false,
        wakeDelayMs: Long = 2_500L,
    ): VehicleLiveStatus = withContext(Dispatchers.IO) {
        if (wakeVehicle) {
            var wokeAny = false
            try {
                requestJson("POST", ToyotaConstants.ENDPOINT_REFRESH_CLIMATE_STATUS, vin = vin)
                wokeAny = true
            } catch (_: Exception) {
                // Best-effort climate status wake.
            }
            try {
                requestJson("POST", ToyotaConstants.ENDPOINT_REFRESH_STATUS, vin = vin)
                wokeAny = true
            } catch (_: Exception) {
                // Best-effort vehicle status wake; some trims do not support /v1/remote/status.
            }
            if (wokeAny && wakeDelayMs > 0L) {
                delay(wakeDelayMs)
            }
        }

        var locked: Boolean? = null
        try {
            val statusJson = requestJson("GET", ToyotaConstants.ENDPOINT_VEHICLE_STATUS, vin = vin)
            val driverLock = statusJson.optJSONObject("payload")
                ?.optJSONObject("doors")
                ?.optJSONObject("driver")
                ?.optJSONObject("lockStatus")
                ?.optString("status", "")
            locked = when (driverLock?.lowercase()) {
                "locked" -> true
                "unlocked" -> false
                else -> null
            }
        } catch (_: Exception) {
            // Optional endpoint; degrade gracefully.
        }

        val climate = readClimateStatusPayload(vin)
        climate.copy(locked = locked)
    }

    private suspend fun readClimateStatusPayload(vin: String): VehicleLiveStatus {
        var climateStatus: String? = null
        var currentTempC: Double? = null
        var targetTempC: Double? = null
        var durationMinutes: Int? = null
        try {
            val climateJson = requestJson("GET", ToyotaConstants.ENDPOINT_CLIMATE_STATUS, vin = vin)
            val payload = climateJson.optJSONObject("payload")
            climateStatus = payload?.optString("status", "")?.takeIf { it.isNotBlank() }
            if (payload != null && !payload.isNull("duration")) {
                val dur = payload.optInt("duration", -1)
                if (dur > 0) durationMinutes = dur
            }
            val curr = payload?.optJSONObject("currentTemperature")
            if (curr != null && !curr.isNull("value")) {
                currentTempC = curr.optDouble("value")
            }
            val tgt = payload?.optJSONObject("targetTemperature")
            if (tgt != null && !tgt.isNull("value")) {
                targetTempC = tgt.optDouble("value")
            }
        } catch (_: Exception) {
            // Optional endpoint; degrade gracefully.
        }

        return VehicleLiveStatus(
            locked = null,
            climateStatus = climateStatus,
            currentTempC = currentTempC,
            targetTempC = targetTempC,
            climateDurationMinutes = durationMinutes,
        )
    }

    private fun performForgeRockAuthentication(email: String, password: String): String {
        val url = "${authBaseUrl.trimEnd('/')}${ToyotaConstants.AUTHENTICATE_PATH}"
        var data = JSONObject()

        for (attempt in 0 until 10) {
            if (data.has("callbacks")) {
                data = fillAuthCallbacks(data, email, password)
            }

            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", ToyotaConstants.USER_AGENT)
                .post(data.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = parseErrorDetail(respBody)
                    throw ToyotaAuthException("Sign-in failed (${resp.code}): $detail")
                }
                data = if (respBody.isBlank()) JSONObject() else JSONObject(respBody)
                val tokenId = data.optString("tokenId", "")
                if (tokenId.isNotBlank()) {
                    return tokenId
                }
            }
        }
        throw ToyotaAuthException("Sign-in did not complete after multiple steps.")
    }

    private fun performAuthorization(tokenId: String): String {
        val url = "${authBaseUrl.trimEnd('/')}${ToyotaConstants.AUTHORIZE_PATH}"
        val req = Request.Builder()
            .url(url)
            .header("Cookie", "iPlanetDirectoryPro=$tokenId")
            .header("User-Agent", ToyotaConstants.USER_AGENT)
            .get()
            .build()

        noRedirectClient.newCall(req).execute().use { resp ->
            if (resp.code != 302) {
                throw ToyotaAuthException("OAuth authorize failed (${resp.code})")
            }
            val location = resp.header("Location")
                ?: throw ToyotaAuthException("OAuth authorize response missing Location header")
            return extractCodeFromRedirect(location)
                ?: throw ToyotaAuthException("OAuth redirect missing authorization code")
        }
    }

    private fun exchangeAuthCodeForTokens(authCode: String): TokenBundle {
        val url = "${authBaseUrl.trimEnd('/')}${ToyotaConstants.ACCESS_TOKEN_PATH}"
        val form = FormBody.Builder()
            .add("client_id", ToyotaConstants.TOYOTA_CLIENT_ID)
            .add("code", authCode)
            .add("redirect_uri", ToyotaConstants.TOYOTA_REDIRECT_URI)
            .add("grant_type", "authorization_code")
            .add("code_verifier", "plain")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", ToyotaConstants.TOYOTA_BASIC_AUTH)
            .header("User-Agent", ToyotaConstants.USER_AGENT)
            .post(form)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ToyotaAuthException("Token exchange failed (${resp.code}): ${parseErrorDetail(respBody)}")
            }
            return parseTokenResponse(JSONObject(respBody))
        }
    }

    private fun refreshAccessToken(refreshToken: String): TokenBundle {
        val url = "${authBaseUrl.trimEnd('/')}${ToyotaConstants.ACCESS_TOKEN_PATH}"
        val form = FormBody.Builder()
            .add("client_id", ToyotaConstants.TOYOTA_CLIENT_ID)
            .add("redirect_uri", ToyotaConstants.TOYOTA_REDIRECT_URI)
            .add("grant_type", "refresh_token")
            .add("code_verifier", "plain")
            .add("refresh_token", refreshToken)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", ToyotaConstants.TOYOTA_BASIC_AUTH)
            .header("User-Agent", ToyotaConstants.USER_AGENT)
            .post(form)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ToyotaAuthException("Token refresh failed (${resp.code})")
            }
            return parseTokenResponse(JSONObject(respBody))
        }
    }

    private fun parseTokenResponse(json: JSONObject): TokenBundle {
        val accessToken = json.optString("access_token", "")
        val idToken = json.optString("id_token", "")
        val refreshToken = json.optString("refresh_token", "")
        val expiresInSec = json.optLong("expires_in", 0L)

        if (accessToken.isBlank() || idToken.isBlank() || refreshToken.isBlank() || expiresInSec <= 0L) {
            throw ToyotaAuthException("Incomplete OAuth token response from Toyota")
        }

        val uuid = ToyotaCrypto.extractUuidFromIdToken(idToken)
        val expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L
        return TokenBundle(
            accessToken = accessToken,
            refreshToken = refreshToken,
            uuid = uuid,
            expiresAtEpochMs = expiresAtMs,
        )
    }

    private suspend fun requestJson(
        method: String,
        endpoint: String,
        vin: String? = null,
        body: JSONObject? = null,
    ): JSONObject {
        var token = ensureValidToken(forceRefresh = false)
        var retriedAuth = false

        while (true) {
            var lastCode = 0
            var lastBody = ""
            var shouldRetryWithFreshToken = false

            for (attempt in 0..RETRY_BACKOFFS_MS.size) {
                val request = buildApiRequest(method, endpoint, token, vin, body)
                try {
                    var authRefreshNeeded = false
                    httpClient.newCall(request).execute().use { resp ->
                        lastCode = resp.code
                        lastBody = resp.body?.string().orEmpty()

                        if (resp.code == 200 || resp.code == 202) {
                            return if (lastBody.isBlank()) JSONObject() else JSONObject(lastBody)
                        }

                        if (resp.code == 401 && !retriedAuth) {
                            retriedAuth = true
                            authRefreshNeeded = true
                        } else {
                            val isTransient = resp.code == 429 || resp.code >= 500
                            if (!isTransient || attempt >= RETRY_BACKOFFS_MS.size) {
                                throw ToyotaApiException(
                                    "Toyota API error (${resp.code}): ${parseErrorDetail(lastBody)}",
                                    httpCode = resp.code,
                                )
                            }
                        }
                    }
                    if (authRefreshNeeded) {
                        token = ensureValidToken(forceRefresh = true)
                        shouldRetryWithFreshToken = true
                        break
                    }
                } catch (e: IOException) {
                    if (attempt >= RETRY_BACKOFFS_MS.size) {
                        throw ToyotaApiException("Network error: ${e.message ?: "connection failed"}", cause = e)
                    }
                }

                delay(RETRY_BACKOFFS_MS[attempt])
            }

            if (!shouldRetryWithFreshToken) {
                throw ToyotaApiException(
                    "Toyota API request failed ($lastCode): ${parseErrorDetail(lastBody)}",
                    httpCode = lastCode,
                )
            }
        }
    }

    internal fun buildApiRequest(
        method: String,
        endpoint: String,
        token: TokenBundle,
        vin: String?,
        body: JSONObject?,
    ): Request {
        val brand = tokenStore.getBrand().code
        val clientVersion = tokenStore.getClientVersion().ifBlank { ToyotaConstants.CLIENT_VERSION }
        val fullUrl = "${apiBaseUrl.trimEnd('/')}$endpoint"
        val builder = Request.Builder()
            .url(fullUrl)
            .header("x-api-key", ToyotaConstants.API_KEY)
            .header("API_KEY", ToyotaConstants.API_KEY)
            .header("x-guid", token.uuid)
            .header("guid", token.uuid)
            .header("x-client-ref", ToyotaCrypto.generateClientRef(clientVersion, token.uuid))
            .header("x-correlationid", UUID.randomUUID().toString())
            .header("x-appversion", clientVersion)
            .header("x-osname", ToyotaConstants.CLIENT_OS_NAME)
            .header("x-channel", ToyotaConstants.CHANNEL)
            .header("x-brand", brand)
            .header("x-region", ToyotaConstants.REGION_EU)
            .header("x-user-region", ToyotaConstants.REGION_EU)
            .header("authorization", "Bearer ${token.accessToken}")
            .header("user-agent", ToyotaConstants.USER_AGENT)

        if (brand == "L") {
            builder.header("x-appbrand", brand)
            builder.header("brand", brand)
        }
        if (!vin.isNullOrBlank()) {
            builder.header("vin", vin)
        }

        when (method.uppercase()) {
            "GET" -> builder.get()
            "POST" -> {
                val payload = body?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
                    ?: ByteArray(0).toRequestBody(null)
                builder.post(payload)
            }
            "PUT" -> {
                val payload = (body?.toString() ?: "{}").toRequestBody(JSON_MEDIA_TYPE)
                builder.put(payload)
            }
            else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
        }
        return builder.build()
    }

    private fun extractCodeFromRedirect(location: String): String? {
        // Handle both standard http(s) URLs and custom scheme com.toyota.oneapp:/oauth2Callback?code=...
        location.toHttpUrlOrNull()?.queryParameter("code")?.let { return it }
        val query = try {
            URI(location).rawQuery
        } catch (_: Exception) {
            location.substringAfter("?", "")
        } ?: return null

        return query.split("&")
            .map { it.split("=", limit = 2) }
            .firstOrNull { it.isNotEmpty() && it[0] == "code" }
            ?.getOrNull(1)
            ?.let { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }
    }

    private fun parseErrorDetail(body: String): String {
        if (body.isBlank()) return "Empty response"
        return try {
            val json = JSONObject(body)
            val statusMsg = json.optJSONObject("status")
                ?.optJSONArray("messages")
                ?.optJSONObject(0)
            val detailed = statusMsg?.optString("detailedDescription", "")?.takeIf { it.isNotBlank() }
            val statusDesc = statusMsg?.optString("description", "")?.takeIf { it.isNotBlank() }
            val msg = json.optString("message", "").takeIf { it.isNotBlank() }
                ?: json.optString("error_description", "").takeIf { it.isNotBlank() }
                ?: json.optString("description", "").takeIf { it.isNotBlank() }
                ?: detailed
                ?: statusDesc
            msg ?: body.take(180)
        } catch (_: Exception) {
            body.take(180)
        }
    }
}
