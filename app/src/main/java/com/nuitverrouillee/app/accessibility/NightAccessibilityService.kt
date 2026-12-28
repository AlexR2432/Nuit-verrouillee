package com.nuitverrouillee.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.nuitverrouillee.app.core.CallHelper
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.PanicGestureDetector
import com.nuitverrouillee.app.core.UiGuard
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.service.Notifications

/**
 * Chien de garde et capteur du geste d'urgence.
 *
 * - ne lit PAS le contenu des fenêtres (canRetrieveWindowContent=false) ;
 * - filtre les touches volume uniquement quand l'écran de verrou n'est pas au premier plan ;
 * - si une app non autorisée passe au premier plan pendant le verrou, ramène l'écran de verrou
 *   et referme le volet de notifications.
 */
class NightAccessibilityService : AccessibilityService() {

    private var lastReassertAt = 0L

    private val gesture = PanicGestureDetector(
        onTriggered = {
            NightModeController.get(this).beginEmergency("gesture")
        }
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        EventLog.get(this).append(LogEvent.TIER, "accessibility_connected")
        Notifications.cancelAccessibilityAlert(this)
        // Le système relance le service (démarrage, réactivation manuelle) : réarmer les
        // alarmes sans lancer le verrou ni d'interface.
        NightModeController.get(this).onAccessibilityConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val controller = NightModeController.get(this)
        if (controller.session.value == null) return
        if (packageName == applicationContext.packageName) return
        // Le volet, les réglages rapides et le keyguard appartiennent à SystemUI.
        // On referme le volet sans relancer l'écran de verrou : relancer ici volerait
        // le focus à la confirmation d'épinglage système, qui n'apparaîtrait jamais.
        if (packageName == SYSTEM_UI) {
            // GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE n'existe qu'à partir d'API 31.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                } catch (_: Throwable) {
                }
            }
            return
        }
        if (isAllowedPackage(packageName)) return
        if (CallHelper.isInCall(this)) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastReassertAt < 800L) return
        lastReassertAt = now
        Kiosk.launchLock(this)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (NightModeController.get(this).session.value == null) return false
        // Pendant un appel ou une sonnerie, les touches volume doivent garder leur rôle
        // système (volume d'appel, mise en silencieux de l'alarme).
        if (UiGuard.alarmVisible || CallHelper.isInCall(this)) return false
        val interactive = try {
            getSystemService(PowerManager::class.java)?.isInteractive ?: true
        } catch (_: Throwable) {
            true
        }
        // Écran éteint : l'Activity de verrouillage ne reçoit pas les touches, c'est le
        // service qui doit capter le geste d'urgence (même si lockVisible est resté vrai).
        // Écran allumé : l'Activity au premier plan gère elle-même ses touches.
        if (interactive && UiGuard.lockVisible) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                gesture.onVolumeDown(event.action == KeyEvent.ACTION_DOWN)
                return true
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (event.action == KeyEvent.ACTION_DOWN) gesture.onVolumeUpPressed()
                return true
            }
        }
        return false
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
        gesture.reset()
    }

    private fun isAllowedPackage(packageName: String): Boolean {
        if (packageName in ALLOWED_PACKAGES) return true
        val lower = packageName.lowercase()
        // Composeurs ColorOS / AOSP et interface d'appel : noms variables selon la build.
        return lower.contains("dialer") ||
            lower.contains("incallui") ||
            lower.contains("telecom") ||
            lower.contains("phone") ||
            lower.contains("contacts")
    }

    companion object {
        /** Instance active du service (toujours nettoyée dans onUnbind/onDestroy). */
        @Volatile
        private var instance: NightAccessibilityService? = null

        /**
         * Éteint réellement l'écran via GLOBAL_ACTION_LOCK_SCREEN (API 28+). Retourne false
         * si le service n'est pas actif ou si l'action est refusée.
         *
         * Utilisé uniquement en fin de session lorsque l'écran était en noir pur, pour
         * endormir l'appareil sans laisser l'accueil s'afficher en pleine lumière. Il n'est
         * PAS utilisé pendant le verrou : sur ColorOS 17, une fois l'appareil non interactif,
         * les touches volume partent vers MediaSessionService et le geste d'urgence physique
         * n'est plus reçu par [onKeyEvent].
         */
        fun lockScreenNow(): Boolean {
            val service = instance ?: return false
            return try {
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } catch (_: Throwable) {
                false
            }
        }

        private const val SYSTEM_UI = "com.android.systemui"
        private val ALLOWED_PACKAGES = setOf(
            "com.android.permissioncontroller",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.emergency",
            "com.android.server.telecom",
            "com.coloros.phone",
            "com.oplus.phone",
            "com.coloros.alarmclock",
            "com.oplus.alarmclock"
        )
    }
}
