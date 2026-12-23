import Foundation

private final class NoRedirectSessionDelegate: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

public final class VehicleApiClient: @unchecked Sendable {

    private let tokenStore: VehicleTokenStore
    private let apiBaseURL: String
    private let authBaseURL: String
    private let session: URLSession
    private let noRedirectSession: URLSession

    private static let retryBackoffsSeconds: [UInt64] = [2, 4, 8]

    public init(
        tokenStore: VehicleTokenStore = SharedStore.shared,
        apiBaseURL: String = VehicleConstants.defaultApiBaseURL,
        authBaseURL: String = VehicleConstants.defaultAuthBaseURL
    ) {
        self.tokenStore = tokenStore
        self.apiBaseURL = apiBaseURL.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        self.authBaseURL = authBaseURL.trimmingCharacters(in: CharacterSet(charactersIn: "/"))

        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 30
        cfg.timeoutIntervalForResource = 60
        self.session = URLSession(configuration: cfg)

        let noRedirCfg = URLSessionConfiguration.ephemeral
        noRedirCfg.timeoutIntervalForRequest = 30
        self.noRedirectSession = URLSession(configuration: noRedirCfg, delegate: NoRedirectSessionDelegate(), delegateQueue: nil)
    }

    // MARK: - Authentication

    @discardableResult
    public func login(email: String, password: String) async throws -> TokenBundle {
        let tokenID = try await performForgeRockAuthentication(email: email, password: password)
        let authCode = try await performAuthorization(tokenID: tokenID)
        let bundle = try await exchangeAuthCodeForTokens(authCode)
        tokenStore.saveTokenBundle(bundle)
        return bundle
    }

    public func ensureValidToken(forceRefresh: Bool = false) async throws -> TokenBundle {
        let current = tokenStore.getTokenBundle()
        if !forceRefresh, let current, current.isValid() {
            return current
        }

        if let current, !current.refreshToken.isEmpty {
            if let refreshed = try? await refreshAccessToken(current.refreshToken) {
                tokenStore.saveTokenBundle(refreshed)
                return refreshed
            }
        }

        let email = tokenStore.getEmail()
        let password = tokenStore.getPassword()
        guard !email.isEmpty, !password.isEmpty else {
            throw VehicleApiError.authenticationFailed("Not signed in. Open Toyota & Lexus Widget to sign in.")
        }
        return try await login(email: email, password: password)
    }

    // MARK: - Dual-Brand Vehicle Discovery

    public func getVehicles() async throws -> [VehicleSummary] {
        var byVin: [String: VehicleSummary] = [:]
        var orderedVins: [String] = []
        var anySuccess = false
        var lastError: Error?

        for queryBrand in [VehicleBrand.lexus, VehicleBrand.toyota] {
            do {
                let json = try await requestJSON(method: "GET", endpoint: VehicleConstants.endpointVehicles, brand: queryBrand)
                anySuccess = true
                let payload = json["payload"] as? [[String: Any]] ?? []
                for item in payload {
                    guard let summary = parseVehicleSummary(item, queriedBrand: queryBrand) else { continue }
                    if let existing = byVin[summary.vin] {
                        if existing.brand != summary.brand && summary.brand == queryBrand {
                            byVin[summary.vin] = summary
                        }
                    } else {
                        orderedVins.append(summary.vin)
                        byVin[summary.vin] = summary
                    }
                }
            } catch let authErr as VehicleApiError {
                if case .authenticationFailed = authErr { throw authErr }
                lastError = authErr
            } catch {
                lastError = error
            }
        }

        if !anySuccess, let lastError {
            throw lastError
        }
        return orderedVins.compactMap { byVin[$0] }
    }

    // MARK: - Remote Commands & Climate

    public func sendRemoteCommand(
        vin: String,
        command: RemoteCommandType,
        beepCount: Int = 0
    ) async throws -> CommandResult {
        var body: [String: Any] = ["command": command.rawValue]
        if beepCount > 0 {
            body["beepCount"] = beepCount
        }

        let json = try await requestJSON(
            method: "POST",
            endpoint: VehicleConstants.endpointRemoteCommand,
            vin: vin,
            body: body
        )

        let payload = json["payload"] as? [String: Any]
        let returnCode = cleanString(payload?["returnCode"])
        let firstMsg = ((json["status"] as? [String: Any])?["messages"] as? [[String: Any]])?.first
        let responseCode = cleanString(firstMsg?["responseCode"])
        let desc = cleanString(firstMsg?["description"])

        if let returnCode, returnCode != "000000" {
            return CommandResult(
                success: false,
                message: desc ?? "Command rejected (code \(returnCode))",
                returnCode: returnCode
            )
        }

        let label: String
        switch command {
        case .doorLock: label = String(localized: "res_doors_locked")
        case .doorUnlock: label = String(localized: "res_doors_unlocked")
        case .hazardOn: label = String(localized: "res_hazards_on")
        case .hazardOff: label = String(localized: "res_hazards_off")
        }
        return CommandResult(success: true, message: label, returnCode: returnCode ?? responseCode)
    }

    public func startClimate(vin: String, options: ClimateStartOptions) async throws -> CommandResult {
        try await sendClimateCommand(vin: vin, command: "start", options: options)
    }

    public func stopClimate(vin: String) async throws -> CommandResult {
        try await sendClimateCommand(vin: vin, command: "stop", options: nil)
    }

    private func sendClimateCommand(
        vin: String,
        command: String,
        options: ClimateStartOptions?
    ) async throws -> CommandResult {
        let body = Self.buildClimateControlPayload(command: command, options: options)
        let json = try await requestJSON(
            method: "POST",
            endpoint: VehicleConstants.endpointClimateControl,
            vin: vin,
            body: body
        )

        let payload = json["payload"] as? [String: Any]
        let returnCode = cleanString(payload?["returnCode"])
        let firstMsg = ((json["status"] as? [String: Any])?["messages"] as? [[String: Any]])?.first
        let statusMsg = cleanString(firstMsg?["description"])

        if let returnCode, returnCode != "000000" {
            let friendly: String
            switch returnCode {
            case "118003":
                friendly = "Car rejected climate (check doors locked & key outside)"
            case "600000", "200000":
                friendly = "Climate precondition failed (code \(returnCode))"
            default:
                friendly = statusMsg ?? "Climate rejected (code \(returnCode))"
            }
            return CommandResult(success: false, message: friendly, returnCode: returnCode)
        }

        let msg: String
        if command == "start" {
            let tempStr = options.map { String(format: "%.1f°C", $0.temperatureC) } ?? ""
            msg = "\(String(localized: "res_climate_started")) \(tempStr)".trimmingCharacters(in: .whitespaces)
        } else {
            msg = String(localized: "res_climate_stopped")
        }
        return CommandResult(success: true, message: msg, returnCode: returnCode)
    }

    public func fetchClimateStatus(vin: String, wakeClimate: Bool = false, wakeDelaySeconds: UInt64 = 3) async throws -> VehicleLiveStatus {
        if wakeClimate {
            _ = try? await requestJSON(method: "POST", endpoint: VehicleConstants.endpointRefreshClimateStatus, vin: vin)
            if wakeDelaySeconds > 0 {
                try? await Task.sleep(nanoseconds: wakeDelaySeconds * 1_000_000_000)
            }
        }
        return await readClimateStatusPayload(vin: vin)
    }

    public func fetchLiveStatus(vin: String, wakeVehicle: Bool = false, wakeDelaySeconds: UInt64 = 3) async throws -> VehicleLiveStatus {
        if wakeVehicle {
            var wokeAny = false
            if (try? await requestJSON(method: "POST", endpoint: VehicleConstants.endpointRefreshClimateStatus, vin: vin)) != nil {
                wokeAny = true
            }
            if (try? await requestJSON(method: "POST", endpoint: VehicleConstants.endpointRefreshStatus, vin: vin)) != nil {
                wokeAny = true
            }
            if wokeAny && wakeDelaySeconds > 0 {
                try? await Task.sleep(nanoseconds: wakeDelaySeconds * 1_000_000_000)
            }
        }

        var locked: Bool?
        if let statusJSON = try? await requestJSON(method: "GET", endpoint: VehicleConstants.endpointVehicleStatus, vin: vin),
           let payload = statusJSON["payload"] as? [String: Any],
           let doors = payload["doors"] as? [String: Any],
           let driver = doors["driver"] as? [String: Any],
           let lockStatus = driver["lockStatus"] as? [String: Any],
           let lockText = cleanString(lockStatus["status"])?.lowercased() {
            if lockText == "locked" { locked = true }
            else if lockText == "unlocked" { locked = false }
        }

        var climate = await readClimateStatusPayload(vin: vin)
        climate.locked = locked
        return climate
    }

    public func fetchUpstreamClientVersion() async -> String? {
        guard let url = URL(string: VehicleConstants.pytoyodaConstURL) else { return nil }
        var req = URLRequest(url: url)
        req.setValue(VehicleConstants.userAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await session.data(for: req),
              (resp as? HTTPURLResponse)?.statusCode == 200,
              let text = String(data: data, encoding: .utf8)
        else { return nil }

        let pattern = #"CLIENT_VERSION\s*=\s*["'](\d+\.\d+\.\d+)["']"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(match.range(at: 1), in: text)
        else { return nil }
        return String(text[range])
    }

    // MARK: - Internal Helpers

    private func readClimateStatusPayload(vin: String) async -> VehicleLiveStatus {
        var status = VehicleLiveStatus()
        guard let json = try? await requestJSON(method: "GET", endpoint: VehicleConstants.endpointClimateStatus, vin: vin),
              let payload = json["payload"] as? [String: Any]
        else {
            return status
        }
        status.climateStatus = cleanString(payload["status"])
        if let dur = payload["duration"] as? Int, dur > 0 {
            status.climateDurationMinutes = dur
        }
        if let curr = payload["currentTemperature"] as? [String: Any], let val = curr["value"] as? Double {
            status.currentTempC = val
        }
        if let tgt = payload["targetTemperature"] as? [String: Any], let val = tgt["value"] as? Double {
            status.targetTempC = val
        }
        return status
    }

    public static func buildClimateControlPayload(
        command: String,
        options: ClimateStartOptions?
    ) -> [String: Any] {
        var root: [String: Any] = ["command": command]
        if command == "start", let options {
            root["temperature"] = [
                "unit": "C",
                "value": options.temperatureC,
            ]
            var heating: [String: Any] = [:]
            if options.frontDefroster { heating["frontDefroster"] = "on" }
            if options.rearDefogger { heating["rearDefogger"] = "on" }
            if options.steeringHeater { heating["steeringHeater"] = "on" }
            if !heating.isEmpty {
                root["heatingOptions"] = heating
            }
            var seats: [String: Any] = [:]
            if let drv = options.driverSeatMode.wireValue { seats["driverSeat"] = drv }
            if let pax = options.passengerSeatMode.wireValue { seats["passengerSeat"] = pax }
            if !seats.isEmpty {
                root["seatOptions"] = seats
            }
            if options.saveSettings {
                root["saveSettings"] = true
            }
        }
        return root
    }

    private func parseVehicleSummary(_ v: [String: Any], queriedBrand: VehicleBrand) -> VehicleSummary? {
        guard let vin = cleanString(v["vin"]) else { return nil }
        let apiBrand = cleanString(v["brand"]) ?? cleanString(v["brandCode"]) ?? cleanString(v["make"])
        let modelName = cleanString(v["modelName"])
        let brand = VehicleBrand.detect(
            vin: vin,
            apiBrand: apiBrand,
            modelName: modelName ?? cleanString(v["displayModelDescription"]),
            queriedBrand: queriedBrand
        )

        let candidates = [
            cleanString(v["nickName"]),
            modelName,
            cleanString(v["displayModelDescription"]),
            cleanString(v["carlineName"]),
            cleanString(v["modelDescription"]),
        ]
        let displayName = candidates
            .compactMap { $0 }
            .first { $0.caseInsensitiveCompare(vin) != .orderedSame }
            ?? "\(brand.displayLabel) (\(vin.suffix(6)))"

        let ext = v["extendedCapabilities"] as? [String: Any]
        let remote = v["remoteServiceCapabilities"] as? [String: Any]
        let features = v["features"] as? [String: Any]

        let boolVal: ([String: Any]?, String) -> Bool = { dict, key in
            (dict?[key] as? Bool) ?? false
        }

        let caps = VehicleCapabilities(
            doorLockUnlock: boolVal(ext, "doorLockUnlockCapable") || boolVal(remote, "dlockUnlockCapable") || boolVal(features, "doorLockCapable"),
            climate: boolVal(features, "climateStartEngine") || boolVal(ext, "climateCapable") || boolVal(ext, "econnectClimateCapable") || boolVal(ext, "remoteEngineStartStop"),
            hazardLights: boolVal(ext, "hazardCapable") || boolVal(remote, "hazardCapable"),
            frontDefroster: boolVal(ext, "frontDefogger"),
            rearDefogger: boolVal(ext, "rearDefogger"),
            steeringHeater: boolVal(ext, "steeringHeater") || boolVal(remote, "steeringWheelHeaterCapable"),
            driverSeatHeater: boolVal(ext, "frontDriverSeatHeater"),
            passengerSeatHeater: boolVal(ext, "frontPassengerSeatHeater"),
            driverSeatVentilation: boolVal(ext, "frontDriverSeatVentilation"),
            passengerSeatVentilation: boolVal(ext, "frontPassengerSeatVentilation")
        )

        return VehicleSummary(
            vin: vin,
            brand: brand,
            displayName: displayName,
            modelYear: cleanString(v["modelYear"]),
            registrationNumber: cleanString(v["registrationNumber"]),
            capabilities: caps
        )
    }

    private func performForgeRockAuthentication(email: String, password: String) async throws -> String {
        guard let url = URL(string: "\(authBaseURL)\(VehicleConstants.authenticatePath)") else {
            throw VehicleApiError.authenticationFailed("Invalid auth URL")
        }
        var current: [String: Any] = [:]

        for _ in 0..<10 {
            if var callbacks = current["callbacks"] as? [[String: Any]] {
                for i in callbacks.indices {
                    let type = callbacks[i]["type"] as? String ?? ""
                    let outputs = callbacks[i]["output"] as? [[String: Any]] ?? []
                    let firstOutput = outputs.first?["value"] as? String ?? ""
                    var inputs = callbacks[i]["input"] as? [[String: Any]] ?? []

                    if type == "NameCallback" && firstOutput == "User Name" && !inputs.isEmpty {
                        inputs[0]["value"] = email
                        callbacks[i]["input"] = inputs
                    } else if type == "PasswordCallback" && !inputs.isEmpty {
                        inputs[0]["value"] = password
                        callbacks[i]["input"] = inputs
                    } else if type == "TextOutputCallback" && firstOutput.caseInsensitiveCompare("User Not Found") == .orderedSame {
                        throw VehicleApiError.authenticationFailed("Account not found. Check your Toyota / Lexus Europe email address.")
                    }
                }
                current["callbacks"] = callbacks
            }

            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Accept")
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.setValue(VehicleConstants.userAgent, forHTTPHeaderField: "User-Agent")
            req.httpBody = try JSONSerialization.data(withJSONObject: current)

            let (data, resp) = try await session.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            guard (200...299).contains(code) else {
                throw VehicleApiError.authenticationFailed("Sign-in failed (\(code)): \(parseErrorDetail(data))")
            }

            current = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if let tokenID = current["tokenId"] as? String, !tokenID.isEmpty {
                return tokenID
            }
        }
        throw VehicleApiError.authenticationFailed("Sign-in did not complete after multiple steps.")
    }

    private func performAuthorization(tokenID: String) async throws -> String {
        guard let url = URL(string: "\(authBaseURL)\(VehicleConstants.authorizePath)") else {
            throw VehicleApiError.authenticationFailed("Invalid authorize URL")
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.setValue("iPlanetDirectoryPro=\(tokenID)", forHTTPHeaderField: "Cookie")
        req.setValue(VehicleConstants.userAgent, forHTTPHeaderField: "User-Agent")

        let (_, resp) = try await noRedirectSession.data(for: req)
        guard let http = resp as? HTTPURLResponse, http.statusCode == 302 else {
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            throw VehicleApiError.authenticationFailed("OAuth authorize failed (\(code))")
        }
        guard let location = http.value(forHTTPHeaderField: "Location"),
              let comps = URLComponents(string: location),
              let code = comps.queryItems?.first(where: { $0.name == "code" })?.value,
              !code.isEmpty
        else {
            throw VehicleApiError.authenticationFailed("OAuth redirect missing authorization code")
        }
        return code
    }

    private func exchangeAuthCodeForTokens(_ authCode: String) async throws -> TokenBundle {
        try await postTokenForm([
            "client_id": VehicleConstants.oauthClientID,
            "code": authCode,
            "redirect_uri": VehicleConstants.oauthRedirectURI,
            "grant_type": "authorization_code",
            "code_verifier": "plain",
        ])
    }

    private func refreshAccessToken(_ refreshToken: String) async throws -> TokenBundle {
        try await postTokenForm([
            "client_id": VehicleConstants.oauthClientID,
            "redirect_uri": VehicleConstants.oauthRedirectURI,
            "grant_type": "refresh_token",
            "code_verifier": "plain",
            "refresh_token": refreshToken,
        ])
    }

    private func postTokenForm(_ params: [String: String]) async throws -> TokenBundle {
        guard let url = URL(string: "\(authBaseURL)\(VehicleConstants.accessTokenPath)") else {
            throw VehicleApiError.authenticationFailed("Invalid token URL")
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue(VehicleConstants.oauthBasicAuth, forHTTPHeaderField: "Authorization")
        req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        req.setValue(VehicleConstants.userAgent, forHTTPHeaderField: "User-Agent")

        var comps = URLComponents()
        comps.queryItems = params.map { URLQueryItem(name: $0.key, value: $0.value) }
        req.httpBody = Data((comps.percentEncodedQuery ?? "").utf8)

        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200...299).contains(code) else {
            throw VehicleApiError.authenticationFailed("Token request failed (\(code)): \(parseErrorDetail(data))")
        }
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let accessToken = json["access_token"] as? String, !accessToken.isEmpty,
              let idToken = json["id_token"] as? String, !idToken.isEmpty,
              let refreshToken = json["refresh_token"] as? String, !refreshToken.isEmpty
        else {
            throw VehicleApiError.authenticationFailed("Incomplete OAuth token response")
        }
        let expiresIn = (json["expires_in"] as? Double) ?? Double((json["expires_in"] as? Int) ?? 0)
        guard expiresIn > 0 else {
            throw VehicleApiError.authenticationFailed("Invalid token expiration")
        }
        let uuid = try VehicleCrypto.extractUUID(fromIDToken: idToken)
        return TokenBundle(
            accessToken: accessToken,
            refreshToken: refreshToken,
            uuid: uuid,
            expiresAtEpochSeconds: Date().timeIntervalSince1970 + expiresIn
        )
    }

    private func requestJSON(
        method: String,
        endpoint: String,
        vin: String? = nil,
        body: [String: Any]? = nil,
        brand: VehicleBrand? = nil
    ) async throws -> [String: Any] {
        let effectiveBrand = brand ?? tokenStore.getActiveBrand()
        var token = try await ensureValidToken(forceRefresh: false)
        var retriedAuth = false

        while true {
            var shouldRetryWithFreshToken = false
            var lastCode = 0
            var lastData = Data()

            for attempt in 0...Self.retryBackoffsSeconds.count {
                let req = try buildApiRequest(
                    method: method,
                    endpoint: endpoint,
                    token: token,
                    vin: vin,
                    body: body,
                    brand: effectiveBrand
                )
                do {
                    let (data, resp) = try await session.data(for: req)
                    lastCode = (resp as? HTTPURLResponse)?.statusCode ?? 0
                    lastData = data

                    if lastCode == 200 || lastCode == 202 {
                        if data.isEmpty { return [:] }
                        return (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
                    }

                    if lastCode == 401 && !retriedAuth {
                        retriedAuth = true
                        token = try await ensureValidToken(forceRefresh: true)
                        shouldRetryWithFreshToken = true
                        break
                    }

                    let isTransient = lastCode == 429 || lastCode >= 500
                    if !isTransient || attempt >= Self.retryBackoffsSeconds.count {
                        throw VehicleApiError.apiError(code: lastCode, message: parseErrorDetail(data))
                    }
                } catch let apiErr as VehicleApiError {
                    throw apiErr
                } catch {
                    if attempt >= Self.retryBackoffsSeconds.count {
                        throw VehicleApiError.networkError(error.localizedDescription)
                    }
                }

                try? await Task.sleep(nanoseconds: Self.retryBackoffsSeconds[attempt] * 1_000_000_000)
            }

            if !shouldRetryWithFreshToken {
                throw VehicleApiError.apiError(code: lastCode, message: parseErrorDetail(lastData))
            }
        }
    }

    public func buildApiRequest(
        method: String,
        endpoint: String,
        token: TokenBundle,
        vin: String?,
        body: [String: Any]?,
        brand: VehicleBrand
    ) throws -> URLRequest {
        guard let url = URL(string: "\(apiBaseURL)\(endpoint)") else {
            throw VehicleApiError.networkError("Invalid endpoint URL")
        }
        let clientVersion = tokenStore.getClientVersion()
        var req = URLRequest(url: url)
        req.httpMethod = method.uppercased()
        req.setValue(VehicleConstants.apiKey, forHTTPHeaderField: "x-api-key")
        req.setValue(VehicleConstants.apiKey, forHTTPHeaderField: "API_KEY")
        req.setValue(token.uuid, forHTTPHeaderField: "x-guid")
        req.setValue(token.uuid, forHTTPHeaderField: "guid")
        req.setValue(VehicleCrypto.generateClientRef(clientVersion: clientVersion, uuid: token.uuid), forHTTPHeaderField: "x-client-ref")
        req.setValue(UUID().uuidString, forHTTPHeaderField: "x-correlationid")
        req.setValue(clientVersion, forHTTPHeaderField: "x-appversion")
        req.setValue(VehicleConstants.clientOsName, forHTTPHeaderField: "x-osname")
        req.setValue(VehicleConstants.channel, forHTTPHeaderField: "x-channel")
        req.setValue(brand.code, forHTTPHeaderField: "x-brand")
        req.setValue(VehicleConstants.regionEU, forHTTPHeaderField: "x-region")
        req.setValue(VehicleConstants.regionEU, forHTTPHeaderField: "x-user-region")
        req.setValue("Bearer \(token.accessToken)", forHTTPHeaderField: "authorization")
        req.setValue(VehicleConstants.userAgent, forHTTPHeaderField: "user-agent")

        if brand == .lexus {
            req.setValue(brand.code, forHTTPHeaderField: "x-appbrand")
            req.setValue(brand.code, forHTTPHeaderField: "brand")
        }

        if let vin, !vin.isEmpty {
            req.setValue(vin, forHTTPHeaderField: "vin")
        }

        if let body {
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        return req
    }

    private func cleanString(_ value: Any?) -> String? {
        guard let raw = value as? String else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.lowercased() != "null" else { return nil }
        return trimmed
    }

    private func parseErrorDetail(_ data: Data) -> String {
        guard !data.isEmpty else { return "Empty response" }
        if let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            let statusMsg = ((json["status"] as? [String: Any])?["messages"] as? [[String: Any]])?.first
            for candidate in [
                cleanString(json["message"]),
                cleanString(json["error_description"]),
                cleanString(json["description"]),
                cleanString(statusMsg?["detailedDescription"]),
                cleanString(statusMsg?["description"]),
            ] {
                if let msg = candidate { return msg }
            }
        }
        return String((String(data: data, encoding: .utf8) ?? "Unknown error").prefix(180))
    }
}
