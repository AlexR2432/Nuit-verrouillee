package com.nuitverrouillee.app.core

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nuitverrouillee.app.accessibility.NightAccessibilityService
import com.nuitverrouillee.app.alarm.AlarmActivity
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.lock.LockActivity
import com.nuitverrouillee.app.service.Notifications

enum class LockTier(val label: String) {
    REINFORCED("Renforcé"),
    DETERRENT("Dégradé");

    companion object {
        fun fromName(value: String): LockTier =
            entries.firstOrNull { it.name == value } ?: DETERRENT
    }
}

/**
 * Moteur de confinement niveau N2 (sans Device Owner) :
 *  - épinglage d'écran (startLockTask) ;
 *  - plein écran immersif ;
 *  - relance de l'écran de verrou depuis l'arrière-plan (grâce à SYSTEM_ALERT_WINDOW) ;
 *  - chien de garde par le service d'accessibilité.
 *
 * Les seules références statiques sont l'Application et un overlay éphémère (retiré
 * après 2,5 s) : aucune Activity n'est conservée.
 */
@android.annotation.SuppressLint("StaticFieldLeak")
object Kiosk {

    /** Délai minimal entre deux demandes d'épinglage (confirmation système obligatoire). */
    private const val PIN_RETRY_MS = 5 * 60_000L

    fun detectTier(context: Context): LockTier {
        val overlay = Settings.canDrawOverlays(context)
        val accessibility = isAccessibilityEnabled(context)
        val dnd = DndController.hasAccess(context)
        return if (overlay && accessibility && dnd) LockTier.REINFORCED else LockTier.DETERRENT
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        return try {
            val component = ComponentName(context, NightAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            enabled.split(':').any {
                it.equals(component.flattenToString(), ignoreCase = true) ||
                    it.equals(component.flattenToShortString(), ignoreCase = true)
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Affiche l'écran de verrou. Android 12+ bloque un démarrage d'Activity depuis
     * l'arrière-plan, **même avec SYSTEM_ALERT_WINDOW**, tant que l'app n'a aucune
     * fenêtre système visible (`callingUidHasNonAppVisibleWindow=false`, constaté après
     * un redémarrage). On crée donc une fenêtre overlay transparente de 1 px le temps
     * du lancement : elle rend l'exemption effective. Si le lancement reste bloqué
     * (politique OEM), une notification à intention plein écran prend le relais : le
     * système affiche alors le verrou quand l'écran s'allume.
     */
    fun launchLock(context: Context): Boolean {
        val ctx = context.applicationContext
        val controller = NightModeController.get(ctx)
        if (controller.session.value == null) return false
        // Écran éteint : ne rien afficher et ne pas le rallumer (exigence « aucune lumière »
        // la nuit). L'écran de verrou sera lancé au rallumage par le receiver ACTION_SCREEN_ON.
        if (!isScreenOn(ctx)) return false
        // L'écran de verrou est déjà au premier plan : le relancer provoquerait
        // onPause/onResume en boucle (service -> launchLock -> startActivity -> reassert).
        if (UiGuard.lockVisible) {
            Notifications.cancelInvitation(ctx)
            return true
        }
        if (UiGuard.alarmVisible || UiGuard.emergencyVisible) return false
        if (CallHelper.isInCall(ctx)) return false
        if (System.currentTimeMillis() < UiGuard.externalCallUntil) return false

        balContext = ctx
        ensureBalOverlay(ctx)
        handler.removeCallbacks(startLockRunnable)
        handler.postDelayed(startLockRunnable, OVERLAY_SETTLE_MS)
        handler.removeCallbacks(releaseOverlayRunnable)
        handler.postDelayed(releaseOverlayRunnable, OVERLAY_SETTLE_MS + 2_500L)
        handler.removeCallbacks(checkVisibilityRunnable)
        handler.postDelayed(checkVisibilityRunnable, OVERLAY_SETTLE_MS + 4_000L)
        return true
    }

    /** Vrai si l'écran est allumé et interactif (bouton power ou capteur). */
    fun isScreenOn(context: Context): Boolean {
        return try {
            context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        } catch (_: Throwable) {
            true
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /** Délai laissé à WindowManager pour enregistrer l'overlay avant le lancement. */
    private const val OVERLAY_SETTLE_MS = 300L

    /**
     * Overlay et contexte du lancement courant. Ce sont des références statiques
     * volontaires : l'overlay est retiré après 2,5 s et le contexte est toujours
     * l'Application (jamais une Activity), donc aucune fuite possible.
     */
    @android.annotation.SuppressLint("StaticFieldLeak")
    @Volatile
    private var balOverlay: View? = null

    @android.annotation.SuppressLint("StaticFieldLeak")
    @Volatile
    private var balContext: Context? = null

    private val startLockRunnable = Runnable {
        val ctx = balContext ?: return@Runnable
        try {
            ctx.startActivity(
                Intent(ctx, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            Notifications.postLockInvitation(ctx)
        }
    }

    private val releaseOverlayRunnable = Runnable { releaseBalOverlay() }

    private val checkVisibilityRunnable = Runnable {
        val ctx = balContext ?: return@Runnable
        val session = NightModeController.get(ctx).session.value
        if (session == null) {
            Notifications.cancelInvitation(ctx)
            return@Runnable
        }
        if (!UiGuard.lockVisible &&
            !UiGuard.alarmVisible &&
            !UiGuard.emergencyVisible &&
            !CallHelper.isInCall(ctx)
        ) {
            Notifications.postLockInvitation(ctx)
        } else {
            Notifications.cancelInvitation(ctx)
        }
    }

    private fun ensureBalOverlay(ctx: Context) {
        if (balOverlay != null) return
        if (!Settings.canDrawOverlays(ctx)) return
        try {
            val wm = ctx.getSystemService(WindowManager::class.java) ?: return
            val view = View(ctx)
            val lp = WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }
            wm.addView(view, lp)
            balOverlay = view
        } catch (_: Throwable) {
            balOverlay = null
        }
    }

    private fun releaseBalOverlay() {
        val view = balOverlay ?: return
        val ctx = balContext ?: return
        balOverlay = null
        try {
            ctx.getSystemService(WindowManager::class.java)?.removeView(view)
        } catch (_: Throwable) {
        }
    }

    fun launchAlarm(context: Context) {
        val ctx = context.applicationContext
        try {
            ctx.startActivity(
                Intent(ctx, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            // La notification plein écran reste le filet de sécurité.
        }
    }

    @Volatile
    private var pinRequestedAt = 0L

    /**
     * Sans Device Owner, Android affiche une confirmation système à chaque demande
     * d'épinglage. On ne la demande donc pas à chaque onResume (sinon les boîtes de
     * dialogue s'empilent et masquent l'écran de verrou) : au plus une fois toutes
     * les 5 minutes. Si l'utilisateur refuse, le verrou continue en mode dégradé
     * (overlay + accessibilité + DND).
     *
     * Après un `force-stop` ou un kill du processus, le système ignore silencieusement
     * `startLockTask()` (aucune exception, aucune feuille affichée, état `NONE`), et cela
     * peut durer plusieurs minutes voire jusqu'à la session suivante selon le build OEM.
     * [force] permet aux relances planifiées de l'écran de verrou de retenter malgré le
     * throttle.
     *
     * @return true si l'épinglage est actif après la demande.
     */
    fun startPinning(activity: Activity, force: Boolean = false): Boolean {
        val am = activity.getSystemService(ActivityManager::class.java) ?: return false
        if (am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) return true
        val now = SystemClock.elapsedRealtime()
        if (!force && pinRequestedAt != 0L && now - pinRequestedAt < PIN_RETRY_MS) return false
        pinRequestedAt = now
        val state = try {
            activity.startLockTask()
            am.lockTaskModeState
        } catch (t: Throwable) {
            EventLog.get(activity).append(LogEvent.RECOVERY, "PIN error=${t.javaClass.simpleName}")
            return false
        }
        EventLog.get(activity).append(LogEvent.RECOVERY, "PIN state=$state")
        return state != ActivityManager.LOCK_TASK_MODE_NONE
    }

    /** Nouvelle session ou fin de session : la prochaine entrée peut redemander l'épinglage. */
    fun resetPinning() {
        pinRequestedAt = 0L
    }

    fun stopPinning(activity: Activity) {
        val am = activity.getSystemService(ActivityManager::class.java) ?: return
        try {
            if (am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                activity.stopLockTask()
            }
        } catch (_: Throwable) {
        } finally {
            // Après un appel, l'épinglage doit pouvoir être redemandé dès le retour au
            // verrou : sinon le throttle de 5 min laisserait la session en mode dégradé.
            pinRequestedAt = 0L
        }
    }

    fun isPinned(activity: Activity): Boolean {
        val am = activity.getSystemService(ActivityManager::class.java) ?: return false
        return am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    /**
     * Plein écran immersif + capture d'écran bloquée + affichage par-dessus le keyguard.
     * [turnScreenOn] = false pour l'écran de verrouillage : il ne doit jamais rallumer
     * l'écran par lui-même (le réveil et le compte à rebours d'urgence, eux, le font).
     */
    fun applyLockWindow(activity: Activity, turnScreenOn: Boolean = true) {
        try {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            activity.setShowWhenLocked(true)
            if (turnScreenOn) {
                activity.setTurnScreenOn(true)
            }
            WindowCompat.setDecorFitsSystemWindows(activity.window, false)
            val controller = WindowCompat.getInsetsController(
                activity.window,
                activity.window.decorView
            )
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } catch (_: Throwable) {
        }
    }

    fun releaseLockWindow(activity: Activity) {
        try {
            WindowCompat.setDecorFitsSystemWindows(activity.window, true)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        } catch (_: Throwable) {
        }
    }
}
