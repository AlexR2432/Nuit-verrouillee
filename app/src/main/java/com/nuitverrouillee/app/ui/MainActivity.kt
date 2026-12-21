package com.nuitverrouillee.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.ui.theme.NightTheme

class MainActivity : ComponentActivity() {

    /** Introduction Compose : uniquement quand l'app est ouverte depuis l'icône. */
    private var splashVisible by mutableStateOf(false)
    private var splashNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val controller = NightModeController.get(this)
        if (savedInstanceState == null &&
            isLauncherIntent(intent) &&
            controller.session.value == null
        ) {
            splashVisible = true
            splashNonce = 1
        }
        setContent {
            NightTheme {
                Box(Modifier.fillMaxSize()) {
                    AppRoot()
                    if (splashVisible) {
                        key(splashNonce) {
                            SplashOverlay(onFinished = { splashVisible = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // singleTask : un nouvel appui sur l'icône réaffiche l'introduction.
        if (isLauncherIntent(intent) &&
            NightModeController.get(this).session.value == null
        ) {
            splashNonce++
            splashVisible = true
        }
    }

    override fun onResume() {
        super.onResume()
        val controller = NightModeController.get(this)
        // Pendant le verrou, l'écran principal ne doit jamais rester au premier plan
        // (notification, récents détournés…) : on renvoie vers l'écran de verrouillage.
        if (controller.session.value != null) {
            Kiosk.launchLock(this)
            finish()
            return
        }
        // Rattrape la fenêtre nocturne si l'app est ouverte pendant celle-ci.
        controller.onUiResume()
    }

    private fun isLauncherIntent(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            // Ouverture depuis les récents : ce n'est pas un lancement par l'icône.
            (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
}

private enum class RootScreen { MAIN, ONBOARDING, EMERGENCY, LOGS }

@Composable
private fun AppRoot() {
    var screen by rememberSaveable { mutableStateOf(RootScreen.MAIN) }

    BackHandler(enabled = screen != RootScreen.MAIN) {
        screen = RootScreen.MAIN
    }

    when (screen) {
        RootScreen.MAIN -> MainScreen(
            onOpenOnboarding = { screen = RootScreen.ONBOARDING },
            onOpenEmergency = { screen = RootScreen.EMERGENCY },
            onOpenLogs = { screen = RootScreen.LOGS }
        )

        RootScreen.ONBOARDING -> OnboardingScreen(onBack = { screen = RootScreen.MAIN })
        RootScreen.EMERGENCY -> EmergencySettingsScreen(onBack = { screen = RootScreen.MAIN })
        RootScreen.LOGS -> LogsScreen(onBack = { screen = RootScreen.MAIN })
    }
}
