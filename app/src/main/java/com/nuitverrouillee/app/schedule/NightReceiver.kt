package com.nuitverrouillee.app.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nuitverrouillee.app.alarm.AlarmEngine
import com.nuitverrouillee.app.core.AccessibilityAlert
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent

/**
 * Point d'entrée unique des alarmes et des diffusions système :
 * démarrage/fin de nuit, watchdog, réveil, BOOT_COMPLETED, changement d'heure.
 */
class NightReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action ?: return
        val log = EventLog.get(app)
        val controller = NightModeController.get(app)

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED -> {
                log.append(LogEvent.BOOT, "action=$action")
                if (action == Intent.ACTION_BOOT_COMPLETED ||
                    action == Intent.ACTION_MY_PACKAGE_REPLACED
                ) {
                    AccessibilityAlert.check(app, action.substringAfterLast('.'))
                }
                controller.onSystemEvent()
            }

            NightScheduler.ACTION_START,
            NightScheduler.ACTION_START_CHECK -> {
                if (action == NightScheduler.ACTION_START) {
                    NightScheduler.clearStartAlarmKnowledge(app)
                    AccessibilityAlert.check(app, "START")
                }
                controller.enterMode(NightModeController.SOURCE_AUTO)
            }

            NightScheduler.ACTION_END -> {
                controller.endMode(NightModeController.REASON_SCHEDULED)
            }

            NightScheduler.ACTION_WATCHDOG -> {
                controller.onWatchdog()
            }

            AlarmEngine.ACTION_WAKE -> {
                AlarmEngine.onFired(app)
            }

            AlarmEngine.ACTION_ALARM_STOP -> {
                // Rien à faire ici : AlarmActivity écoute cette diffusion.
            }
        }
    }
}
