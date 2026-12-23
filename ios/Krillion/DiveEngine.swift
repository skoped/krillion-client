import Foundation

enum DivePhase {
    case loading, locked, error, answering, feedback, completing, done
}

@MainActor
final class DiveEngine: ObservableObject {
    weak var app: AppModel?

    @Published var phase: DivePhase = .loading
    @Published var game: DiveGame?
    @Published var archiveDay: Int?
    @Published var roundIndex = 0
    @Published var preview = false
    @Published var remainingMs: Double = Krillion.answerMs
    @Published var answerText = ""
    @Published var correction: String?
    @Published var rejection: String?
    @Published var busy = false
    @Published var results: [RoundResult] = []
    @Published var lastResult: RoundResult?
    @Published var complete: CompleteOutcome?
    @Published var savedScore: Int?
    @Published var errorMessage: String?
    @Published var replay = false

    private var loadedKey: String?
    private var runId = DiveEngine.newRunId()
    private var previewDeadline = Date.distantPast
    private var answerDeadline = Date.distantPast
    private var tickerTask: Task<Void, Never>?
    private var loadTask: Task<Void, Never>?
    private var submitting = false
    private var completing = false

    var totalScore: Int { results.reduce(0) { $0 + $1.score } }
    var depth: Int { totalScore * Krillion.metresPerPoint }
    var currentPrompt: Prompt? {
        guard let g = game, g.prompts.indices.contains(roundIndex) else { return nil }
        return g.prompts[roundIndex]
    }

    static func newRunId() -> String {
        let alphabet = Array("abcdefghijklmnopqrstuvwxyz0123456789")
        let rand = String((0..<24).map { _ in alphabet.randomElement() ?? "a" })
        let stamp = String(Int(Date().timeIntervalSince1970 * 1000), radix: 36)
        return "run_" + String(repeating: "0", count: max(0, 10 - stamp.count)) + stamp + "_" + rand
    }

    private func cancelJobs() {
        loadTask?.cancel()
        tickerTask?.cancel()
        tickerTask = nil
        completing = false
        submitting = false
    }

    private func reset(archiveDay: Int?, replay: Bool) {
        phase = .loading
        game = nil
        self.archiveDay = archiveDay
        roundIndex = 0
        preview = false
        remainingMs = Krillion.answerMs
        answerText = ""
        correction = nil
        rejection = nil
        busy = false
        results = []
        lastResult = nil
        complete = nil
        savedScore = nil
        errorMessage = nil
        self.replay = replay
    }

    // MARK: - Loading

    func openToday(force: Bool = false, replay: Bool = false) {
        if !force, loadedKey == "today", phase != .loading, phase != .error { return }
        loadedKey = "today"
        cancelJobs()
        runId = DiveEngine.newRunId()
        reset(archiveDay: nil, replay: replay)
        loadTask = Task { [weak self] in
            guard let self = self else { return }
            let res = await KrillionAPI.today()
            guard !Task.isCancelled else { return }
            switch res {
            case .success(let game):
                self.game = game
                self.app?.todayDayNumber = game.game
                self.app?.todayDate = game.date
                if let done = self.app?.dailyScore(game.date), !replay {
                    self.savedScore = done
                    self.phase = .done
                } else {
                    self.phase = .answering
                    self.roundIndex = 0
                    self.results = []
                    self.startRound()
                }
            case .failure(let err):
                self.errorMessage = err.localizedDescription
                self.phase = .error
            }
        }
    }

    func openArchive(_ day: Int) {
        let key = "archive:\(day)"
        if loadedKey == key, phase != .loading, phase != .error { return }
        loadedKey = key
        cancelJobs()
        runId = DiveEngine.newRunId()
        reset(archiveDay: day, replay: false)
        loadTask = Task { [weak self] in
            guard let self = self else { return }
            var load = await KrillionAPI.archive(day: day, unlock: self.app?.unlockToken)
            if case .locked = load, self.app?.signedIn == true, self.app?.hasUnlock == false {
                // Same recovery as the website: restore purchases for the signed-in account, then retry.
                self.app?.restorePurchases()
                for _ in 0..<12 {
                    try? await Task.sleep(nanoseconds: 500_000_000)
                    if self.app?.hasUnlock == true { break }
                }
                if self.app?.hasUnlock == true, let token = self.app?.unlockToken {
                    load = await KrillionAPI.archive(day: day, unlock: token)
                }
            }
            guard !Task.isCancelled else { return }
            switch load {
            case .ok(let game):
                self.game = game
                self.phase = .answering
                self.roundIndex = 0
                self.results = []
                self.startRound()
            case .locked:
                self.phase = .locked
            case .missing:
                self.errorMessage = "That day hasn't surfaced into the archive yet."
                self.phase = .error
            case .fail(let message):
                self.errorMessage = message
                self.phase = .error
            }
        }
    }

    // MARK: - Rounds

    private func startRound(previewMs: Double = Krillion.previewMs) {
        tickerTask?.cancel()
        let now = Date()
        previewDeadline = now.addingTimeInterval(previewMs / 1000)
        answerDeadline = previewDeadline.addingTimeInterval(Krillion.answerMs / 1000)
        preview = previewMs > 0
        remainingMs = Krillion.answerMs
        busy = false
        submitting = false
        correction = nil
        rejection = nil
        tickerTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 50_000_000)
                guard let self = self else { return }
                self.tick()
            }
        }
    }

    private func tick() {
        guard phase == .answering else { return }
        let now = Date()
        if now < previewDeadline {
            if !preview { preview = true }
            return
        }
        let left = answerDeadline.timeIntervalSince(now) * 1000
        if left <= 0 {
            if !busy && !submitting { timeout() }
            return
        }
        if preview { preview = false }
        if abs(remainingMs - left) > 1 { remainingMs = left }
    }

    private func timeout() {
        tickerTask?.cancel()
        tickerTask = nil
        guard let prompt = currentPrompt else { return }
        let result = RoundResult(
            promptId: prompt.id,
            promptText: prompt.text,
            rawAnswer: nil,
            answer: nil,
            displayAnswer: nil,
            tier: nil,
            score: 0,
            quip: "Out of time.",
            receipt: nil
        )
        preview = false
        remainingMs = 0
        busy = false
        correction = nil
        rejection = nil
        lastResult = result
        results.append(result)
        phase = .feedback
    }

    func updateAnswer(_ text: String) {
        guard phase == .answering, !busy else { return }
        answerText = text
        rejection = nil
        correction = nil
    }

    func submit() {
        guard phase == .answering, !preview, !busy, !submitting else { return }
        guard let game = game, let prompt = currentPrompt, let app = app else { return }
        let answer = answerText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !answer.isEmpty else { return }
        busy = true
        submitting = true
        rejection = nil
        correction = nil
        let rid = runId
        Task { [weak self] in
            guard let self = self else { return }
            let outcome = await KrillionAPI.submit(game: game, promptId: prompt.id, answer: answer, playerId: app.playerId, runId: rid, unlock: app.unlockToken)
            self.submitting = false
            guard self.phase == .answering, self.currentPrompt?.id == prompt.id else { return }
            if outcome.accepted {
                self.tickerTask?.cancel()
                self.tickerTask = nil
                let result = RoundResult(
                    promptId: prompt.id,
                    promptText: prompt.text,
                    rawAnswer: answer,
                    answer: outcome.answer,
                    displayAnswer: outcome.displayAnswer,
                    tier: outcome.tier,
                    score: outcome.score,
                    quip: outcome.quip,
                    receipt: outcome.receipt
                )
                self.busy = false
                self.correction = nil
                self.rejection = nil
                self.preview = false
                self.remainingMs = 0
                self.lastResult = result
                self.results.append(result)
                self.phase = .feedback
            } else if let c = outcome.correction {
                self.busy = false
                self.correction = c
                self.answerText = c
                self.rejection = nil
            } else if outcome.blocked {
                self.busy = false
                self.rejection = outcome.rejectionReason ?? "Krillion blocked this request. Wait a moment and try again."
            } else {
                self.busy = false
                if let reason = outcome.rejectionReason {
                    self.rejection = reason
                } else if outcome.checkSpelling {
                    self.rejection = "Check your spelling."
                } else {
                    self.rejection = "no echo. try again"
                }
            }
        }
    }

    func next() {
        guard phase == .feedback, let game = game else { return }
        if roundIndex + 1 < game.prompts.count {
            roundIndex += 1
            answerText = ""
            correction = nil
            rejection = nil
            lastResult = nil
            startRound()
        } else {
            finish()
        }
    }

    private func finish() {
        guard let game = game, let app = app, !completing else { return }
        completing = true
        tickerTask?.cancel()
        tickerTask = nil
        phase = .completing
        busy = true
        lastResult = nil
        let resultsCopy = results
        let score = resultsCopy.reduce(0) { $0 + $1.score }
        let rid = runId
        Task { [weak self] in
            guard let self = self else { return }
            let outcome = await KrillionAPI.complete(game: game, results: resultsCopy, score: score, runId: rid, playerId: app.playerId, unlock: app.unlockToken)
            if game.isArchive {
                app.saveArchiveScore(game.game, score)
                self.savedScore = app.archiveScore(game.game)
            } else {
                app.saveDailyScore(game.date, score)
                self.savedScore = app.dailyScore(game.date)
            }
            self.completing = false
            self.complete = outcome
            self.busy = false
            self.phase = .done
        }
    }
}
