package com.nuitverrouillee.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.UiGuard
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.service.Notifications
import com.nuitverrouillee.app.ui.theme.Moon
import com.nuitverrouillee.app.ui.theme.MoonDim
import com.nuitverrouillee.app.ui.theme.NightTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Écran de réveil. Même taskAffinity que l'écran de verrouillage pour rester
 * ouvrable pendant l'épinglage d'écran. Il sonne et vibre tant que l'utilisateur
 * n'a pas arrêté ou reporté, et il survit à la fin du mode nuit.
 */
class AlarmActivity : ComponentActivity() {

    private lateinit var store: SettingsStore
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var closed = false
    private var stopReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsStore.get(this)
        UiGuard.alarmVisible = true
        if (Kiosk.detectTier(this) != com.nuitverrouillee.app.core.LockTier.REINFORCED) {
            EventLog.get(this).append(LogEvent.ALARM_FIRED, "degraded_ui")
        }

        Kiosk.applyLockWindow(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Le bouton retour ne coupe pas un réveil : il faut Appuyer sur Arrêter.
            }
        })

        registerStopReceiver()
        startRinging()

        setContent {
            NightTheme {
                AlarmSurface(
                    snoozeMinutes = store.current.snoozeMinutes,
                    onStop = { dismiss(snooze = false) },
                    onSnooze = { dismiss(snooze = true) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        UiGuard.alarmVisible = true
        Kiosk.applyLockWindow(this)
        Kiosk.startPinning(this)
    }

    override fun onDestroy() {
        stopRinging()
        stopReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        stopReceiver = null
        UiGuard.alarmVisible = false
        super.onDestroy()
    }

    private fun dismiss(snooze: Boolean) {
        if (closed) return
        closed = true
        stopRinging()
        AlarmEngine.stopAlarm(this)
        if (snooze) {
            AlarmEngine.scheduleSnooze(this, store.current.snoozeMinutes)
            EventLog.get(this).append(
                LogEvent.ALARM_SNOOZED,
                "minutes=${store.current.snoozeMinutes}"
            )
        } else {
            EventLog.get(this).append(LogEvent.ALARM_STOPPED)
        }
        Notifications.cancelAlarm(this)
        UiGuard.alarmVisible = false
        if (NightModeController.get(this).session.value != null) {
            Kiosk.launchLock(this)
        }
        finish()
    }

    private fun onExternalStop() {
        if (closed) return
        closed = true
        stopRinging()
        Notifications.cancelAlarm(this)
        UiGuard.alarmVisible = false
        finish()
    }

    private fun registerStopReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onExternalStop()
            }
        }
        try {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter(AlarmEngine.ACTION_ALARM_STOP),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            stopReceiver = receiver
        } catch (_: Throwable) {
        }
    }

    private fun startRinging() {
        val settings = store.current
        val uri: Uri = settings.alarmSoundUri?.let { Uri.parse(it) }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmActivity, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (t: Throwable) {
            EventLog.get(this).append(
                LogEvent.ALARM_FIRED,
                "sound_error=${t.javaClass.simpleName}"
            )
            player = null
        }

        try {
            @Suppress("DEPRECATION")
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            v?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 700, 700), 0)
            )
            vibrator = v
        } catch (_: Throwable) {
            vibrator = null
        }
    }

    private fun stopRinging() {
        try {
            player?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Throwable) {
        }
        player = null
        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
        }
        vibrator = null
    }
}

@Composable
private fun AlarmSurface(
    snoozeMinutes: Int,
    onStop: () -> Unit,
    onSnooze: () -> Unit
) {
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val zoned = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val timeText = DateTimeFormatter.ofPattern("HH:mm").format(zoned)
    val dateText = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
        .format(zoned)
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }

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
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "RÉVEIL",
                fontSize = 13.sp,
                color = Moon,
                letterSpacing = 4.sp
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = timeText,
                fontSize = 88.sp,
                fontWeight = FontWeight.Thin,
                color = Color(0xFFE9EEF7),
                letterSpacing = 2.sp
            )
            Text(text = dateText, fontSize = 14.sp, color = MoonDim)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Il est l'heure de se réveiller.",
                fontSize = 16.sp,
                color = Color(0xFFC9D4E6),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(40.dp))
            Button(
                onClick = onStop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = com.nuitverrouillee.app.ui.theme.Moon,
                    contentColor = Color.Black
                )
            ) {
                Text("Arrêter le réveil", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onSnooze,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Reporter de $snoozeMinutes minutes", color = Color(0xFFE9EEF7))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Le mode Ne pas déranger Priorité laisse passer les alarmes " +
                    "et les appels de vos favoris.",
                fontSize = 12.sp,
                color = MoonDim,
                textAlign = TextAlign.Center
            )
        }
    }
}
