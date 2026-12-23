import SwiftUI

struct DiveView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        DiveScreen(engine: app.dive)
    }
}

struct DiveScreen: View {
    @ObservedObject var engine: DiveEngine
    @EnvironmentObject var app: AppModel

    // Animation state for the liquid glass bubble, the pop and the sink.
    @State private var visualScore = 0
    @State private var bubbleVisible = false
    @State private var bubbleScale: CGFloat = 0.01
    @State private var bubbleOpacity: Double = 0
    @State private var bubbleKrillVisible = true
    @State private var freeKrillVisible = true
    @State private var burst: Double = 1
    @State private var sinking = false
    @FocusState private var answerFocused: Bool

    var body: some View {
        ZStack {
            if engine.phase == .done {
                ResultsView(engine: engine)
            } else {
                gameScreen
            }
        }
        .onChange(of: engine.totalScore) { oldValue, newValue in
            if newValue == 0 && oldValue != 0 {
                resetAnimation()
                return
            }
            if newValue > oldValue {
                popBubbleAndSink(to: newValue)
            }
        }
        .onChange(of: engine.game) { _, _ in
            resetAnimation()
        }
        .onChange(of: engine.preview) { _, preview in
            if !preview && engine.phase == .answering {
                answerFocused = true
            }
        }
        .onChange(of: engine.roundIndex) { _, _ in
            if engine.phase == .answering && !engine.preview {
                answerFocused = true
            }
        }
    }

    private func resetAnimation() {
        visualScore = 0
        bubbleVisible = false
        bubbleOpacity = 0
        bubbleScale = 0.01
        bubbleKrillVisible = true
        freeKrillVisible = true
        burst = 1
        sinking = false
    }

    /// 1. A Liquid Glass bubble wraps the krill. 2. It pops. 3. The krill drops and sinks.
    private func popBubbleAndSink(to newScore: Int) {
        bubbleKrillVisible = true
        freeKrillVisible = false
        bubbleOpacity = 0
        bubbleScale = 0.01
        bubbleVisible = true
        withAnimation(.spring(response: 0.42, dampingFraction: 0.58)) {
            bubbleScale = 1.0
            bubbleOpacity = 1.0
        }
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 440_000_000)
            // Pop: the bubble swells and fades, and the krill drops out of it.
            bubbleKrillVisible = false
            freeKrillVisible = true
            withAnimation(.easeOut(duration: 0.2)) {
                bubbleScale = 1.4
                bubbleOpacity = 0
            }
            burst = 0
            withAnimation(.easeOut(duration: 1.5)) {
                burst = 1
            }
            withAnimation(.spring(response: 1.15, dampingFraction: 0.82)) {
                visualScore = newScore
                sinking = true
            }
            try? await Task.sleep(nanoseconds: 260_000_000)
            bubbleVisible = false
            try? await Task.sleep(nanoseconds: 950_000_000)
            sinking = false
        }
    }

    private var depthFraction: Double {
        let raw = Double(visualScore) / Double(Krillion.maxScore)
        return min(max(raw, 0), 1)
    }

    private var gameScreen: some View {
        ZStack {
            OceanBackgroundView(
                depthFraction: depthFraction,
                burst: burst,
                burstCenter: CGPoint(x: 0.5, y: 0.42),
                sinking: sinking
            )
            VStack(spacing: 0) {
                DiveHeader(engine: engine)
                playArea
                bottomPanel
            }
        }
    }

    private var playArea: some View {
        GeometryReader { play in
            let travel = max(play.size.height - 170, 10)
            let y = travel * depthFraction
            ZStack(alignment: .top) {
                // Depth ruler.
                HStack {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("0m")
                        Spacer()
                        Text("1,750m")
                        Spacer()
                        Text("3,500m")
                        Spacer()
                        Text("5,250m")
                        Spacer()
                        Text("7,000m · TRENCH").foregroundStyle(Palette.gold.opacity(0.6))
                    }
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundStyle(.white.opacity(0.38))
                    Spacer()
                }
                .padding(.leading, 18)
                .padding(.vertical, 34)

                // The krill and its bubble.
                TimelineView(.animation) { timeline in
                    let wiggle = sin(timeline.date.timeIntervalSinceReferenceDate * 3.0)
                    ZStack {
                        if bubbleVisible {
                            ZStack {
                                if bubbleKrillVisible {
                                    KrillView(tilt: -8, wiggle: wiggle, glow: false)
                                        .frame(width: 82, height: 50)
                                }
                            }
                            .frame(width: 134, height: 134)
                            .liquidGlassBubble(tint: Palette.cyan.opacity(0.35))
                            .overlay(
                                Circle()
                                    .fill(
                                        RadialGradient(
                                            colors: [.white.opacity(0.35), .clear],
                                            center: .topLeading,
                                            startRadius: 4,
                                            endRadius: 78
                                        )
                                    )
                                    .allowsHitTesting(false)
                            )
                            .scaleEffect(bubbleScale)
                            .opacity(bubbleOpacity)
                        }
                        if freeKrillVisible {
                            KrillView(tilt: sinking ? -18 : wiggle * 4, wiggle: wiggle)
                                .frame(width: 124, height: 72)
                                .scaleEffect(sinking ? 0.94 : 1)
                        }
                    }
                    .frame(width: 170, height: 170)
                }
                .frame(maxWidth: .infinity)
                .offset(y: y)
            }
        }
    }

    @ViewBuilder
    private var bottomPanel: some View {
        switch engine.phase {
        case .loading:
            HStack(spacing: 12) {
                ProgressView()
                Text("Descending…").font(.system(.body, design: .monospaced))
            }
            .frame(maxWidth: .infinity)
            .padding(20)
            .liquidGlassCard(cornerRadius: 30)
            .padding(.horizontal, 12)
            .padding(.bottom, 8)

        case .locked:
            LockedPanel()
                .padding(.horizontal, 12)
                .padding(.bottom, 8)

        case .error:
            ErrorPanel(engine: engine)
                .padding(.horizontal, 12)
                .padding(.bottom, 8)

        case .answering:
            AnsweringPanel(engine: engine, focus: $answerFocused)
                .padding(.horizontal, 12)
                .padding(.bottom, 8)

        case .feedback:
            FeedbackPanel(engine: engine)
                .padding(.horizontal, 12)
                .padding(.bottom, 8)

        case .completing:
            HStack(spacing: 12) {
                ProgressView()
                Text("Tallying your dive…").font(.system(.body, design: .monospaced))
            }
            .frame(maxWidth: .infinity)
            .padding(20)
            .liquidGlassCard(cornerRadius: 30)
            .padding(.horizontal, 12)
            .padding(.bottom, 8)

        case .done:
            EmptyView()
        }
    }
}

struct DiveHeader: View {
    @ObservedObject var engine: DiveEngine
    @EnvironmentObject var app: AppModel

    private var title: String {
        if let g = engine.game {
            return g.isArchive ? "ARCHIVE #\(g.game)" : "DIVE #\(g.game)"
        }
        if let d = engine.archiveDay { return "ARCHIVE #\(d)" }
        let today = app.todayDayNumber.map { String($0) } ?? "…"
        return "DIVE #\(today)"
    }

    private var subtitle: String {
        if let g = engine.game, g.isArchive, !g.date.isEmpty {
            return title + " · " + g.date
        }
        return title + " · THE DAILY DIVE"
    }

    var body: some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 2) {
                Text("KRILLION")
                    .font(.system(size: 18, weight: .bold, design: .monospaced))
                    .tracking(7)
                    .foregroundStyle(.white)
                Text(subtitle)
                    .font(.system(size: 11, design: .monospaced))
                    .tracking(1)
                    .foregroundStyle(.white.opacity(0.62))
                if engine.game?.isArchive == true {
                    Button("← back to today's dive") {
                        app.dive.openToday()
                    }
                    .font(.footnote)
                    .foregroundStyle(Palette.cyan)
                    .buttonStyle(.plain)
                    .padding(.top, 4)
                }
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 0) {
                Text("SCORE")
                    .font(.system(size: 10, design: .monospaced))
                    .tracking(2)
                    .foregroundStyle(.white.opacity(0.5))
                Text("\(engine.totalScore)")
                    .font(.system(size: 22, weight: .bold, design: .monospaced))
                    .foregroundStyle(.white)
                Text("\(formatMetres(engine.depth)) m")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundStyle(Palette.cyan)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 4)
    }
}

struct LockedPanel: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("This day is locked").font(.title3.bold())
            Text("Krillion keeps earlier dives behind its one-time $5 “Unlock Unlimited” on the website. Unlock there (or restore it with the Google account that owns it) and every earlier dive plays here.")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            HStack(spacing: 10) {
                if let url = URL(string: "https://krillion.io/unlimited/classic") {
                    Link("Open krillion.io to unlock", destination: url)
                        .buttonStyle(.borderedProminent)
                }
                if app.signedIn && !app.hasUnlock {
                    Button("Restore purchase") { app.restorePurchases() }
                        .buttonStyle(.bordered)
                        .disabled(app.busy)
                }
            }
            if !app.signedIn {
                Text("Already unlocked with Google? Sign in from Settings to restore it on this device.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            if let msg = app.restoreMessage {
                Text(msg).font(.footnote).foregroundStyle(Palette.cyan)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .liquidGlassCard(cornerRadius: 30)
    }
}

struct ErrorPanel: View {
    @ObservedObject var engine: DiveEngine
    @EnvironmentObject var app: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(engine.errorMessage ?? "Something went wrong.")
                .font(.headline)
            HStack(spacing: 10) {
                Button("Try again") { app.dive.openToday(force: true) }
                    .buttonStyle(.borderedProminent)
                Button("Today's dive") { app.dive.openToday(force: true) }
                    .buttonStyle(.bordered)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .liquidGlassCard(cornerRadius: 30)
    }
}

struct AnsweringPanel: View {
    @ObservedObject var engine: DiveEngine
    var focus: FocusState<Bool>.Binding

    var body: some View {
        let prompt = engine.currentPrompt
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("ROUND \(engine.roundIndex + 1) / \(Krillion.rounds)")
                    .font(.system(size: 11, weight: .semibold, design: .monospaced))
                    .tracking(1.5)
                    .foregroundStyle(.secondary)
                Spacer()
                Text(engine.preview ? "get ready…" : String(format: "%.1fs", engine.remainingMs / 1000))
                    .font(.system(size: 13, weight: .bold, design: .monospaced))
                    .foregroundStyle(engine.preview ? Palette.cyan.opacity(0.7) : (engine.remainingMs < 6000 ? Color.red : Palette.cyan))
            }

            GeometryReader { bar in
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.14))
                    Capsule()
                        .fill(engine.preview ? Palette.cyan.opacity(0.5) : Palette.cyan)
                        .frame(width: bar.size.width * (engine.preview ? 1 : min(max(engine.remainingMs / Krillion.answerMs, 0), 1)))
                }
            }
            .frame(height: 6)

            Text(prompt?.text ?? "")
                .font(.system(size: 21, weight: .bold))
                .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 10) {
                TextField(
                    engine.preview ? "Get ready…" : "type your answer…",
                    text: Binding(
                        get: { engine.answerText },
                        set: { engine.updateAnswer($0) }
                    )
                )
                .focused(focus)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled(false)
                .submitLabel(.send)
                .onSubmit { engine.submit() }
                .disabled(engine.preview || engine.busy)
                .padding(.horizontal, 14)
                .padding(.vertical, 11)
                .background(.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(.white.opacity(0.18), lineWidth: 1)
                )

                Button {
                    engine.submit()
                    focus.wrappedValue = false
                } label: {
                    if engine.busy {
                        ProgressView().controlSize(.small)
                    } else {
                        Text("DIVE")
                            .font(.system(size: 12, weight: .bold, design: .monospaced))
                            .padding(.horizontal, 4)
                    }
                }
                .disabled(engine.preview || engine.busy || engine.answerText.trimmingCharacters(in: .whitespaces).isEmpty)
                .buttonStyle(.borderedProminent)
                .tint(Palette.cyan.opacity(0.85))
            }

            if let c = engine.correction {
                Text("Did you mean “\(c)”? It's filled in — tap DIVE to send it.")
                    .font(.footnote)
                    .foregroundStyle(Palette.cyan)
            }
            if let r = engine.rejection {
                Text(r)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.red)
            }
            Text("rarer answers sink deeper · every point is 10 m down")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(.secondary)
        }
        .padding(18)
        .liquidGlassCard(cornerRadius: 30)
    }
}

struct FeedbackPanel: View {
    @ObservedObject var engine: DiveEngine

    var body: some View {
        if let r = engine.lastResult {
            let t = tier(for: r.tier)
            let accent = t?.color ?? Palette.cyan
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("ROUND \(engine.roundIndex + 1) / \(Krillion.rounds)")
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .tracking(1.5)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Text(t != nil ? "+\(r.score) · \(formatMetres(r.score * 10)) m deeper" : "no echo")
                        .font(.system(size: 13, weight: .bold, design: .monospaced))
                        .foregroundStyle(t != nil ? accent : .secondary)
                }
                HStack(spacing: 10) {
                    if let t = t {
                        Text(t.emoji).font(.system(size: 30))
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t?.name ?? "Missed")
                            .font(.title3.bold())
                            .foregroundStyle(accent)
                        if let shown = r.displayAnswer ?? r.answer {
                            Text(shown).font(.headline)
                        }
                    }
                    Spacer()
                    Text(t != nil ? "+\(r.score)" : "0")
                        .font(.system(size: 32, weight: .black, design: .monospaced))
                        .foregroundStyle(accent)
                }
                Text(r.promptText)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                if let q = r.quip {
                    Text(q).font(.subheadline)
                }
                Text("tap to continue →")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundStyle(Palette.cyan)
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .padding(18)
            .liquidGlassCard(cornerRadius: 30)
            .contentShape(RoundedRectangle(cornerRadius: 30, style: .continuous))
            .onTapGesture { engine.next() }
            .task(id: r.id) {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if engine.phase == .feedback && engine.lastResult?.id == r.id {
                    engine.next()
                }
            }
        }
    }
}

struct DistChart: View {
    let dist: [Int]
    let score: Int

    var body: some View {
        VStack(spacing: 4) {
            Canvas { context, size in
                guard !dist.isEmpty else { return }
                let maxV = max(dist.max() ?? 1, 1)
                let bw = size.width / CGFloat(dist.count)
                let me = min(max(score * dist.count / (Krillion.maxScore + 1), 0), dist.count - 1)
                for (i, v) in dist.enumerated() {
                    let bh = CGFloat(v) / CGFloat(maxV) * (size.height - 4)
                    let rect = CGRect(x: CGFloat(i) * bw + 1.5, y: size.height - bh, width: bw - 3, height: bh)
                    let color = i == me ? Palette.gold : Palette.cyan.opacity(0.55)
                    context.fill(Path(roundedRect: rect, cornerRadius: 2.5), with: .color(color))
                }
            }
            .frame(height: 70)
            HStack {
                Text("0")
                Spacer()
                Text("350")
                Spacer()
                Text("700")
            }
            .font(.system(size: 10, design: .monospaced))
            .foregroundStyle(.secondary)
        }
    }
}

struct ResultsView: View {
    @ObservedObject var engine: DiveEngine
    @EnvironmentObject var app: AppModel

    var body: some View {
        let game = engine.game
        let isArchive = game?.isArchive == true
        let score = engine.complete != nil ? engine.totalScore : (engine.savedScore ?? engine.totalScore)
        let depth = score * Krillion.metresPerPoint
        let b = band(for: score)
        let bandTier = tier(for: b.tierId)
        let fraction = min(max(Double(score) / Double(Krillion.maxScore), 0), 1)
        let gameNumber = game?.game ?? app.todayDayNumber ?? 0

        ZStack {
            OceanBackgroundView(depthFraction: fraction)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(isArchive ? "ARCHIVE #\(gameNumber) COMPLETE" : "DIVE #\(gameNumber) COMPLETE")
                        .font(.system(size: 12, design: .monospaced))
                        .tracking(2)
                        .foregroundStyle(.white.opacity(0.6))

                    VStack(spacing: 8) {
                        KrillView()
                            .frame(width: 110, height: 66)
                        if engine.complete == nil, engine.savedScore != nil {
                            Text("You already finished today's dive")
                                .font(.headline)
                            Text("One dive per day. A new dive surfaces at the next reset.")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                        }
                        Text("\(score)")
                            .font(.system(size: 56, weight: .black, design: .monospaced))
                        Text("\(formatMetres(depth)) m deep")
                            .font(.system(size: 16, design: .monospaced))
                            .foregroundStyle(Palette.cyan)
                        Text(b.verdict)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(bandTier?.color ?? Palette.cyan)
                            .multilineTextAlignment(.center)
                        if let bt = engine.complete?.betterThan {
                            Text("better than \(formatPercent(bt))% of " + (isArchive ? "day #\(gameNumber)'s original players" : "today's players"))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                        }
                        if let dist = engine.complete?.dist, !dist.isEmpty {
                            DistChart(dist: dist, score: score)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(18)
                    .liquidGlassCard(cornerRadius: 30)

                    if !engine.results.isEmpty {
                        VStack(spacing: 0) {
                            ForEach(Array(engine.results.enumerated()), id: \.element.id) { index, r in
                                ResultRow(index: index, result: r)
                            }
                        }
                        .padding(16)
                        .liquidGlassCard(cornerRadius: 26)
                    }

                    HStack(spacing: 10) {
                        if isArchive {
                            Button("More archive days") { app.selectedTab = 1 }
                                .glassProminentButton()
                                .frame(maxWidth: .infinity)
                            Button("Today's dive") { app.dive.openToday(force: true) }
                                .glassButton()
                                .frame(maxWidth: .infinity)
                        } else {
                            if engine.complete == nil && engine.savedScore != nil {
                                Button("Practice again") { app.dive.openToday(force: true, replay: true) }
                                    .glassButton()
                                    .frame(maxWidth: .infinity)
                            }
                            Button("Browse the archive") { app.selectedTab = 1 }
                                .glassProminentButton()
                                .frame(maxWidth: .infinity)
                        }
                    }

                    Text("Unofficial fan client · answers and scores come from krillion.io")
                        .font(.system(size: 11))
                        .foregroundStyle(.white.opacity(0.4))
                        .frame(maxWidth: .infinity, alignment: .center)
                }
                .padding(18)
            }
        }
    }
}

struct ResultRow: View {
    let index: Int
    let result: RoundResult

    var body: some View {
        let t = tier(for: result.tier)
        HStack(alignment: .top, spacing: 10) {
            Text("\(index + 1)")
                .font(.system(size: 12, design: .monospaced))
                .foregroundStyle(.white.opacity(0.4))
                .frame(width: 18, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(result.promptText)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Text(result.displayAnswer ?? result.answer ?? "—")
                    .font(.subheadline.weight(.semibold))
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(t?.name ?? "miss")
                    .font(.caption.bold())
                    .foregroundStyle(t?.color ?? .secondary)
                Text("+\(result.score)")
                    .font(.system(size: 14, design: .monospaced))
                    .foregroundStyle(t?.color ?? .secondary)
            }
        }
        .padding(.vertical, 7)
    }
}
