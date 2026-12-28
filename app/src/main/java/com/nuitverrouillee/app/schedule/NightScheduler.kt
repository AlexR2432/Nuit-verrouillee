package com.nuitverrouillee.app.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nuitverrouillee.app.alarm.AlarmEngine
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.data.AppTrace
import com.nuitverrouillee.app.data.ScheduleStateStore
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
 * - repli automatique sur setAndAllowWhileIdle si setAlarmClock échoue ;
 * - chaque opération (succès ou échec) est consignée dans une trace locale bornée.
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
        val ctx = context.applicationContext
        val settings = SettingsStore.get(ctx).current
        val next = TimeWindow.nextStart(
            TimeWindow.now(),
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
        if (next == null) {
            ScheduleStateStore.get(ctx).clearStartArmed()
            record(ctx, "scheduleNextStart", false, "no_next_occurrence")
            return
        }
        val triggerAt = next.toInstant().toEpochMilli()
        // ColorOS 17 dégrade setExactAndAllowWhileIdle en fenêtre d'1 h même quand
        // « Alarmes et rappels » est accordé (constaté : window=+1h). setAlarmClock
        // reste exact sans permission : le verrou démarre à l'heure, en Doze compris.
        val ok = setAlarmClock(ctx, RC_START, triggerAt, ACTION_START)
        val stateStore = ScheduleStateStore.get(ctx)
        if (ok) {
            stateStore.setStartArmed(triggerAt, ScheduleStateStore.currentBootCount(ctx))
        } else {
            stateStore.clearStartArmed()
        }
    }

    fun scheduleStartCheck(context: Context) {
        val ctx = context.applicationContext
        val settings = SettingsStore.get(ctx).current
        val next = TimeWindow.nextStart(
            TimeWindow.now(),
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        ) ?: return
        setExact(
            ctx,
            RC_START_CHECK,
            next.toInstant().toEpochMilli() + START_CHECK_DELAY_MS,
            ACTION_START_CHECK
        )
    }

    fun scheduleEnd(context: Context, atMillis: Long) {
        // Même raison que le démarrage : garantit l'heure de sortie même si le process
        // a été tué et que le watchdog (inexact) tarde.
        setAlarmClock(context.applicationContext, RC_END, atMillis, ACTION_END)
    }

    fun scheduleWatchdog(context: Context) {
        setExact(
            context.applicationContext,
            RC_WATCHDOG,
            System.currentTimeMillis() + WATCHDOG_INTERVAL_MS,
            ACTION_WATCHDOG
        )
    }

    fun cancelStart(context: Context) {
        val ctx = context.applicationContext
        cancel(ctx, RC_START, ACTION_START)
        ScheduleStateStore.get(ctx).clearStartArmed()
    }

    fun cancelStartCheck(context: Context) = cancel(context, RC_START_CHECK, ACTION_START_CHECK)
    fun cancelEnd(context: Context) = cancel(context, RC_END, ACTION_END)
    fun cancelWatchdog(context: Context) = cancel(context, RC_WATCHDOG, ACTION_WATCHDOG)

    /** État connu de l'alarme START pour ce démarrage système. */
    fun isStartAlarmKnownArmed(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val ctx = context.applicationContext
        return ScheduleStateStore.get(ctx).startAlarmState()
            .isArmed(nowMillis, ScheduleStateStore.currentBootCount(ctx))
    }

    /** L'alarme START vient d'être consommée (ou n'est plus armée). */
    fun clearStartAlarmKnowledge(context: Context) {
        ScheduleStateStore.get(context.applicationContext).clearStartArmed()
    }

    fun setInexact(context: Context, requestCode: Int, atMillis: Long, action: String): Boolean {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am == null) {
            record(ctx, "setAndAllowWhileIdle:${actionLabel(action)}", false, "AlarmManager absent")
            return false
        }
        return try {
            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                atMillis,
                pending(ctx, requestCode, action)
            )
            record(ctx, "setAndAllowWhileIdle:${actionLabel(action)}", true)
            true
        } catch (t: Throwable) {
            record(ctx, "setAndAllowWhileIdle:${actionLabel(action)}", false, t)
            false
        }
    }

    private fun setExact(
        context: Context,
        requestCode: Int,
        atMillis: Long,
        action: String
    ): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        val label = "setExact:${actionLabel(action)}"
        if (am == null) {
            record(context, label, false, "AlarmManager absent")
            return false
        }
        val pi = try {
            pending(context, requestCode, action)
        } catch (t: Throwable) {
            record(context, label, false, t)
            return false
        }
        val trigger = if (atMillis < System.currentTimeMillis()) {
            System.currentTimeMillis() + 1_000L
        } else {
            atMillis
        }
        return try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
            record(context, label, true)
            true
        } catch (e: SecurityException) {
            record(context, label, false, e)
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                record(context, "setAndAllowWhileIdle:${actionLabel(action)}", true)
                true
            } catch (t: Throwable) {
                record(context, "setAndAllowWhileIdle:${actionLabel(action)}", false, t)
                false
            }
        } catch (t: Throwable) {
            record(context, label, false, t)
            false
        }
    }

    private fun setAlarmClock(
        context: Context,
        requestCode: Int,
        atMillis: Long,
        action: String
    ): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        val label = "setAlarmClock:${actionLabel(action)}"
        if (am == null) {
            record(context, label, false, "AlarmManager absent")
            return false
        }
        val trigger = if (atMillis < System.currentTimeMillis()) {
            System.currentTimeMillis() + 1_000L
        } else {
            atMillis
        }
        return try {
            val showIntent = PendingIntent.getActivity(
                context,
                requestCode + 5_000,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(trigger, showIntent),
                pending(context, requestCode, action)
            )
            record(context, label, true)
            true
        } catch (t: Throwable) {
            record(context, label, false, t)
            setInexact(context, requestCode, trigger, action)
        }
    }

    private fun cancel(context: Context, requestCode: Int, action: String): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        val label = "cancel:${actionLabel(action)}"
        if (am == null) {
            record(context, label, false, "AlarmManager absent")
            return false
        }
        return try {
            val pi = pending(context, requestCode, action)
            am.cancel(pi)
            pi.cancel()
            record(context, label, true)
            true
        } catch (t: Throwable) {
            record(context, label, false, t)
            false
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

    private fun record(
        context: Context,
        action: String,
        ok: Boolean,
        exception: Throwable? = null
    ) {
        AppTrace.get(context).record(action, ok, exception)
    }

    private fun record(context: Context, action: String, ok: Boolean, detail: String) {
        AppTrace.get(context).recordDetail(action, ok, detail)
    }

    private fun actionLabel(action: String): String =
        action.substringAfterLast('.').ifBlank { action }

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
