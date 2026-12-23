import SwiftUI
import WebKit
import UIKit

/// The sign-in script injected into krillion.io pages (never the /__/auth/ handler page).
/// It uses krillion.io's own Firebase project and Google provider, starts or finishes a
/// redirect sign-in inside the WebView, and sends the Firebase session to the app.
enum AuthScript {
    static let js: String = {
        """
        (function () {
          if (location.pathname.indexOf("/__/auth/") === 0) return;
          if (window.__kcAuthRunning) return;
          window.__kcAuthRunning = true;
          function send(o) {
            try { window.webkit.messageHandlers.krillionClient.postMessage(JSON.stringify(o)); } catch (e) {}
          }
          async function run() {
            var appMod = await import("https://www.gstatic.com/firebasejs/11.10.0/firebase-app.js");
            var authMod = await import("https://www.gstatic.com/firebasejs/11.10.0/firebase-auth.js");
            var cfg = {
              apiKey: "\(Krillion.firebaseApiKey)",
              authDomain: "\(Krillion.firebaseAuthDomain)",
              projectId: "\(Krillion.firebaseProjectId)",
              appId: "\(Krillion.firebaseAppId)"
            };
            var existing = appMod.getApps().filter(function (a) { return a.name === "krillion-client"; })[0];
            var app = existing || appMod.initializeApp(cfg, "krillion-client");
            var auth = authMod.getAuth(app);
            try { await authMod.getRedirectResult(auth); } catch (e) {}
            await auth.authStateReady();
            var user = auth.currentUser;
            if (!user) { await new Promise(function (r) { setTimeout(r, 1500); }); user = auth.currentUser; }
            if (user) {
              var t = await user.getIdToken(true);
              window.__kcAuthRunning = false;
              send({ ok: true, idToken: t, refreshToken: user.refreshToken || "", uid: user.uid, email: user.email || "", name: user.displayName || "", photo: user.photoURL || "" });
              return;
            }
            if (!sessionStorage.getItem("kcTried")) {
              sessionStorage.setItem("kcTried", "1");
              var provider = new authMod.GoogleAuthProvider();
              await authMod.signInWithRedirect(auth, provider);
              return;
            }
            sessionStorage.removeItem("kcTried");
            window.__kcAuthRunning = false;
            send({ ok: false, error: "Sign-in did not finish. Try again, or sign in at krillion.io in your browser." });
          }
          run().catch(function (e) {
            window.__kcAuthRunning = false;
            try { sessionStorage.removeItem("kcTried"); } catch (x) {}
            send({ ok: false, error: String((e && e.message) || e) });
          });
        })();
        """
    }()
}

struct LoginView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var status = "Opening krillion.io…"

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if !app.loginStatus.isEmpty && app.loginStatus != "Signed in." {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(app.loginStatus)
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.red)
                        Text("Tip: you can also sign in at krillion.io in your browser and play there. Guest play in this app keeps working.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }

                AuthWebView(
                    onAuth: { json in app.handleAuth(json: json) },
                    onStatus: { text in status = text }
                )
                .ignoresSafeArea(edges: .bottom)

                Text(status)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .padding(.vertical, 8)
            }
            .navigationTitle("Sign in with Google")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .onChange(of: app.signedIn) { _, signedIn in
                if signedIn && app.account != nil {
                    dismiss()
                }
            }
        }
    }
}

struct AuthWebView: UIViewRepresentable {
    let onAuth: (String) -> Void
    let onStatus: (String) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onAuth: onAuth, onStatus: onStatus)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let controller = WKUserContentController()
        controller.add(context.coordinator, name: "krillionClient")
        controller.addUserScript(
            WKUserScript(source: AuthScript.js, injectionTime: .atDocumentEnd, forMainFrameOnly: true)
        )
        config.userContentController = controller
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = context.coordinator
        web.uiDelegate = context.coordinator
        // A regular Safari user agent: Google blocks sign-in from WebViews that announce themselves.
        web.customUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
        web.load(URLRequest(url: URL(string: "https://krillion.io/account")!))
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
        let onAuth: (String) -> Void
        let onStatus: (String) -> Void

        init(onAuth: @escaping (String) -> Void, onStatus: @escaping (String) -> Void) {
            self.onAuth = onAuth
            self.onStatus = onStatus
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            if message.name == "krillionClient", let body = message.body as? String {
                onAuth(body)
            }
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard let url = webView.url?.absoluteString else { return }
            if url.contains("/__/auth/") { return }
            if url.contains("accounts.google.com") {
                onStatus("Choose your Google account…")
            } else if url.contains("krillion.io") {
                onStatus("Signing in with Google…")
            }
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = navigationAction.request.url, let host = url.host?.lowercased() else {
                decisionHandler(.allow)
                return
            }
            let allowed = host == "krillion.io" || host.hasSuffix(".krillion.io")
                || host == "accounts.google.com" || host == "accounts.youtube.com"
                || host == "apis.google.com" || host == "www.gstatic.com" || host == "gstatic.com"
                || host.hasSuffix(".google.com") || host.hasSuffix(".googleusercontent.com")
                || host.hasSuffix(".firebaseapp.com")
            if allowed {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
                UIApplication.shared.open(url)
            }
        }

        func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
            if navigationAction.targetFrame == nil {
                webView.load(navigationAction.request)
            }
            return nil
        }
    }
}
