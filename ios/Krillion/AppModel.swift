import Foundation
import SwiftUI
import Security

/// Small Keychain wrapper for the Firebase refresh token.
enum Keychain {
    private static let service = "io.krillion.client"

    static func save(_ value: String, account: String) {
        guard let data = value.data(using: .utf8) else { return }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
        var add = query
        add[kSecValueData as String] = data
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(add as CFDictionary, nil)
    }

    static func read(account: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func delete(account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
    }
}

@MainActor
final class AppModel: ObservableObject {
    let defaults = UserDefaults.standard
    let playerId: String
    let dive = DiveEngine()

    @Published var darkMode: Bool {
        didSet { defaults.set(darkMode, forKey: "darkMode") }
    }
    @Published var selectedTab = 0
    @Published var account: Account?
    @Published var signedIn = false
    @Published var hasUnlock = false
    @Published var busy = false
    @Published var restoreMessage: String?
    @Published var loginStatus = ""
    @Published var todayDayNumber: Int?
    @Published var todayDate: String?

    private var refreshToken: String?
    private var idToken: String?
    private var idTokenExpiry: Date = .distantPast
    private(set) var unlockToken: String?

    init() {
        let d = UserDefaults.standard
        darkMode = d.object(forKey: "darkMode") as? Bool ?? true
        if let saved = d.string(forKey: "playerId") {
            playerId = saved
        } else {
            let fresh = "kr_" + UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
            d.set(fresh, forKey: "playerId")
            playerId = fresh
        }
        refreshToken = Keychain.read(account: "refreshToken")
        signedIn = refreshToken != nil
        account = loadAccount()
        unlockToken = d.string(forKey: "unlockToken")
        hasUnlock = unlockToken != nil
        dive.app = self
    }

    // MARK: - Account storage

    private func loadAccount() -> Account? {
        guard let raw = defaults.string(forKey: "account"),
              let data = raw.data(using: .utf8),
              let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return Account(
            uid: o["uid"] as? String ?? "",
            email: o["email"] as? String ?? "",
            name: o["name"] as? String ?? "",
            photo: o["photo"] as? String ?? ""
        )
    }

    private func storeAccount(_ value: Account?) {
        if let value = value,
           let data = try? JSONSerialization.data(withJSONObject: ["uid": value.uid, "email": value.email, "name": value.name, "photo": value.photo]),
           let raw = String(data: data, encoding: .utf8) {
            defaults.set(raw, forKey: "account")
        } else {
            defaults.removeObject(forKey: "account")
        }
        account = value
    }

    func setUnlockToken(_ token: String?) {
        unlockToken = token
        if let token = token {
            defaults.set(token, forKey: "unlockToken")
        } else {
            defaults.removeObject(forKey: "unlockToken")
        }
        hasUnlock = token != nil
    }

    // MARK: - Lifecycle

    func bootstrap() {
        if refreshToken != nil && idToken == nil {
            Task {
                let token = await validIdToken()
                if token == nil {
                    signedIn = false
                } else {
                    signedIn = true
                }
            }
        }
        refreshTodayInfo()
    }

    func refreshTodayInfo() {
        if todayDayNumber != nil { return }
        Task {
            if case .success(let game) = await KrillionAPI.today() {
                todayDayNumber = game.game
                todayDate = game.date
            }
        }
    }

    // MARK: - Session

    func validIdToken(force: Bool = false) async -> String? {
        if !force, let cached = idToken, Date() < idTokenExpiry.addingTimeInterval(-60) { return cached }
        guard let rt = refreshToken else { return nil }
        guard let fresh = await KrillionAPI.refreshIdToken(refreshToken: rt) else {
            signOut(silent: true)
            return nil
        }
        idToken = fresh.idToken
        idTokenExpiry = Date().addingTimeInterval(fresh.expiresIn)
        if fresh.refreshToken != rt {
            refreshToken = fresh.refreshToken
            Keychain.save(fresh.refreshToken, account: "refreshToken")
        }
        return fresh.idToken
    }

    /// Called with the JSON the sign-in page sends through the WebView bridge.
    func handleAuth(json: String) {
        guard let data = json.data(using: .utf8),
              let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            loginStatus = "Sign-in did not finish. Try again."
            return
        }
        guard (o["ok"] as? Bool) == true else {
            loginStatus = (o["error"] as? String)?.isEmpty == false ? (o["error"] as! String) : "Sign-in did not finish. Try again."
            return
        }
        guard let refresh = o["refreshToken"] as? String, !refresh.isEmpty else {
            loginStatus = "Google did not return a session. Try again."
            return
        }
        let acc = Account(
            uid: o["uid"] as? String ?? "",
            email: o["email"] as? String ?? "",
            name: o["name"] as? String ?? "",
            photo: o["photo"] as? String ?? ""
        )
        refreshToken = refresh
        Keychain.save(refresh, account: "refreshToken")
        storeAccount(acc)
        if let id = o["idToken"] as? String, !id.isEmpty {
            idToken = id
            idTokenExpiry = Date().addingTimeInterval(3000)
        }
        signedIn = true
        loginStatus = "Signed in."
        Task {
            guard await validIdToken(force: true) != nil else {
                signOut(silent: true)
                loginStatus = "Session could not be refreshed. Sign in again."
                return
            }
            await restoreFromServer()
        }
    }

    func signOut(silent: Bool = false) {
        refreshToken = nil
        idToken = nil
        idTokenExpiry = .distantPast
        Keychain.delete(account: "refreshToken")
        storeAccount(nil)
        signedIn = false
        if !silent { loginStatus = "Signed out." }
    }

    private func restoreFromServer() async {
        guard let token = await validIdToken(force: true) else {
            restoreMessage = "Sign in again to restore purchases."
            return
        }
        let result = await KrillionAPI.restore(idToken: token)
        if let t = result.token { setUnlockToken(t) }
        restoreMessage = result.message
    }

    func restorePurchases() {
        guard refreshToken != nil else {
            restoreMessage = "Sign in first."
            return
        }
        busy = true
        Task {
            await restoreFromServer()
            busy = false
        }
    }

    // MARK: - Local history

    func dailyScore(_ date: String) -> Int? {
        (defaults.dictionary(forKey: "dailyHistory") as? [String: Int])?[date]
    }

    func archiveScore(_ day: Int) -> Int? {
        (defaults.dictionary(forKey: "archiveHistory") as? [String: Int])?[String(day)]
    }

    func saveDailyScore(_ date: String, _ score: Int) {
        var map = defaults.dictionary(forKey: "dailyHistory") as? [String: Int] ?? [:]
        map[date] = max(score, map[date] ?? 0)
        defaults.set(map, forKey: "dailyHistory")
    }

    func saveArchiveScore(_ day: Int, _ score: Int) {
        var map = defaults.dictionary(forKey: "archiveHistory") as? [String: Int] ?? [:]
        map[String(day)] = max(score, map[String(day)] ?? 0)
        defaults.set(map, forKey: "archiveHistory")
    }
}
