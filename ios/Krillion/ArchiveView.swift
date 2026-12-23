import SwiftUI

struct ArchiveView: View {
    @EnvironmentObject var app: AppModel

    private var background: Color {
        app.darkMode ? Palette.background : Color(red: 0.95, green: 0.97, blue: 0.99)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    unlockCard

                    if let today = app.todayDayNumber {
                        if today <= 1 {
                            Text("No earlier dives yet. Dive #1 is today.")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .padding(.top, 12)
                        } else {
                            LazyVStack(spacing: 8) {
                                ForEach(Array((1..<today).reversed()), id: \.self) { day in
                                    ArchiveRow(day: day, score: app.archiveScore(day)) {
                                        app.dive.openArchive(day)
                                        app.selectedTab = 0
                                    }
                                }
                            }
                        }
                    } else {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("Checking which dives have surfaced…")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.top, 16)
                    }
                }
                .padding(16)
            }
            .background(background.ignoresSafeArea())
            .navigationTitle("Archive")
            .task { app.refreshTodayInfo() }
        }
    }

    private var unlockCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(app.hasUnlock ? "Archive unlocked on this device. Pick any day below."
                 : "Krillion keeps earlier dives behind its one-time $5 “Unlock Unlimited” on the website. After you unlock there, or restore it with your Google account, every day below plays here.")
                .font(.footnote)
                .foregroundStyle(.secondary)
            if !app.hasUnlock {
                HStack(spacing: 10) {
                    if let url = URL(string: "https://krillion.io/unlimited/classic") {
                        Link("Unlock on krillion.io", destination: url)
                            .buttonStyle(.borderedProminent)
                    }
                    if app.signedIn {
                        Button("Restore") { app.restorePurchases() }
                            .buttonStyle(.bordered)
                            .disabled(app.busy)
                    }
                }
                if !app.signedIn {
                    Text("Already unlocked? Sign in from Settings, then tap Restore.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            if let msg = app.restoreMessage {
                Text(msg)
                    .font(.caption)
                    .foregroundStyle(Palette.cyan)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

struct ArchiveRow: View {
    let day: Int
    let score: Int?
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("DAY #\(day)")
                        .font(.system(size: 15, weight: .bold, design: .monospaced))
                        .tracking(1)
                    Text(dayDate(day))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                if let score = score {
                    Text("\(score) pts")
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(Palette.cyan)
                        .padding(.trailing, 6)
                }
                Text("play ▸")
                    .font(.system(size: 13, weight: .bold, design: .monospaced))
                    .foregroundStyle(Palette.gold)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
