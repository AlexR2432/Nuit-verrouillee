package com.nuitverrouillee.app.core

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.alarm.AlarmEngine
import com.nuitverrouillee.app.alarm.LockAnnounce
import com.nuitverrouillee.app.data.AppTrace
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.data.ResumePolicy
import com.nuitverrouillee.app.data.SessionInfo
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.lock.EmergencyCountdownActivity
import com.nuitverrouillee.app.schedule.NightScheduler
import com.nuitverrouillee.app.service.NightGuardService
import com.nuitverrouillee.app.ui.MainActivity
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Orchestrateur unique du mode nuit. Toutes les entrées/sorties passent ici,
 * y compris les chemins de secours (boot, watchdog, expiration, urgence).
 */
class NightModeController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val settingsStore = SettingsStore.get(appContext)
    private val log = EventLog.get(appContext)

    private val _session = MutableStateFlow(settingsStore.session())
    val session: StateFlow<SessionInfo?> = _session.asStateFlow()

    fun onApplicationStart() {
        val info = _session.value
        if (info == null || info.isExpired()) {
            DndController.restoreIfStale(appContext, log)
            if (info != null) {
                endMode(REASON_MAX_DURATION)
                return
            }
            NightScheduler.rescheduleAll(appContext)
            return
        }
        // Session toujours active (process tué puis relancé) : ne jamais restaurer
        // le DND au milieu de la nuit, sinon le téléphone redevient bruyant.
        DndController.enable(appContext, log)
        NightScheduler.rescheduleAll(appContext)
        startGuard()
        Kiosk.launchLock(appContext)
        NightScheduler.scheduleEnd(appContext, info.endAt)
        NightScheduler.scheduleWatchdog(appContext)
    }

    /** Appelé quand l'UI revient au premier plan : rattrape une fenêtre manquée. */
    fun onUiResume() {
        checkDeadline()
        if (_session.value != null) {
            startGuard()
            NightScheduler.rescheduleAll(appContext)
            return
        }
        val settings = settingsStore.current
        val startKnownArmed = NightScheduler.isStartAlarmKnownArmed(appContext)
        if (ResumePolicy.shouldReschedule(settings.enabled, startKnownArmed)) {
            AppTrace.get(appContext).recordDetail("resume_rearm", true, "start_not_armed")
        }
        // Conserver le réarmement systématique existant (autres alarmes, changements hors UI) :
        // le cas « interrupteur actif et START non armée » est ainsi toujours couvert.
        NightScheduler.rescheduleAll(appContext)
        if (!settings.enabled) return
        val now = TimeWindow.now()
        val window = TimeWindow.activeWindow(
            now,
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
        if (window != null && !isSuspendedFor(window)) {
            enterMode(SOURCE_AUTO, now = now)
        }
    }

    fun onSystemEvent() {
        checkDeadline()
        if (_session.value != null) {
            startGuard()
            Kiosk.launchLock(appContext)
            NightScheduler.rescheduleAll(appContext)
            return
        }
        NightScheduler.rescheduleAll(appContext)
        maybeEnterFromWindow(SOURCE_BOOT)
    }

    /**
     * Service d'accessibilité relancé par le système : même chemin de réarmement que
     * [onSystemEvent], sans lancer le verrou ni d'interface.
     */
    fun onAccessibilityConnected() {
        checkDeadline()
        NightScheduler.rescheduleAll(appContext)
    }

    fun onWatchdog() {
        log.append(LogEvent.RECOVERY, "watchdog")
        checkDeadline()
        if (_session.value != null) {
            startGuard()
            Kiosk.launchLock(appContext)
        } else {
            maybeEnterFromWindow(SOURCE_AUTO)
        }
        NightScheduler.rescheduleAll(appContext)
    }

    private fun maybeEnterFromWindow(source: String) {
        val settings = settingsStore.current
        if (!settings.enabled) return
        val now = TimeWindow.now()
        val window = TimeWindow.activeWindow(
            now,
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
        if (window != null && !isSuspendedFor(window)) enterMode(source, now = now)
    }

    /** La suspension ne bloque que la fenêtre nocturne en cours, jamais la suivante. */
    private fun isSuspendedFor(window: TimeWindow.Window?): Boolean =
        TimeWindow.suspensionActive(
            settingsStore.suspensionUntil(),
            System.currentTimeMillis(),
            window
        )

    fun enterMode(
        source: String,
        forcedEndAt: Long? = null,
        now: ZonedDateTime = TimeWindow.now()
    ): SessionInfo? {
        val existing = _session.value
        if (existing != null) {
            startGuard()
            Kiosk.launchLock(appContext)
            return existing
        }

        val settings = settingsStore.current
        if (source != SOURCE_TEST && source != SOURCE_MANUAL && !settings.enabled) return null
        val window = TimeWindow.activeWindow(
            now,
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
        if (source == SOURCE_AUTO) {
            if (window == null) return null
            if (isSuspendedFor(window)) return null
        }
        // Tout démarrage effectif (test, manuel ou planifié) lève une éventuelle suspension :
        // le verrou est toujours réactivable pour la nuit.
        settingsStore.clearSuspension()

        val nowMillis = System.currentTimeMillis()
        val startMillis = window?.start?.toInstant()?.toEpochMilli() ?: nowMillis
        val naturalEnd = forcedEndAt
            ?: window?.end?.toInstant()?.toEpochMilli()
            ?: (startMillis + settings.maxDurationHours * 3_600_000L)
        val endAt = TimeWindow.effectiveEnd(startMillis, naturalEnd, settings.maxDurationHours)

        val tier = Kiosk.detectTier(appContext)
        val info = SessionInfo(
            startedAt = startMillis,
            endAt = endAt,
            tier = tier.name,
            source = source
        )
        settingsStore.saveSession(info)
        _session.value = info
        UiGuard.lockVisible = false
        UiGuard.clearHolo()
        Kiosk.resetPinning()
        log.append(
            LogEvent.MODE_START,
            "source=$source tier=${tier.name} start=$startMillis end=$endAt"
        )
        if (tier != LockTier.REINFORCED) {
            log.append(LogEvent.TIER, "deterrent overlay=${android.provider.Settings.canDrawOverlays(appContext)}")
        }

        DndController.enable(appContext, log)
        NightScheduler.scheduleEnd(appContext, endAt)
        NightScheduler.scheduleWatchdog(appContext)
        startGuard()
        val launched = Kiosk.launchLock(appContext)
        val screenOn = Kiosk.isScreenOn(appContext)
        // Écran déjà éteint (ex. démarrage planifié à 23:00) : ne rien allumer, le
        // verrou sera affiché au rallumage par le receiver ACTION_SCREEN_ON.
        if (!launched && screenOn) log.append(LogEvent.LOCK_TASK, "launch_failed")
        // Annonce vocale + hologramme au verrouillage : prononcés au début effectif de la
        // session, ils suivent donc automatiquement l'heure de début programmée. Le verrou
        // de test reste muet. La durée annoncée est le temps de verrouillage restant (fin
        // réelle - maintenant), plafonnée comme la session (durée maximale).
        if (LockAnnouncePolicy.shouldAnnounce(settings, source == SOURCE_TEST)) {
            val durationMs = (endAt - maxOf(startMillis, nowMillis)).coerceAtLeast(60_000L)
            val minutes = LockAnnounceText.minutesFor(durationMs)
            LockAnnounce.speak(
                appContext,
                minutes,
                source = source,
                phrase = LockAnnounceText.phraseForMinutes(minutes)
            )
            // Hologramme : uniquement si l'écran est déjà allumé et que l'écran de verrouillage
            // vient d'être lancé (sinon aucune lumière n'est produite, seule la voix est dite).
            val screenVisible = screenOn && launched
            if (LockHoloPolicy.shouldShow(settings, source == SOURCE_TEST, screenVisible)) {
                UiGuard.requestHolo(minutes, source)
            } else {
                log.append(
                    LogEvent.LOCK_HOLO,
                    "skip reason=${if (!screenOn) "screen_off" else "lock_deferred"}"
                )
            }
        }
        return info
    }

    fun testLock(minutes: Int = 2) {
        enterMode(SOURCE_TEST, forcedEndAt = System.currentTimeMillis() + minutes * 60_000L)
    }

    fun endMode(reason: String, emergency: Boolean = false) {
        val info = _session.value
        val wasActive = info != null
        settingsStore.saveSession(null)
        _session.value = null
        UiGuard.lockVisible = false
        UiGuard.emergencyVisible = false
        UiGuard.externalCallUntil = 0L
        UiGuard.clearHolo()
        Kiosk.resetPinning()

        DndController.restore(appContext, log)
        NightScheduler.cancelEnd(appContext)
        NightScheduler.cancelWatchdog(appContext)
        NotificationsGuardStop.safeStop(appContext)
        LockAnnounce.stop(appContext, "session_end")
        // Une alarme déjà en train de sonner n'est pas coupée par la fin du verrou :
        // elle doit être arrêtée explicitement (ou par une sortie d'urgence).
        if (emergency || !AlarmEngine.isRinging()) {
            AlarmEngine.stopAlarm(appContext)
        }

        appContext.sendBroadcast(
            Intent(ACTION_SESSION_ENDED).setPackage(appContext.packageName)
        )

        val type = when {
            reason == REASON_MAX_DURATION -> LogEvent.MODE_END_MAX_DURATION
            emergency -> LogEvent.EMERGENCY_EXIT
            else -> LogEvent.MODE_END
        }
        // Après une sortie d'urgence ou le plafond, on ne relance pas automatiquement une
        // session pendant la fenêtre en cours ; hors fenêtre, aucune suspension n'est posée
        // (la nuit suivante reste planifiée) et l'utilisateur peut toujours réactiver à la main.
        if (emergency || reason == REASON_MAX_DURATION) {
            val until = suspensionEnd()
            if (until != null) {
                settingsStore.saveSuspension(until)
            } else {
                settingsStore.clearSuspension()
            }
        }
        log.append(type, "reason=$reason active=$wasActive end=${info?.endAt ?: 0L}")
        NightScheduler.rescheduleAll(appContext)

        if (emergency) {
            try {
                appContext.startActivity(
                    Intent(appContext, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            } catch (_: Throwable) {
            }
        }
    }

    fun checkDeadline(now: Long = System.currentTimeMillis()) {
        val info = _session.value ?: return
        if (now < info.endAt) return
        val cap = info.startedAt + settingsStore.current.maxDurationHours * 3_600_000L
        val reason = if (info.endAt >= cap - 2_000L) REASON_MAX_DURATION else REASON_SCHEDULED
        endMode(reason)
    }

    fun beginEmergency(method: String) {
        if (_session.value == null) return
        log.append(LogEvent.EMERGENCY_REQUEST, "method=$method")
        UiGuard.emergencyVisible = true
        val intent = Intent(appContext, EmergencyCountdownActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EmergencyCountdownActivity.EXTRA_METHOD, method)
        try {
            appContext.startActivity(intent)
        } catch (t: Throwable) {
            UiGuard.emergencyVisible = false
            log.append(LogEvent.EMERGENCY_REQUEST, "launch_failed=${t.javaClass.simpleName}")
        }
    }

    fun cancelEmergency(method: String) {
        UiGuard.emergencyVisible = false
        log.append(LogEvent.EMERGENCY_CANCELLED, "method=$method")
    }

    fun emergencyCountdownSeconds(): Int = settingsStore.current.countdownSeconds

    private fun suspensionEnd(now: ZonedDateTime = TimeWindow.now()): Long? {
        val s = settingsStore.current
        return TimeWindow.suspensionEnd(now, s.startMinutes, s.endMinutes, s.activeDays)
    }

    private fun startGuard() {
        try {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, NightGuardService::class.java)
                    .setAction(NightGuardService.ACTION_START)
            )
        } catch (t: Throwable) {
            log.append(LogEvent.RECOVERY, "fgs_start_failed=${t.javaClass.simpleName}")
            NotificationsBridge.postInvitation(appContext)
        }
    }

    /** Évite une dépendance directe Controller -> Notifications (déjà utilisée par le service). */
    private object NotificationsGuardStop {
        fun safeStop(context: Context) {
            try {
                context.stopService(Intent(context, NightGuardService::class.java))
            } catch (_: Throwable) {
            }
            com.nuitverrouillee.app.service.Notifications.cancelGuard(context)
            com.nuitverrouillee.app.service.Notifications.cancelInvitation(context)
        }
    }

    private object NotificationsBridge {
        fun postInvitation(context: Context) {
            com.nuitverrouillee.app.service.Notifications.postLockInvitation(context)
        }
    }

    companion object {
        const val SOURCE_AUTO = "auto"
        const val SOURCE_BOOT = "boot"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_TEST = "test"

        const val REASON_SCHEDULED = "scheduled_end"
        const val REASON_MAX_DURATION = "max_duration"
        const val REASON_EMERGENCY = "emergency"
        const val REASON_USER = "user_disabled"

        const val ACTION_SESSION_ENDED = "com.nuitverrouillee.app.SESSION_ENDED"

        @Volatile
        private var instance: NightModeController? = null

        fun get(context: Context): NightModeController {
            return instance ?: synchronized(this) {
                instance ?: NightModeController(context).also { instance = it }
            }
        }
    }
}
