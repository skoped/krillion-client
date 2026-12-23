import Foundation

struct HttpResponse {
    let code: Int
    let data: Any?
    let raw: String

    var object: [String: Any]? { data as? [String: Any] }

    func string(_ key: String) -> String? {
        guard let v = object?[key] as? String, !v.isEmpty else { return nil }
        return v
    }

    func int(_ key: String) -> Int? {
        if let v = object?[key] as? Int { return v }
        if let v = object?[key] as? NSNumber { return v.intValue }
        if let v = object?[key] as? Double { return Int(v) }
        if let s = object?[key] as? String { return Int(s) }
        return nil
    }

    func bool(_ key: String) -> Bool {
        if let v = object?[key] as? Bool { return v }
        if let v = object?[key] as? NSNumber { return v.boolValue }
        return false
    }
}

struct KrillionError: LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

/// All network calls to krillion.io. These are the same endpoints the website calls.
enum KrillionAPI {

    private static func request(
        _ method: String,
        _ urlString: String,
        body: [String: Any]? = nil,
        headers: [String: String] = [:],
        formBody: String? = nil
    ) async -> HttpResponse {
        guard let url = URL(string: urlString) else { return HttpResponse(code: 0, data: nil, raw: "") }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 15
        req.cachePolicy = .reloadIgnoringLocalCacheData
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("KrillionClient/1.0 (iOS)", forHTTPHeaderField: "User-Agent")
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if let body = body {
            req.httpBody = try? JSONSerialization.data(withJSONObject: body)
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        } else if let formBody = formBody {
            req.httpBody = formBody.data(using: .utf8)
            req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = try? JSONSerialization.jsonObject(with: data)
            return HttpResponse(code: code, data: obj, raw: String(data: data, encoding: .utf8) ?? "")
        } catch {
            return HttpResponse(code: 0, data: nil, raw: "")
        }
    }

    private static func parsePrompts(_ raw: Any?) -> [Prompt] {
        guard let arr = raw as? [[String: Any]] else { return [] }
        var out: [Prompt] = []
        for o in arr {
            let id = (o["id"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? (o["round"] as? String ?? "")
            let text = (o["text"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? (o["promptText"] as? String ?? "")
            if !id.isEmpty && !text.isEmpty { out.append(Prompt(id: id, text: text)) }
        }
        return out
    }

    // MARK: - Dives

    static func today() async -> Result<DiveGame, Error> {
        let res = await request("GET", Krillion.base + "/api/today")
        guard res.code == 200, let obj = res.object else {
            return .failure(KrillionError(message: res.string("error") ?? "Couldn't load today's dive"))
        }
        let prompts = parsePrompts(obj["prompts"])
        guard prompts.count == Krillion.rounds else {
            return .failure(KrillionError(message: "Today's dive looks incomplete. Try again."))
        }
        let date = obj["date"] as? String ?? ""
        let dayNumber = (obj["dayNumber"] as? NSNumber)?.intValue ?? 0
        return .success(DiveGame(game: dayNumber, date: date, version: date, prompts: prompts, isArchive: false))
    }

    static func archive(day: Int, unlock: String?) async -> ArchiveLoad {
        let res = await request("GET", Krillion.base + "/api/archive/\(day)", headers: ["x-krillion-unlock": unlock ?? ""])
        if res.code == 402 { return .locked }
        if res.code == 404 { return .missing }
        guard res.code == 200, let obj = res.object else {
            return .fail(res.string("error") ?? "Couldn't load dive #\(day)")
        }
        var prompts = parsePrompts(obj["prompts"])
        if prompts.isEmpty { prompts = parsePrompts(obj["rounds"]) }
        guard prompts.count == Krillion.rounds else { return .fail("Dive #\(day) looks incomplete. Try again.") }
        let game = (obj["game"] as? NSNumber)?.intValue ?? day
        let date = obj["date"] as? String ?? ""
        let version = obj["version"] as? String ?? ""
        return .ok(DiveGame(game: game, date: date, version: version, prompts: prompts, isArchive: true))
    }

    private static func parseSubmit(_ res: HttpResponse) -> SubmitOutcome {
        if res.code == 403 {
            return SubmitOutcome(rejectionReason: "Krillion blocked this request (rate limit or check). Wait a moment and try again.", blocked: true)
        }
        guard let obj = res.object else {
            return SubmitOutcome(rejectionReason: "signal lost. try again.")
        }
        guard (200...299).contains(res.code) else {
            return SubmitOutcome(rejectionReason: res.string("error") ?? "signal lost. try again.", blocked: res.code == 429)
        }
        if let c = obj["correction"] as? String, !c.isEmpty {
            return SubmitOutcome(correction: c)
        }
        if res.bool("accepted") {
            let tierId = res.string("tier")
            let score = res.int("score") ?? tier(for: tierId)?.score ?? 0
            return SubmitOutcome(
                accepted: true,
                answer: res.string("answer"),
                displayAnswer: res.string("displayAnswer"),
                tier: tierId,
                score: score,
                quip: res.string("quip"),
                receipt: res.string("receipt")
            )
        }
        return SubmitOutcome(
            checkSpelling: res.bool("checkSpelling"),
            rejectionReason: res.string("rejectionReason")
        )
    }

    static func submit(game: DiveGame, promptId: String, answer: String, playerId: String, runId: String, unlock: String?) async -> SubmitOutcome {
        if game.isArchive {
            let body: [String: Any] = [
                "round": promptId,
                "answer": answer,
                "previewCorrection": false,
                "version": game.version,
                "playerId": playerId,
                "runId": runId
            ]
            let res = await request("POST", Krillion.base + "/api/archive/\(game.game)/submit", body: body, headers: ["x-krillion-unlock": unlock ?? ""])
            return parseSubmit(res)
        } else {
            let body: [String: Any] = [
                "date": game.date,
                "promptId": promptId,
                "answer": answer,
                "previewCorrection": false,
                "playerId": playerId,
                "runId": runId
            ]
            let res = await request("POST", Krillion.base + "/api/submit", body: body)
            return parseSubmit(res)
        }
    }

    private static func parseComplete(_ res: HttpResponse) -> CompleteOutcome {
        guard (200...299).contains(res.code), let obj = res.object else { return CompleteOutcome() }
        var out = CompleteOutcome()
        if let dist = obj["dist"] as? [Any] {
            out.dist = dist.compactMap { ($0 as? NSNumber)?.intValue }
        }
        if let bt = obj["betterThan"] as? NSNumber { out.betterThan = bt.doubleValue }
        out.sample = (obj["sample"] as? NSNumber)?.intValue ?? 0
        return out
    }

    /// krillion.io needs a receipt for every round before it accepts a completion.
    /// Missed rounds get an empty-answer receipt, the same trick the site uses.
    private static func receipts(for game: DiveGame, results: [RoundResult], playerId: String, unlock: String?) async -> [String] {
        var out: [String] = []
        for r in results {
            if let rc = r.receipt {
                out.append(rc)
                continue
            }
            if game.isArchive {
                let body: [String: Any] = [
                    "round": r.promptId, "answer": "", "previewCorrection": false,
                    "version": game.version, "playerId": playerId
                ]
                let res = await request("POST", Krillion.base + "/api/archive/\(game.game)/submit", body: body, headers: ["x-krillion-unlock": unlock ?? ""])
                if let rc = res.string("receipt") { out.append(rc) }
            } else {
                let body: [String: Any] = [
                    "date": game.date, "playerId": playerId, "promptId": r.promptId, "answer": ""
                ]
                let res = await request("POST", Krillion.base + "/api/submit", body: body)
                if let rc = res.string("receipt") { out.append(rc) }
            }
        }
        return out
    }

    static func complete(game: DiveGame, results: [RoundResult], score: Int, runId: String, playerId: String, unlock: String?) async -> CompleteOutcome {
        let rc = await receipts(for: game, results: results, playerId: playerId, unlock: unlock)
        guard rc.count == Krillion.rounds else { return CompleteOutcome() }
        if game.isArchive {
            let body: [String: Any] = [
                "playerId": playerId, "score": score, "receipts": rc, "version": game.version
            ]
            let res = await request("POST", Krillion.base + "/api/archive/\(game.game)/complete", body: body, headers: ["x-krillion-unlock": unlock ?? ""])
            return parseComplete(res)
        } else {
            let body: [String: Any] = [
                "date": game.date, "playerId": playerId, "score": score,
                "record": true, "runId": runId, "receipts": rc
            ]
            let res = await request("POST", Krillion.base + "/api/today/complete", body: body)
            return parseComplete(res)
        }
    }

    // MARK: - Account

    /// Trade the Firebase refresh token for a fresh ID token.
    static func refreshIdToken(refreshToken: String) async -> (idToken: String, refreshToken: String, expiresIn: Double)? {
        let form = "grant_type=refresh_token&refresh_token=" + (refreshToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "")
        let res = await request("POST", "https://securetoken.googleapis.com/v1/token?key=\(Krillion.firebaseApiKey)", formBody: form)
        guard (200...299).contains(res.code), let id = res.string("id_token") else { return nil }
        let newRefresh = res.string("refresh_token") ?? refreshToken
        let expires = Double(res.string("expires_in") ?? "3600") ?? 3600
        return (id, newRefresh, expires)
    }

    /// Ask krillion.io to restore purchases (and the archive unlock) for the signed-in account.
    static func restore(idToken: String) async -> (ok: Bool, token: String?, message: String) {
        let res = await request("POST", Krillion.base + "/api/restore", body: ["idToken": idToken])
        if res.code == 404 { return (false, nil, "No purchases found on this account. Progress sync is free.") }
        if res.code == 429 { return (false, nil, "Purchase restore reached its device limit today. Try tomorrow.") }
        guard (200...299).contains(res.code), let obj = res.object else {
            return (false, nil, res.string("error") ?? "Couldn't restore purchases. Try again.")
        }
        var token = res.string("token")
        var found = token != nil
        if let packs = obj["packs"] as? [String: Any] {
            for (k, v) in packs {
                if let s = v as? String, !s.isEmpty {
                    found = true
                    if k == "classic" && token == nil { token = s }
                }
            }
        }
        if found {
            return (true, token, "Purchase restored. Archive dives are unlocked on this device.")
        }
        return (false, nil, "No purchases found on this account. Progress sync is free.")
    }
}
