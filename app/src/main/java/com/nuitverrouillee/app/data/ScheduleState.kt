package com.nuitverrouillee.app.data

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.core.content.edit

/**
 * État connu de l'alarme START (prochaine activation programmée).
 * Il ne remplace pas AlarmManager : il sert seulement à détecter une absence
 * d'armement lors des points de reprise (ouverture de l'UI notamment).
 */
data class StartAlarmState(
    val triggerAt: Long = 0L,
    val bootCount: Int = -1
) {
    fun isArmed(nowMillis: Long, currentBootCount: Int): Boolean =
        triggerAt > nowMillis && bootCount == currentBootCount
}

object ResumePolicy {
    fun shouldReschedule(enabled: Boolean, startArmedKnown: Boolean): Boolean =
        enabled && !startArmedKnown
}

class ScheduleStateStore private constructor(private val prefs: SharedPreferences) {

    fun startAlarmState(): StartAlarmState = StartAlarmState(
        triggerAt = prefs.getLong(KEY_START_TRIGGER, 0L),
        bootCount = prefs.getInt(KEY_START_BOOT_COUNT, -1)
    )

    fun setStartArmed(triggerAt: Long, bootCount: Int) {
        prefs.edit {
            putLong(KEY_START_TRIGGER, triggerAt)
            putInt(KEY_START_BOOT_COUNT, bootCount)
        }
    }

    fun clearStartArmed() {
        prefs.edit {
            remove(KEY_START_TRIGGER)
            remove(KEY_START_BOOT_COUNT)
        }
    }

    companion object {
        private const val PREFS = "nuit_schedule_state"
        private const val KEY_START_TRIGGER = "start_trigger_at"
        private const val KEY_START_BOOT_COUNT = "start_boot_count"

        @Volatile
        private var instance: ScheduleStateStore? = null

        fun get(context: Context): ScheduleStateStore {
            return instance ?: synchronized(this) {
                instance ?: ScheduleStateStore(
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ).also { instance = it }
            }
        }

        /** Compteur de démarrages système : change à chaque redémarrage (API 24+). */
        fun currentBootCount(context: Context): Int {
            return try {
                Settings.Global.getInt(
                    context.contentResolver,
                    Settings.Global.BOOT_COUNT,
                    -1
                )
            } catch (_: Throwable) {
                -1
            }
        }
    }
}
