import Foundation
import SwiftUI

/// Facts about krillion.io read from the live site (HTML, JS bundles and network calls).
enum Krillion {
    static let base = "https://krillion.io"
    static let firebaseApiKey = "AIzaSyBaZVDjFZV4zv5OaOApvy-nVQSOl0bf_ok"
    static let firebaseAuthDomain = "krillion.io"
    static let firebaseProjectId = "krillion-io"
    static let firebaseAppId = "1:167885572463:web:e35c5630d193922e33409a"

    /// Dive #1 was played on this date (America/New_York).
    static let dayOne = "2026-07-16"
    static let rounds = 7
    static let answerMs: Double = 25_000
    static let previewMs: Double = 2_500
    static let maxScore = 700
    static let metresPerPoint = 10
}

struct Tier: Identifiable, Equatable {
    let id: String
    let name: String
    let score: Int
    let emoji: String
    let blurb: String
    let color: Color
}

let allTiers: [Tier] = [
    Tier(id: "plankton", name: "Plankton", score: 10, emoji: "🫧", blurb: "The answer everyone blurts out.", color: Color(red: 0.56, green: 0.64, blue: 0.77)),
    Tier(id: "tooclever", name: "Too Clever", score: 15, emoji: "🤡", blurb: "A famously “obscure” pick. Everyone reaches for it.", color: Color(red: 1.0, green: 0.62, blue: 0.26)),
    Tier(id: "schooler", name: "Schooler", score: 30, emoji: "🐟", blurb: "Solid — swims with the school.", color: Color(red: 0.30, green: 0.89, blue: 1.0)),
    Tier(id: "rare", name: "Rare", score: 60, emoji: "🦑", blurb: "Genuinely uncommon. Nice pull.", color: Color(red: 1.0, green: 0.32, blue: 0.32)),
    Tier(id: "deepcut", name: "Deep Cut", score: 85, emoji: "🏮", blurb: "True obscurity. Few go this deep.", color: Color(red: 0.62, green: 0.48, blue: 1.0)),
    Tier(id: "krillion", name: "One in a Krillion", score: 100, emoji: "🌟", blurb: "The designated gem. Trench floor.", color: Color(red: 1.0, green: 0.82, blue: 0.40))
]

func tier(for id: String?) -> Tier? {
    guard let id = id else { return nil }
    return allTiers.first { $0.id == id }
}

struct ScoreBand {
    let min: Int
    let tierId: String
    let range: String
    let verdict: String
}

let scoreBands: [ScoreBand] = [
    ScoreBand(min: 0, tierId: "plankton", range: "0–150", verdict: "Plankton. Plenty of ocean left down there."),
    ScoreBand(min: 151, tierId: "schooler", range: "151–250", verdict: "Schooler. Swimming with the school."),
    ScoreBand(min: 251, tierId: "rare", range: "251–350", verdict: "Rare. Below the thermocline. Nice."),
    ScoreBand(min: 351, tierId: "deepcut", range: "351–449", verdict: "Deep cut. Seriously deep dive."),
    ScoreBand(min: 450, tierId: "krillion", range: "450+", verdict: "One in a krillion. Trench dweller. Absurd.")
]

func band(for score: Int) -> ScoreBand {
    scoreBands.last { score >= $0.min } ?? scoreBands[0]
}

struct Prompt: Identifiable, Equatable {
    let id: String
    let text: String
}

struct DiveGame: Equatable {
    let game: Int
    let date: String
    let version: String
    let prompts: [Prompt]
    let isArchive: Bool
}

struct SubmitOutcome {
    var accepted = false
    var correction: String?
    var checkSpelling = false
    var rejectionReason: String?
    var answer: String?
    var displayAnswer: String?
    var tier: String?
    var score = 0
    var quip: String?
    var receipt: String?
    var blocked = false
}

struct CompleteOutcome: Equatable {
    var betterThan: Double?
    var dist: [Int] = []
    var sample = 0
}

struct RoundResult: Identifiable, Equatable {
    let id = UUID()
    let promptId: String
    let promptText: String
    let rawAnswer: String?
    let answer: String?
    let displayAnswer: String?
    let tier: String?
    let score: Int
    let quip: String?
    let receipt: String?
}

struct Account: Equatable {
    var uid: String
    var email: String
    var name: String
    var photo: String
}

enum ArchiveLoad {
    case ok(DiveGame)
    case locked
    case missing
    case fail(String)
}

/// Date label for a dive number (dive #1 = 2026-07-16, America/New_York).
func dayDate(_ day: Int) -> String {
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "America/New_York") ?? .current
    let parse = DateFormatter()
    parse.locale = Locale(identifier: "en_US_POSIX")
    parse.timeZone = cal.timeZone
    parse.dateFormat = "yyyy-MM-dd"
    guard let start = parse.date(from: Krillion.dayOne),
          let date = cal.date(byAdding: .day, value: day - 1, to: start) else { return "" }
    let out = DateFormatter()
    out.locale = Locale(identifier: "en_US")
    out.timeZone = cal.timeZone
    out.dateFormat = "EEE, MMM d"
    return out.string(from: date)
}

/// Colour tokens for the ocean UI.
enum Palette {
    static let surface = Color(red: 0.043, green: 0.29, blue: 0.43)
    static let mid = Color(red: 0.031, green: 0.14, blue: 0.25)
    static let deep = Color(red: 0.012, green: 0.027, blue: 0.07)
    static let background = Color(red: 0.02, green: 0.04, blue: 0.078)
    static let cyan = Color(red: 0.30, green: 0.89, blue: 1.0)
    static let gold = Color(red: 1.0, green: 0.82, blue: 0.40)
    static let pink = Color(red: 1.0, green: 0.616, blue: 0.69)
}

func formatMetres(_ value: Int) -> String {
    let f = NumberFormatter()
    f.numberStyle = .decimal
    f.locale = Locale(identifier: "en_US")
    return f.string(from: NSNumber(value: value)) ?? "\(value)"
}

func formatPercent(_ v: Double) -> String {
    let p = v <= 1.0 ? v * 100.0 : v
    return String(format: "%.1f", p)
}
