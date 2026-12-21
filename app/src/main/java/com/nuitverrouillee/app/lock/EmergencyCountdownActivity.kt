package com.nuitverrouillee.app.lock

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.UiGuard
import com.nuitverrouillee.app.ui.theme.Moon
import com.nuitverrouillee.app.ui.theme.MoonDim
import com.nuitverrouillee.app.ui.theme.NightTheme
import com.nuitverrouillee.app.ui.theme.Surface2
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compte à rebours de réflexion. Même taskAffinity que l'écran de verrou pour rester
 * ouvrable pendant l'épinglage. L'écran reste allumé pendant le décompte.
 */
class EmergencyCountdownActivity : ComponentActivity() {

    private var remaining by mutableIntStateOf(0)
    private var total by mutableIntStateOf(60)
    private var method: String = "unknown"
    private var finished = false
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (NightModeController.get(this).session.value == null) {
            finish()
            return
        }
        method = intent.getStringExtra(EXTRA_METHOD) ?: "unknown"
        total = NightModeController.get(this).emergencyCountdownSeconds()
        remaining = total
        UiGuard.emergencyVisible = true

        Kiosk.applyLockWindow(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Le compte à rebours ne se ferme pas par le bouton retour.
            }
        })

        setContent {
            NightTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "DÉVERROUILLAGE D'URGENCE",
                            color = Moon,
                            fontSize = 13.sp,
                            letterSpacing = 2.sp
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = remaining.toString(),
                            fontSize = 96.sp,
                            fontWeight = FontWeight.Thin,
                            color = Color(0xFFE9EEF7)
                        )
                        Text(
                            "seconde(s) avant la fin du verrou",
                            color = MoonDim,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(26.dp))
                        LinearProgressIndicator(
                            progress = {
                                (remaining.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = Moon,
                            trackColor = Surface2
                        )
                        Spacer(Modifier.height(34.dp))
                        Button(
                            onClick = { cancelCountdown() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Text("Annuler et rester verrouillé")
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Le mode redeviendra actif dès l'annulation.",
                            color = MoonDim,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        job = lifecycleScope.launch {
            val deadline = SystemClock.elapsedRealtime() + total * 1_000L
            while (!finished) {
                val left = ((deadline - SystemClock.elapsedRealtime()) / 1_000L).toInt()
                remaining = left.coerceAtLeast(0)
                if (left <= 0) break
                delay(200L)
            }
            if (!finished) unlock()
        }
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        if (!finished) {
            // Destruction externe : on ne laisse pas le mode croire qu'une sortie est en cours.
            UiGuard.emergencyVisible = false
        }
        super.onDestroy()
    }

    private fun cancelCountdown() {
        if (finished) return
        finished = true
        job?.cancel()
        UiGuard.emergencyVisible = false
        NightModeController.get(this).cancelEmergency(method)
        finish()
    }

    private fun unlock() {
        if (finished) return
        finished = true
        UiGuard.emergencyVisible = false
        // Ferme d'abord cet écran, puis libère le verrou (l'Activity de verrou s'arrête
        // via la diffusion ACTION_SESSION_ENDED).
        finish()
        NightModeController.get(this).endMode(
            NightModeController.REASON_EMERGENCY,
            emergency = true
        )
    }

    companion object {
        const val EXTRA_METHOD = "extra_method"
    }
}
