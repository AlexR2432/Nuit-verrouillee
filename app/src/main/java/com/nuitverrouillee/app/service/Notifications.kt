package com.nuitverrouillee.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.R
import com.nuitverrouillee.app.alarm.AlarmActivity
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.lock.EmergencyCountdownActivity
import com.nuitverrouillee.app.lock.LockActivity
import com.nuitverrouillee.app.ui.MainActivity

object Notifications {

    const val CHANNEL_GUARD = "guard"
    const val CHANNEL_ALARM = "alarm"
    const val CHANNEL_INVITE = "invite"
    const val CHANNEL_ACCESSIBILITY = "accessibility"

    const val ID_GUARD = 1001
    const val ID_ALARM = 1002
    const val ID_INVITE = 1003
    const val ID_ACCESSIBILITY = 1004

    private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    @Volatile
    private var lastInvitationAt = 0L

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val guard = NotificationChannel(
            CHANNEL_GUARD,
            context.getString(R.string.channel_guard_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_guard_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            context.getString(R.string.channel_alarm_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alarm_desc)
            setShowBadge(false)
            // Le son est joué par AlarmActivity (USAGE_ALARM, en boucle) : pas de doublon.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            try {
                setBypassDnd(true)
            } catch (_: Throwable) {
            }
        }
        val invite = NotificationChannel(
            CHANNEL_INVITE,
            "Verrouillage",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val accessibility = NotificationChannel(
            CHANNEL_ACCESSIBILITY,
            "Alerte accessibilité",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerte quand le service d'accessibilité est coupé."
            setShowBadge(true)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannels(listOf(guard, alarm, invite, accessibility))
    }

    fun buildGuard(context: Context, endAt: Long, degraded: Boolean = false): Notification {
        val endMinutes = TimeWindow.toZoned(endAt).let { it.hour * 60 + it.minute }
        val until = TimeWindow.formatTime(endMinutes)
        val text = if (degraded) {
            "Verrouillé jusqu'à $until — mode dégradé"
        } else {
            "Verrouillé jusqu'à $until"
        }
        return NotificationCompat.Builder(context, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nuit verrouillée")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(mainIntent(context))
            .addAction(
                R.drawable.ic_notification,
                "Sortie d'urgence",
                countdownIntent(context)
            )
            .build()
    }

    fun updateGuard(context: Context, endAt: Long, degraded: Boolean = false) {
        notify(context, ID_GUARD, buildGuard(context, endAt, degraded))
    }

    /**
     * Secours quand le lancement direct de l'écran de verrou est bloqué (arrière-plan,
     * après un redémarrage, ou SYSTEM_ALERT_WINDOW non accordée). À intention plein
     * écran : le système affiche le verrou dès que l'écran s'allume.
     */
    fun postLockInvitation(context: Context) {
        if (!canNotify(context)) return
        // Le service réessaie toutes les 30 s : on évite de reposter une alerte plein écran
        // en boucle quand l'Activity ne peut pas être lancée.
        val now = System.currentTimeMillis()
        if (now - lastInvitationAt < 60_000L) return
        lastInvitationAt = now
        val fullScreen = PendingIntent.getActivity(
            context,
            4201,
            Intent(context, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PI_FLAGS
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_INVITE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mode Nuit Verrouillée")
            .setContentText("Touchez pour afficher l'écran de verrouillage")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setAutoCancel(false)
            .setOngoing(false)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .build()
        notify(context, ID_INVITE, notification)
    }

    fun postAlarm(context: Context) {
        val fullScreen = PendingIntent.getActivity(
            context,
            4202,
            Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PI_FLAGS
        )
        val description = runCatching {
            val s = SettingsStore.get(context).current
            "Réveil de ${TimeWindow.formatTime(s.wakeAlarmMinutes)}"
        }.getOrDefault("Il est l'heure de se réveiller")
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Réveil")
            .setContentText(description)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .build()
        notify(context, ID_ALARM, notification)
    }

    fun cancelAlarm(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_ALARM)
        } catch (_: Throwable) {
        }
    }

    fun cancelInvitation(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_INVITE)
        } catch (_: Throwable) {
        }
    }

    /**
     * Alerte quand le service d'accessibilité est coupé (redémarrage, mise à jour, START).
     * Retourne false sans erreur si POST_NOTIFICATIONS manque (Android 13+) ou si les
     * notifications sont désactivées.
     */
    fun postAccessibilityDisabled(context: Context): Boolean {
        val openSettings = PendingIntent.getActivity(
            context,
            4205,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PI_FLAGS
        )
        val text = "Accessibilité désactivée : le verrou ne pourra pas fonctionner. " +
            "Touchez pour la réactiver"
        val notification = NotificationCompat.Builder(context, CHANNEL_ACCESSIBILITY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nuit Verrouillée")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openSettings)
            .build()
        return notify(context, ID_ACCESSIBILITY, notification)
    }

    fun cancelAccessibilityAlert(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_ACCESSIBILITY)
        } catch (_: Throwable) {
        }
    }

    fun cancelGuard(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_GUARD)
        } catch (_: Throwable) {
        }
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Lint ne sait pas suivre [canNotify] : la permission POST_NOTIFICATIONS est
     * vérifiée juste au-dessus et l'appel est de toute façon protégé par un try/catch.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, notification: Notification): Boolean {
        if (!canNotify(context)) return false
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun mainIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            4203,
            Intent(context, MainActivity::class.java),
            PI_FLAGS
        )

    private fun countdownIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            4204,
            Intent(context, EmergencyCountdownActivity::class.java)
                .putExtra(EmergencyCountdownActivity.EXTRA_METHOD, "notification")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PI_FLAGS
        )
}
