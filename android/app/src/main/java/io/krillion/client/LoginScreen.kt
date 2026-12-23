package io.krillion.client

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * The sign-in script injected into krillion.io. It uses krillion.io's own Firebase
 * project and Google provider. It starts (or finishes) a redirect sign-in inside
 * the WebView, then hands the Firebase session to the app so the app can talk to
 * krillion.io's account endpoints with a fresh ID token. No password is ever read.
 */
object AuthScript {
    val JS: String = """
(function () {
  if (window.__kcAuthRunning) return;
  window.__kcAuthRunning = true;
  function send(o) { try { KrillionClient.onAuth(JSON.stringify(o)); } catch (e) {} }
  async function run() {
    var appMod = await import("https://www.gstatic.com/firebasejs/11.10.0/firebase-app.js");
    var authMod = await import("https://www.gstatic.com/firebasejs/11.10.0/firebase-auth.js");
    var cfg = {
      apiKey: "${Krillion.FIREBASE_API_KEY}",
      authDomain: "${Krillion.FIREBASE_AUTH_DOMAIN}",
      projectId: "${Krillion.FIREBASE_PROJECT_ID}",
      appId: "${Krillion.FIREBASE_APP_ID}"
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
""".trimIndent()
}

private fun allowedHost(host: String): Boolean {
    val h = host.lowercase()
    return h == "krillion.io" || h.endsWith(".krillion.io") ||
        h == "accounts.google.com" || h == "accounts.youtube.com" ||
        h == "apis.google.com" || h == "www.gstatic.com" || h == "gstatic.com" ||
        h.endsWith(".google.com") || h.endsWith(".googleusercontent.com") ||
        h.endsWith(".firebaseapp.com")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(vm: AppViewModel, onClose: () -> Unit) {
    val session by vm.session.collectAsState()
    val context = LocalContext.current
    var status by remember { mutableStateOf("Opening krillion.io…") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session.signedIn, session.account) {
        if (session.signedIn && session.account != null) onClose()
    }
    LaunchedEffect(session.loginStatus) {
        if (session.loginStatus.isNotEmpty() && session.loginStatus != "Signed in.") error = session.loginStatus
    }
    BackHandler { onClose() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Sign in with Google",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "krillion.io's own sign-in page · password never touches this app",
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        fontSize = 11.sp
                    )
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
            if (error != null) {
                Text(
                    text = error ?: "",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                Text(
                    text = "Tip: you can also sign in at krillion.io in your browser and play there. Guest play in this app keeps working.",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            // Progress bar marks the redirect to Google and back.
            var progress by remember { mutableStateOf(0.2f) }
            LaunchedEffect(Unit) {
                while (true) {
                    progress = if (progress >= 0.9f) 0.35f else progress + 0.05f
                    kotlinx.coroutines.delay(400)
                }
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp))

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.mediaPlaybackRequiresUserGesture = true
                        // A regular mobile Chrome user agent: Google blocks sign-in from WebViews that announce themselves.
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun onAuth(json: String) {
                                post { vm.onAuthJson(json) }
                            }
                        }, "KrillionClient")
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val uri = request.url
                                if (allowedHost(uri.host ?: "")) return false
                                openWeb(context, uri.toString())
                                return true
                            }

                            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                status = "Loading krillion.io…"
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                if (url.startsWith("https://krillion.io") && !url.contains("/__/auth/")) {
                                    status = "Signing in with Google…"
                                    view.evaluateJavascript(AuthScript.JS, null)
                                } else if (url.contains("accounts.google.com")) {
                                    status = "Choose your Google account…"
                                }
                            }
                        }
                        loadUrl("https://krillion.io/account")
                    }
                },
                update = { }
            )
            Text(
                text = status,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}
