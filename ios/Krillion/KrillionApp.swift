import SwiftUI

@main
struct KrillionApp: App {
    @StateObject private var app = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var app: AppModel
    @State private var showLogin = false

    var body: some View {
        TabView(selection: $app.selectedTab) {
            DiveView()
                .tabItem { Label("Dive", systemImage: "water.waves") }
                .tag(0)
            ArchiveView()
                .tabItem { Label("Archive", systemImage: "calendar") }
                .tag(1)
            SettingsView(onSignIn: {
                app.loginStatus = ""
                showLogin = true
            })
            .tabItem { Label("Settings", systemImage: "gearshape") }
            .tag(2)
        }
        .tint(Palette.cyan)
        .preferredColorScheme(app.darkMode ? .dark : .light)
        .task {
            app.bootstrap()
            if app.selectedTab == 0 {
                app.dive.openToday()
            }
        }
        .onChange(of: app.selectedTab) { _, tab in
            if tab == 0 { app.dive.openToday() }
            if tab == 1 { app.refreshTodayInfo() }
        }
        .fullScreenCover(isPresented: $showLogin) {
            LoginView()
                .environmentObject(app)
        }
    }
}
