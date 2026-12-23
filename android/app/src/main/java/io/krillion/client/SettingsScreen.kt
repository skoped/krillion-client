package io.krillion.client

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    darkMode: Boolean,
    monet: Boolean,
    onDarkChange: (Boolean) -> Unit,
    onMonetChange: (Boolean) -> Unit,
    onSignIn: () -> Unit
) {
    val session by vm.session.collectAsState()
    val context = LocalContext.current
    val canMonet = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "SETTINGS",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp,
            fontFamily = FontFamily.Monospace
        )

        // ------------------------------------------------ Account
        SettingsCard("Account") {
            val account = session.account
            if (session.signedIn && account != null) {
                Text(
                    text = account.name.ifEmpty { account.email.ifEmpty { "Signed in" } },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                if (account.email.isNotEmpty()) {
                    Text(
                        text = account.email,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.signOut() }) { Text("Sign out") }
                    OutlinedButton(onClick = { vm.restore() }, enabled = !session.busy) { Text("Restore purchases") }
                }
            } else {
                Text(
                    text = "You are playing as a guest. Sign in with your krillion.io Google account to restore the archive unlock on this device and keep the session saved here.",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onSignIn) { Text("Sign in with Google") }
            }
            if (session.loginStatus.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(text = session.loginStatus, color = KrillCyan, fontSize = 12.sp)
            }
            session.restoreMessage?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(text = msg, color = KrillCyan, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Archive: " + if (session.hasUnlock) "unlocked on this device" else "locked (unlock on krillion.io first)",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                fontSize = 12.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Sign-in opens krillion.io's own Google sign-in page inside the app. Your password never touches this app. The session token is stored on this device only.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        // ------------------------------------------------ Appearance
        SettingsCard("Appearance") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Dark mode",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Deep-sea colours for the dive screen and the menus.",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(checked = darkMode, onCheckedChange = onDarkChange)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Monet colours",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (canMonet) "Use your wallpaper colours (Material You). Off = the app's own palette."
                        else "Needs Android 12 or newer. The app's own palette is used on this phone.",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(checked = monet && canMonet, enabled = canMonet, onCheckedChange = onMonetChange)
            }
        }

        // ------------------------------------------------ About
        SettingsCard("About") {
            Text(
                text = "Krillion Client 1.0.0",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "An unofficial fan client for Krillion, the daily dive at krillion.io. Not affiliated with Krillion. Questions, answers and scores come from krillion.io's own server. Every point sinks the krill 10 metres; 700 points is the trench.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openWeb(context, "https://krillion.io") }) { Text("krillion.io") }
                OutlinedButton(onClick = { openWeb(context, "https://krillion.io/faq") }) { Text("FAQ") }
                OutlinedButton(onClick = { openWeb(context, "https://krillion.io/privacy") }) { Text("Privacy") }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "the ocean continues.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(),
                color = KrillCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
