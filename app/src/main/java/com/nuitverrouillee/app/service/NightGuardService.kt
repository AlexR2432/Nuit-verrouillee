package com.nuitverrouillee.app.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.core.CallHelper
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.LockTier
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.UiGuard
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.schedule.NightScheduler

/**
 * Service de premier plan de type specialUse. Il ne « verrouille » pas à lui seul,
 * mais il est le chef d'orchestre : il surveille l'échéance, réaffiche l'écran de
 * verrou si nécessaire et se replanifie s'il est tué.
 */
class NightGuardService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private val log by lazy { EventLog.get(this) }

    private val ticker = object : Runnable {
        override fun run() {
            val controller = NightModeController.get(this@NightGuardService)
            val current = controller.session.value
            if (current == null) {
                stopSelf()
                return
            }
            controller.checkDeadline()
            val session = controller.session.value ?: return
            Notifications.updateGuard(this@NightGuardService, session.endAt, isDegraded())

            val power = getSystemService(PowerManager::class.java)
            val interactive = power?.isInteractive == true
            if (interactive &&
                !UiGuard.lockVisible &&
                !UiGuard.externalUiAllowed() &&
                !CallHelper.isInCall(this@NightGuardService)
            ) {
                Kiosk.launchLock(this@NightGuardService)
            }
            handler.postDelayed(this, TICK_INTERVAL_MS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (NightModeController.get(context).session.value == null) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // Extinction réelle par le système (bouton power ou délai de veille) ;
                    // l'écran noir du verrou, lui, est journalisé par LockActivity (blackout).
                    EventLog.get(context).append(LogEvent.SCREEN, "off origin=system")
                }

                Intent.ACTION_SCREEN_ON -> {
                    EventLog.get(context).append(LogEvent.SCREEN, "on")
                    if (UiGuard.externalUiAllowed() || CallHelper.isInCall(context)) return
                    Kiosk.launchLock(context)
                }

                Intent.ACTION_USER_PRESENT -> {
                    if (UiGuard.externalUiAllowed() || CallHelper.isInCall(context)) return
                    Kiosk.launchLock(context)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        val session = NightModeController.get(this).session.value
        if (session == null) {
            // Service démarré puis session terminée entre-temps : il faut tout de même
            // appeler startForeground() pour satisfaire la contrainte Android.
            startForegroundCompat(Notifications.buildGuard(this, System.currentTimeMillis() + 60_000L))
            stopSelf()
            return
        }
        startForegroundCompat(Notifications.buildGuard(this, session.endAt, isDegraded()))
        registerScreenReceiver()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val controller = NightModeController.get(this)
        val session = controller.session.value
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        Notifications.updateGuard(this, session.endAt, isDegraded())
        if (intent?.action == ACTION_START || intent?.action == ACTION_REASSERT) {
            if (!UiGuard.lockVisible) Kiosk.launchLock(this)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        NightScheduler.scheduleWatchdog(this)
        log.append(LogEvent.SERVICE_KILLED, "task_removed")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        if (NightModeController.get(this).session.value != null) {
            log.append(LogEvent.SERVICE_KILLED, "onDestroy")
            NightScheduler.scheduleWatchdog(this)
        }
        UiGuard.lockVisible = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Mode dégradé = une couche manque (accessibilité, overlay ou DND). */
    internal fun isDegraded(): Boolean = Kiosk.detectTier(this) != LockTier.REINFORCED

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    Notifications.ID_GUARD,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(Notifications.ID_GUARD, notification)
            }
        } catch (_: Throwable) {
            stopSelf()
        }
    }

    companion object {
        const val ACTION_START = "com.nuitverrouillee.app.action.GUARD_START"
        const val ACTION_REASSERT = "com.nuitverrouillee.app.action.GUARD_REASSERT"
        const val ACTION_STOP = "com.nuitverrouillee.app.action.GUARD_STOP"

        private const val TICK_INTERVAL_MS = 30_000L
    }
}
