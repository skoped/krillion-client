package io.krillion.client

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { KrillionApp() }
    }
}

@Composable
fun KrillionApp() {
    val context = LocalContext.current
    val vm: AppViewModel = viewModel()
    val prefs = vm.prefs
    var dark by remember { mutableStateOf(prefs.darkMode) }
    var monet by remember { mutableStateOf(prefs.monet) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showLogin by remember { mutableStateOf(false) }
    val ui by vm.ui.collectAsState()

    KrillionTheme(dark = dark, monet = monet) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                    ) {
                        NavigationBarItem(
                            selected = tab == 0,
                            onClick = { tab = 0 },
                            icon = { Icon(AppIcons.Dive, contentDescription = "Dive") },
                            label = { Text("Dive") }
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Icon(AppIcons.Archive, contentDescription = "Archive") },
                            label = { Text("Archive") }
                        )
                        NavigationBarItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Icon(AppIcons.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") }
                        )
                    }
                }
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .statusBarsPadding()
                ) {
                    when (tab) {
                        0 -> DiveScreen(vm = vm, onOpenArchive = { tab = 1 })
                        1 -> ArchiveScreen(vm = vm, onPlay = { day ->
                            showLogin = false
                            vm.openArchive(day)
                            tab = 0
                        })
                        else -> SettingsScreen(
                            vm = vm,
                            darkMode = dark,
                            monet = monet,
                            onDarkChange = { dark = it; prefs.darkMode = it },
                            onMonetChange = { monet = it; prefs.monet = it },
                            onSignIn = { vm.clearLoginStatus(); showLogin = true }
                        )
                    }
                }
            }
            if (showLogin) {
                LoginScreen(vm = vm, onClose = { showLogin = false })
            }
        }

        LaunchedEffect(tab) {
            if (tab == 0) vm.openToday()
            if (tab == 1) vm.refreshTodayInfo()
        }
    }
}
