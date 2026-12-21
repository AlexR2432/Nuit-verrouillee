package com.nuitverrouillee.app.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nuitverrouillee.app.alarm.AlarmEngine
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.ui.MainActivity
import java.time.ZonedDateTime

/**
 * Planification exacte + redondance.
 *
 * - démarrage/fin : setAlarmClock (exact sans permission, y compris sous la politique
 *   ColorOS qui dégrade setExactAndAllowWhileIdle en fenêtre d'1 h) ;
 * - contrôle +3 min après le début pour rattraper un démarrage raté (killer ColorOS) ;
 * - chien de garde : toutes les 15 min pendant le verrou ;
 * - repli automatique sur setAndAllowWhileIdle si setAlarmClock échoue.
 */
object NightScheduler {

    const val ACTION_START = "com.nuitverrouillee.app.action.START"
    const val ACTION_START_CHECK = "com.nuitverrouillee.app.action.START_CHECK"
    const val ACTION_END = "com.nuitverrouillee.app.action.END"
    const val ACTION_WATCHDOG = "com.nuitverrouillee.app.action.WATCHDOG"

    private const val RC_START = 2101
    private const val RC_START_CHECK = 2102
    private const val RC_END = 2103
    private const val RC_WATCHDOG = 2104

    private const val WATCHDOG_INTERVAL_MS = 15 * 60_000L
    private const val START_CHECK_DELAY_MS = 3 * 60_000L

    fun rescheduleAll(context: Context) {
        val ctx = context.applicationContext
        val settings = SettingsStore.get(ctx).current
        if (!settings.enabled) {
            cancelStart(ctx)
            cancelStartCheck(ctx)
            cancelEnd(ctx)
            cancelWatchdog(ctx)
            AlarmEngine.cancel(ctx)
            return
        }

        val session = NightModeController.get(ctx).session.value
        if (session != null) {
            scheduleEnd(ctx, session.endAt)
            scheduleWatchdog(ctx)
            cancelStartCheck(ctx)
        } else {
            cancelEnd(ctx)
            scheduleNextStart(ctx)
            scheduleStartCheck(ctx)
            cancelWatchdog(ctx)
        }
        AlarmEngine.schedule(ctx)
    }

    fun scheduleNextStart(context: Context) {
        val settings = SettingsStore.get(context).current
        val next = TimeWindow.nextStart(
            TimeWindow.now(),
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        ) ?: return
        // ColorOS 17 dégrade setExactAndAllowWhileIdle en fenêtre d'1 h même quand
        // « Alarmes et rappels » est accordé (constaté : window=+1h). setAlarmClock
        // reste exact sans permission : le verrou démarre à l'heure, en Doze compris.
        setAlarmClock(context, RC_START, next.toInstant().toEpochMilli(), ACTION_START)
    }

    fun scheduleStartCheck(context: Context) {
        val settings = SettingsStore.get(context).current
        val next = TimeWindow.nextStart(
            TimeWindow.now(),
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        ) ?: return
        setExact(
            context,
            RC_START_CHECK,
            next.toInstant().toEpochMilli() + START_CHECK_DELAY_MS,
            ACTION_START_CHECK
        )
    }

    fun scheduleEnd(context: Context, atMillis: Long) {
        // Même raison que le démarrage : garantit l'heure de sortie même si le process
        // a été tué et que le watchdog (inexact) tarde.
        setAlarmClock(context, RC_END, atMillis, ACTION_END)
    }

    fun scheduleWatchdog(context: Context) {
        setExact(
            context,
            RC_WATCHDOG,
            System.currentTimeMillis() + WATCHDOG_INTERVAL_MS,
            ACTION_WATCHDOG
        )
    }

    fun cancelStart(context: Context) = cancel(context, RC_START, ACTION_START)
    fun cancelStartCheck(context: Context) = cancel(context, RC_START_CHECK, ACTION_START_CHECK)
    fun cancelEnd(context: Context) = cancel(context, RC_END, ACTION_END)
    fun cancelWatchdog(context: Context) = cancel(context, RC_WATCHDOG, ACTION_WATCHDOG)

    fun setInexact(context: Context, requestCode: Int, atMillis: Long, action: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                atMillis,
                pending(context, requestCode, action)
            )
        } catch (_: Throwable) {
        }
    }

    private fun setExact(
        context: Context,
        requestCode: Int,
        atMillis: Long,
        action: String
    ) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, requestCode, action)
        val trigger = if (atMillis < System.currentTimeMillis()) {
            System.currentTimeMillis() + 1_000L
        } else {
            atMillis
        }
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        } catch (_: SecurityException) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } catch (_: Throwable) {
            }
        } catch (_: Throwable) {
        }
    }

    private fun setAlarmClock(
        context: Context,
        requestCode: Int,
        atMillis: Long,
        action: String
    ) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val trigger = if (atMillis < System.currentTimeMillis()) {
            System.currentTimeMillis() + 1_000L
        } else {
            atMillis
        }
        val showIntent = PendingIntent.getActivity(
            context,
            requestCode + 5_000,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(trigger, showIntent),
                pending(context, requestCode, action)
            )
        } catch (_: Throwable) {
            setInexact(context, requestCode, trigger, action)
        }
    }

    private fun cancel(context: Context, requestCode: Int, action: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            val pi = pending(context, requestCode, action)
            am.cancel(pi)
            pi.cancel()
        } catch (_: Throwable) {
        }
    }

    private fun pending(context: Context, requestCode: Int, action: String): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, NightReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun nextStartLabel(context: Context): String? {
        val settings = SettingsStore.get(context).current
        val next = TimeWindow.nextStart(
            ZonedDateTime.now(),
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        ) ?: return null
        return TimeWindow.formatDateTime(next)
    }
}
