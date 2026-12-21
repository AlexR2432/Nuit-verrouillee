package com.nuitverrouillee.app.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.nuitverrouillee.app.accessibility.NightAccessibilityService
import com.nuitverrouillee.app.core.CallHelper
import com.nuitverrouillee.app.core.EmergencyCode
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.LockTier
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.PanicGestureDetector
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.core.UiGuard
import com.nuitverrouillee.app.data.EmergencyMethod
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.data.VipContact
import com.nuitverrouillee.app.service.Notifications
import com.nuitverrouillee.app.ui.LockHoloOverlay
import com.nuitverrouillee.app.ui.StatusPill
import com.nuitverrouillee.app.ui.theme.Danger
import com.nuitverrouillee.app.ui.theme.Moon
import com.nuitverrouillee.app.ui.theme.MoonDim
import com.nuitverrouillee.app.ui.theme.Success
import com.nuitverrouillee.app.ui.theme.Surface2
import com.nuitverrouillee.app.ui.theme.Warning
import com.nuitverrouillee.app.ui.theme.NightTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Écran de verrouillage plein écran. Il gère lui-même le geste volume (au premier plan)
 * et délègue le compte à rebours à EmergencyCountdownActivity, dans la même tâche afin
 * que l'épinglage d'écran ne bloque pas son ouverture.
 */
class LockActivity : ComponentActivity() {

    private lateinit var controller: NightModeController
    private lateinit var store: SettingsStore
    private val handler = Handler(Looper.getMainLooper())
    private var sessionReceiver: BroadcastReceiver? = null
    private var screenStateReceiver: BroadcastReceiver? = null

    private var panelOpen by mutableStateOf(false)
    private var codeOpen by mutableStateOf(false)
    private var codeError by mutableStateOf(false)
    private var dimmed by mutableStateOf(false)
    private var gestureProgress by mutableIntStateOf(0)
    private var gestureRequired by mutableIntStateOf(5)
    private var nowMillis by mutableLongStateOf(System.currentTimeMillis())
    /** Hologramme de début de session : 0 = aucun, sinon durée en minutes de la session. */
    private var holoMinutes by mutableIntStateOf(0)
    private var holoSource by mutableStateOf("auto")

    private val gesture = PanicGestureDetector(
        onProgress = { done, required ->
            gestureProgress = done
            gestureRequired = required
        },
        onTriggered = { handler.post { launchCountdown("gesture") } }
    )

    /**
     * Relances d'épinglage bornées : après un `force-stop` ou un kill du processus, le
     * système ignore `startLockTask()` sans exception ni feuille de confirmation. On
     * réessaie à 1,5 s, 1 min puis 5 min, et on s'arrête dès que c'est épinglé. Sur
     * ColorOS 17 le refus a persisté au-delà de 5 min : l'épinglage reste alors absent
     * jusqu'à la session suivante, sans effet sur le verrou (overlay + accessibilité + DND).
     */
    private val pinAttemptDelays = longArrayOf(1_500L, 60_000L, 300_000L)
    private var pinAttempt = 0
    private val pinRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            if (controller.session.value == null) return
            if (Kiosk.startPinning(this@LockActivity, force = pinAttempt > 0)) return
            if (pinAttempt < pinAttemptDelays.lastIndex) {
                pinAttempt++
                handler.postDelayed(this, pinAttemptDelays[pinAttempt])
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            nowMillis = System.currentTimeMillis()
            controller.checkDeadline()
            if (controller.session.value == null) {
                finishLock()
                return
            }
            handler.postDelayed(this, 1_000L)
        }
    }

    private val relaunchRunnable = Runnable {
        if (!isFinishing && !isDestroyed &&
            controller.session.value != null &&
            Kiosk.isScreenOn(this) &&
            !UiGuard.externalUiAllowed() &&
            !CallHelper.isInCall(this)
        ) {
            Kiosk.launchLock(this)
        }
    }

    /**
     * Extinction de l'écran après inactivité — méthode retenue sur ColorOS 17 : l'écran
     * noir pur (voir [enterBlackout]). L'extinction réelle via GLOBAL_ACTION_LOCK_SCREEN
     * a été évaluée puis écartée comme mode principal : une fois l'appareil non interactif,
     * ColorOS envoie les touches volume à MediaSessionService et le service d'accessibilité
     * ne reçoit plus `onKeyEvent` ; le geste d'urgence physique ne déclenche alors plus rien.
     */
    private val screenOffRunnable = Runnable { maybeTurnScreenOff() }

    private fun armScreenOff() {
        handler.removeCallbacks(screenOffRunnable)
        if (isFinishing || isDestroyed) return
        val settings = store.current
        if (!settings.screenOffEnabled) return
        if (!Kiosk.isScreenOn(this)) return
        if (controller.session.value == null) return
        handler.postDelayed(
            screenOffRunnable,
            settings.screenOffDelaySeconds * 1_000L
        )
    }

    /** Toute touche ou toucher compte comme une interaction et relance le minuteur. */
    private fun noteInteraction() {
        if (dimmed) {
            dimmed = false
            restoreBrightness()
            EventLog.get(this).append(LogEvent.SCREEN, "on method=interaction")
            restartTicker()
        }
        armScreenOff()
    }

    private fun maybeTurnScreenOff() {
        if (isFinishing || isDestroyed) return
        if (controller.session.value == null) return
        val settings = store.current
        if (!settings.screenOffEnabled) return
        if (UiGuard.externalUiAllowed() || CallHelper.isInCall(this)) return
        if (!Kiosk.isScreenOn(this)) return
        enterBlackout()
    }

    /**
     * Écran noir pur : l'Activity reste au premier plan (le geste volume et le premier
     * toucher continuent de fonctionner), tout le contenu est masqué et la luminosité de
     * la fenêtre est forcée au minimum. FLAG_KEEP_SCREEN_ON n'est posé QUE dans cet état :
     * sans lui, le délai de veille système (souvent 30 s) endormirait réellement l'appareil
     * et rendrait le geste d'urgence inopérant. Le ticker d'horloge est arrêté pour limiter
     * les réveils CPU pendant la nuit.
     */
    private fun enterBlackout() {
        if (dimmed) return
        if (controller.session.value == null) return
        dimmed = true
        handler.removeCallbacks(ticker)
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val attrs = window.attributes
            attrs.screenBrightness = 0f
            window.attributes = attrs
        } catch (_: Throwable) {
        }
        EventLog.get(this).append(LogEvent.SCREEN, "off method=blackout")
    }

    private fun restoreBrightness() {
        try {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val attrs = window.attributes
            attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = attrs
        } catch (_: Throwable) {
        }
    }

    private fun restartTicker() {
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = NightModeController.get(this)
        store = SettingsStore.get(this)

        if (controller.session.value == null) {
            finish()
            return
        }
        // Hologramme demandé par le démarrage effectif de la session (écran déjà allumé) :
        // consommé une seule fois, à la création de l'écran de verrouillage.
        UiGuard.takeHolo()?.let { cue ->
            holoMinutes = cue.minutes
            holoSource = cue.source
        }

        Kiosk.applyLockWindow(this, turnScreenOn = false)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Verrou actif : le retour système est neutralisé.
            }
        })
        registerSessionReceiver()
        registerScreenReceiver()

        setContent {
            NightTheme(lock = true) {
                Box(Modifier.fillMaxSize()) {
                    LockSurface(
                        dimmed = dimmed,
                        nowMillis = nowMillis,
                        endMinutes = currentEndMinutes(),
                        tier = LockTier.fromName(controller.session.value?.tier ?: "DETERRENT"),
                        wakeAlarmMinutes = if (store.current.wakeAlarmEnabled) {
                            store.current.wakeAlarmMinutes
                        } else {
                            -1
                        },
                        gestureProgress = gestureProgress,
                        gestureRequired = gestureRequired,
                        hasCode = store.current.hasEmergencyCode,
                        codeFirst = store.current.emergencyMethod == EmergencyMethod.CODE,
                        vipContacts = store.current.vipContacts,
                        panelOpen = panelOpen,
                        codeOpen = codeOpen,
                        codeError = codeError,
                        onPanelChange = { panelOpen = it },
                        onCodeOpen = {
                            panelOpen = false
                            codeError = false
                            codeOpen = true
                        },
                        onCodeCancel = {
                            codeOpen = false
                            codeError = false
                        },
                        onCodeSubmit = { code -> submitCode(code) },
                        onCall112 = { call(CallHelper.EMERGENCY_NUMBER) },
                        onCallVip = { contact -> call(contact.number) }
                    )
                    val holo = holoMinutes
                    if (holo > 0) {
                        LockHoloOverlay(
                            minutes = holo,
                            source = holoSource,
                            modifier = Modifier.matchParentSize(),
                            onFinished = { holoMinutes = 0 }
                        )
                    }
                }
            }
        }
        handler.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        if (controller.session.value == null) {
            finishLock()
            return
        }
        UiGuard.lockVisible = true
        Notifications.cancelInvitation(this)
        if (!CallHelper.isInCall(this)) {
            UiGuard.externalCallUntil = 0L
        }
        Kiosk.applyLockWindow(this, turnScreenOn = false)
        // Retour au premier plan (réveil, fin d'appel, fin d'alarme) : on rend toujours
        // l'interface visible et on annule l'éventuel écran noir.
        if (dimmed) {
            dimmed = false
            restoreBrightness()
        } else {
            try {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } catch (_: Throwable) {
            }
        }
        handler.removeCallbacks(pinRunnable)
        pinAttempt = 0
        handler.postDelayed(pinRunnable, pinAttemptDelays[0])
        restartTicker()
        armScreenOff()
        serviceReassert()
    }

    override fun onPause() {
        UiGuard.lockVisible = false
        handler.removeCallbacks(pinRunnable)
        handler.removeCallbacks(screenOffRunnable)
        handler.removeCallbacks(ticker)
        super.onPause()
        if (controller.session.value == null) return
        if (UiGuard.alarmVisible || UiGuard.emergencyVisible) return
        if (CallHelper.isInCall(this)) return
        if (isFinishing || isDestroyed) return
        // Écran éteint : ne pas relancer l'Activity (elle ne doit pas se rallumer).
        if (!Kiosk.isScreenOn(this)) return
        handler.postDelayed(relaunchRunnable, 700L)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (dimmed) {
                // Premier toucher en veille noire : on rallume l'interface sans cliquer.
                noteInteraction()
                return true
            }
            noteInteraction()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        handler.postDelayed(relaunchRunnable, 300L)
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            noteInteraction()
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                gesture.onVolumeDown(event.action == KeyEvent.ACTION_DOWN)
                return true
            }

            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (event.action == KeyEvent.ACTION_DOWN) gesture.onVolumeUpPressed()
                return true
            }

            // Le retour est déjà neutralisé par OnBackPressedCallback.
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_MENU -> return true
        }
        // POWER reste au système : en mode noir il endort réellement l'appareil (AOD),
        // l'appui suivant le rallume et réaffiche le verrou (receiver ACTION_SCREEN_ON).
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        UiGuard.lockVisible = false
        sessionReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        sessionReceiver = null
        screenStateReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        screenStateReceiver = null
        gesture.reset()
        super.onDestroy()
    }

    private fun serviceReassert() {
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, com.nuitverrouillee.app.service.NightGuardService::class.java)
                    .setAction(com.nuitverrouillee.app.service.NightGuardService.ACTION_REASSERT)
            )
        } catch (_: Throwable) {
        }
    }

    private fun registerSessionReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                finishLock()
            }
        }
        try {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter(NightModeController.ACTION_SESSION_ENDED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            sessionReceiver = receiver
        } catch (_: Throwable) {
        }
    }

    private fun registerScreenReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        if (dimmed) {
                            dimmed = false
                            restoreBrightness()
                            restartTicker()
                        }
                        armScreenOff()
                    }

                    Intent.ACTION_SCREEN_OFF -> {
                        handler.removeCallbacks(screenOffRunnable)
                        handler.removeCallbacks(ticker)
                    }
                }
            }
        }
        try {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenStateReceiver = receiver
        } catch (_: Throwable) {
        }
    }

    private fun finishLock() {
        handler.removeCallbacksAndMessages(null)
        // Fin de session (06:30) alors que l'écran était en noir : on endort d'abord
        // l'écran via l'accessibilité pour que l'accueil ne s'affiche pas en pleine
        // lumière, puis on termine l'Activity une fois l'écran parti en veille.
        if (dimmed && controller.session.value == null && NightAccessibilityService.lockScreenNow()) {
            // On garde dimmed=true jusqu'à la fin : l'écran noir ne doit pas laisser
            // entrevoir l'interface pendant que le système éteint l'écran.
            handler.postDelayed({ finishLockNow() }, 500L)
            return
        }
        finishLockNow()
    }

    private fun finishLockNow() {
        dimmed = false
        Kiosk.stopPinning(this)
        Kiosk.releaseLockWindow(this)
        UiGuard.lockVisible = false
        if (UiGuard.alarmVisible || UiGuard.emergencyVisible) {
            finish()
        } else {
            finishAndRemoveTask()
        }
    }

    private fun currentEndMinutes(): Int {
        val session = controller.session.value ?: return store.current.endMinutes
        val zoned = Instant.ofEpochMilli(session.endAt).atZone(ZoneId.systemDefault())
        return zoned.hour * 60 + zoned.minute
    }

    private fun submitCode(code: String) {
        val settings = store.current
        val salt = settings.codeSalt ?: return
        val hash = settings.codeHash ?: return
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.Default) {
                EmergencyCode.verify(code, salt, hash)
            }
            if (ok) {
                codeOpen = false
                codeError = false
                launchCountdown("code")
            } else {
                codeError = true
                EventLog.get(this@LockActivity).append(LogEvent.EMERGENCY_BAD_CODE)
            }
        }
    }

    private fun launchCountdown(method: String) {
        panelOpen = false
        codeOpen = false
        gesture.reset()
        controller.beginEmergency(method)
    }

    private fun call(number: String) {
        panelOpen = false
        // L'épinglage bloquerait l'Activity du composeur : on le lève juste pour l'appel.
        Kiosk.stopPinning(this)
        val placed = CallHelper.placeCall(this, number)
        if (!placed) {
            EventLog.get(this).append(LogEvent.EMERGENCY_REQUEST, "call_failed")
        }
    }
}

@Composable
private fun LockSurface(
    dimmed: Boolean,
    nowMillis: Long,
    endMinutes: Int,
    tier: LockTier,
    wakeAlarmMinutes: Int,
    gestureProgress: Int,
    gestureRequired: Int,
    hasCode: Boolean,
    codeFirst: Boolean,
    vipContacts: List<VipContact>,
    panelOpen: Boolean,
    codeOpen: Boolean,
    codeError: Boolean,
    onPanelChange: (Boolean) -> Unit,
    onCodeOpen: () -> Unit,
    onCodeCancel: () -> Unit,
    onCodeSubmit: (String) -> Unit,
    onCall112: () -> Unit,
    onCallVip: (VipContact) -> Unit
) {
    // Écran noir pur : aucun élément émis. Le premier toucher ou la première touche rétablit l'UI.
    if (dimmed) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }
    val zoned = remember(nowMillis) {
        Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault())
    }
    val timeText = remember(zoned) { DateTimeFormatter.ofPattern("HH:mm").format(zoned) }
    val dateText = remember(zoned) {
        DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
            .format(zoned)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }
    }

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
                text = timeText,
                fontSize = 84.sp,
                fontWeight = FontWeight.Thin,
                color = MaterialTheme.colorScheme.onSurface,
                letterSpacing = 2.sp
            )
            Text(
                text = dateText,
                fontSize = 14.sp,
                color = MoonDim,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(36.dp))
            Text(
                text = "Verrouillé jusqu'à ${TimeWindow.formatTime(endMinutes)}",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (wakeAlarmMinutes >= 0) {
                Text(
                    text = "Réveil à ${TimeWindow.formatTime(wakeAlarmMinutes)}",
                    fontSize = 13.sp,
                    color = MoonDim
                )
            }
            Spacer(Modifier.height(18.dp))
            StatusPill(
                text = if (tier == LockTier.REINFORCED) "Verrou renforcé" else "Verrou dégradé",
                color = if (tier == LockTier.REINFORCED) Moon else Warning
            )
            if (gestureProgress > 0) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Geste d'urgence : $gestureProgress/$gestureRequired",
                    fontSize = 13.sp,
                    color = Warning
                )
            }
        }

        TextButton(
            onClick = { onPanelChange(true) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .alpha(0.32f)
        ) {
            Text("Sortie d'urgence", color = Moon, fontSize = 11.sp)
        }

        if (panelOpen) {
            EmergencyPanel(
                hasCode = hasCode,
                codeFirst = codeFirst,
                vipContacts = vipContacts,
                onDismiss = { onPanelChange(false) },
                onCall112 = onCall112,
                onCallVip = onCallVip,
                onCode = onCodeOpen
            )
        }

        if (codeOpen) {
            CodeEntryOverlay(
                error = codeError,
                onCancel = onCodeCancel,
                onSubmit = onCodeSubmit
            )
        }
    }
}

@Composable
private fun EmergencyPanel(
    hasCode: Boolean,
    codeFirst: Boolean,
    vipContacts: List<VipContact>,
    onDismiss: () -> Unit,
    onCall112: () -> Unit,
    onCallVip: (VipContact) -> Unit,
    onCode: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Urgence") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (codeFirst && hasCode) {
                    CodeButton(onClick = onCode)
                }
                Text(
                    "Sortie d'urgence : maintenir Volume Bas enfoncé puis, sans le relâcher, appuyer " +
                        "5 fois sur Volume Haut. Un compte à rebours annulable démarre ensuite.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onCall112,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Danger,
                        contentColor = Color.White
                    )
                ) {
                    Text("Appeler le 112")
                }
                if (vipContacts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Contacts VIP", style = MaterialTheme.typography.titleSmall)
                    vipContacts.forEach { contact ->
                        TextButton(
                            onClick = { onCallVip(contact) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${contact.name} · ${contact.number}", color = Moon)
                        }
                    }
                }
                if (!codeFirst && hasCode) {
                    CodeButton(onClick = onCode)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}

@Composable
private fun CodeButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Saisir le code de secours")
    }
}

@Composable
private fun CodeEntryOverlay(
    error: Boolean,
    onCancel: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Code de secours", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            Text(
                "${code.length} / ${EmergencyCode.MAX_LENGTH} chiffres",
                fontSize = 12.sp,
                color = MoonDim
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "•".repeat(code.length),
                fontSize = 22.sp,
                letterSpacing = 6.sp,
                color = Moon
            )
            if (error) {
                Spacer(Modifier.height(8.dp))
                Text("Code incorrect", fontSize = 13.sp, color = Danger)
            }
            Spacer(Modifier.height(26.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                ).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { key ->
                            NumKey(key, Modifier.weight(1f)) {
                                code = (code + key).take(EmergencyCode.MAX_LENGTH)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumKey("⌫", Modifier.weight(1f)) { code = code.dropLast(1) }
                    NumKey("0", Modifier.weight(1f)) {
                        code = (code + "0").take(EmergencyCode.MAX_LENGTH)
                    }
                    NumKey(
                        label = "OK",
                        modifier = Modifier.weight(1f),
                        accent = true,
                        enabled = code.length >= EmergencyCode.MIN_LENGTH
                    ) {
                        onSubmit(code)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onCancel) {
                Text("Annuler", color = MoonDim)
            }
        }
    }
}

@Composable
private fun NumKey(
    label: String,
    modifier: Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(56.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = if (accent) Moon else MaterialTheme.colorScheme.onSurface,
            disabledContentColor = Surface2
        )
    ) {
        Text(label, fontSize = 20.sp)
    }
}
