package com.nuitverrouillee.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.schedule.NightReceiver
import com.nuitverrouillee.app.schedule.NightScheduler
import com.nuitverrouillee.app.service.Notifications
import com.nuitverrouillee.app.ui.MainActivity
import java.time.ZonedDateTime

/**
 * Réveil intégré : indispensable car en mode kiosque les notifications de l'app
 * Horloge système peuvent être masquées. setAlarmClock() reste exact même en Doze
 * et affiche l'icône d'alarme système.
 */
object AlarmEngine {

    const val ACTION_WAKE = "com.nuitverrouillee.app.action.WAKE"
    const val ACTION_ALARM_STOP = "com.nuitverrouillee.app.action.ALARM_STOP"

    private const val RC_WAKE = 2201
    private const val RC_SHOW = 2202
    private const val RC_SNOOZE = 2203

    /** Vrai entre le déclenchement et l'arrêt effectif : la fin du verrou ne doit pas le couper. */
    @Volatile
    private var ringing = false

    fun isRinging(): Boolean = ringing

    fun schedule(context: Context, force: Boolean = false) {
        val ctx = context.applicationContext
        val settings = SettingsStore.get(ctx).current
        if (!settings.wakeAlarmEnabled) {
            cancel(ctx)
            return
        }
        val now = ZonedDateTime.now()
        // Ne jamais écraser une alarme imminente (ou qui vient de sonner) : la fin du
        // verrou tombe souvent à la même minute que le réveil. Sans cette garde, la
        // replanification du lendemain annulerait la sonnerie du jour même.
        if (!force) {
            val safeWake = ((settings.wakeAlarmMinutes % 1440) + 1440) % 1440
            val todayAtWake = now.toLocalDate()
                .atTime(safeWake / 60, safeWake % 60)
                .atZone(now.zone)
            val sinceWake = now.toInstant().toEpochMilli() -
                todayAtWake.toInstant().toEpochMilli()
            if (sinceWake in 0..120_000L) return
        }
        val target = nextOccurrence(now, settings.wakeAlarmMinutes)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val fire = PendingIntent.getBroadcast(
            ctx,
            RC_WAKE,
            Intent(ctx, NightReceiver::class.java).setAction(ACTION_WAKE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val show = PendingIntent.getActivity(
            ctx,
            RC_SHOW,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.toInstant().toEpochMilli(), fire)
            } else {
                am.setAlarmClock(
                    AlarmManager.AlarmClockInfo(target.toInstant().toEpochMilli(), show),
                    fire
                )
            }
        } catch (t: Throwable) {
            NightScheduler.setInexact(ctx, RC_WAKE, target.toInstant().toEpochMilli(), ACTION_WAKE)
            EventLog.get(ctx).append(LogEvent.ALARM_FIRED, "schedule_fallback=${t.javaClass.simpleName}")
        }
    }

    fun scheduleSnooze(context: Context, minutes: Int) {
        val ctx = context.applicationContext
        val at = System.currentTimeMillis() + minutes.coerceIn(1, 30) * 60_000L
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val fire = PendingIntent.getBroadcast(
            ctx,
            RC_SNOOZE,
            Intent(ctx, NightReceiver::class.java).setAction(ACTION_WAKE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
            }
        } catch (_: Throwable) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
            } catch (_: Throwable) {
            }
        }
    }

    fun onFired(context: Context) {
        val ctx = context.applicationContext
        EventLog.get(ctx).append(LogEvent.ALARM_FIRED, "wake")
        ringing = true
        Notifications.postAlarm(ctx)
        Kiosk.launchAlarm(ctx)
        // Reprogrammation du lendemain (forcée : on vient de sonner).
        schedule(ctx, force = true)
    }

    fun stopAlarm(context: Context) {
        val ctx = context.applicationContext
        ringing = false
        Notifications.cancelAlarm(ctx)
        try {
            ctx.sendBroadcast(
                Intent(ACTION_ALARM_STOP).setPackage(ctx.packageName)
            )
        } catch (_: Throwable) {
        }
    }

    fun cancel(context: Context) {
        val ctx = context.applicationContext
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val fire = PendingIntent.getBroadcast(
                ctx,
                RC_WAKE,
                Intent(ctx, NightReceiver::class.java).setAction(ACTION_WAKE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am?.cancel(fire)
            fire.cancel()
            val snooze = PendingIntent.getBroadcast(
                ctx,
                RC_SNOOZE,
                Intent(ctx, NightReceiver::class.java).setAction(ACTION_WAKE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am?.cancel(snooze)
            snooze.cancel()
        } catch (_: Throwable) {
        }
        Notifications.cancelAlarm(ctx)
    }

    private fun nextOccurrence(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val safe = ((minutes % 1440) + 1440) % 1440
        val today = now.toLocalDate().atTime(safe / 60, safe % 60).atZone(now.zone)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }
}
