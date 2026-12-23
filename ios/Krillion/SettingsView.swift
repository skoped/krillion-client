import SwiftUI

struct SettingsView: View {
    @EnvironmentObject var app: AppModel
    let onSignIn: () -> Void

    var body: some View {
        NavigationStack {
            Form {
                Section("Account") {
                    if app.signedIn, let acc = app.account {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(acc.name.isEmpty ? (acc.email.isEmpty ? "Signed in" : acc.email) : acc.name)
                                .font(.headline)
                            if !acc.email.isEmpty {
                                Text(acc.email)
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        HStack(spacing: 12) {
                            Button("Sign out") { app.signOut() }
                                .buttonStyle(.bordered)
                            Button("Restore purchases") { app.restorePurchases() }
                                .buttonStyle(.bordered)
                                .disabled(app.busy)
                        }
                    } else {
                        Text("You are playing as a guest. Sign in with your krillion.io Google account to restore the archive unlock on this device and keep the session saved here.")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        Button("Sign in with Google") { onSignIn() }
                            .buttonStyle(.borderedProminent)
                    }
                    if !app.loginStatus.isEmpty {
                        Text(app.loginStatus)
                            .font(.caption)
                            .foregroundStyle(Palette.cyan)
                    }
                    if let msg = app.restoreMessage {
                        Text(msg)
                            .font(.caption)
                            .foregroundStyle(Palette.cyan)
                    }
                    Text("Archive: " + (app.hasUnlock ? "unlocked on this device" : "locked (unlock on krillion.io first)"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text("Sign-in opens krillion.io's own Google sign-in page inside the app. Your password never touches this app. The session token is stored in this device's Keychain only.")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                Section("Appearance") {
                    Toggle("Dark mode", isOn: $app.darkMode)
                    Text("Deep-sea colours for the dive screen and the menus. Off = light mode.")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                Section("About") {
                    Text("Krillion Client 1.0.0")
                        .font(.headline)
                    Text("An unofficial fan client for Krillion, the daily dive at krillion.io. Not affiliated with Krillion. Questions, answers and scores come from krillion.io's own server. Every point sinks the krill 10 metres; 700 points is the trench.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    HStack(spacing: 12) {
                        Link("krillion.io", destination: URL(string: "https://krillion.io")!)
                        Link("FAQ", destination: URL(string: "https://krillion.io/faq")!)
                        Link("Privacy", destination: URL(string: "https://krillion.io/privacy")!)
                    }
                    .font(.footnote)
                    Text("the ocean continues.")
                        .font(.system(.caption, design: .monospaced))
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Settings")
        }
    }
}
