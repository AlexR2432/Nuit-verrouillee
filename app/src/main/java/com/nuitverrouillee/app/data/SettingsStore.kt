package com.nuitverrouillee.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stockage unique des réglages et de la session. Volontairement basé sur
 * SharedPreferences : aucune dépendance, aucune donnée ne quitte l'appareil.
 */
class SettingsStore private constructor(private val prefs: SharedPreferences) {

    private val guard = Any()
    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<NightSettings> = _settings.asStateFlow()

    val current: NightSettings
        get() = _settings.value

    fun update(transform: (NightSettings) -> NightSettings) {
        synchronized(guard) {
            val current = _settings.value
            val next = transform(current).normalized()
            if (next == current) return
            prefs.edit().putString(KEY_SETTINGS, settingsToJson(next).toString()).apply()
            _settings.value = next
        }
    }

    fun saveSession(session: SessionInfo?) {
        synchronized(guard) {
            val editor = prefs.edit()
            if (session == null) {
                editor.remove(KEY_SESSION)
            } else {
                val json = JSONObject()
                    .put("startedAt", session.startedAt)
                    .put("endAt", session.endAt)
                    .put("tier", session.tier)
                    .put("source", session.source)
                editor.putString(KEY_SESSION, json.toString())
            }
            // commit() : l'état de session doit être écrit avant un éventuel kill du process.
            editor.commit()
        }
    }

    /**
     * Après une sortie d'urgence ou une coupure de durée maximale pendant une fenêtre active,
     * le mode ne se réarme pas tout seul avant la fin de cette fenêtre : on mémorise une fin
     * de suspension. Elle est ignorée hors fenêtre et toujours levable manuellement.
     */
    fun saveSuspension(untilMillis: Long) {
        prefs.edit().putLong(KEY_SUSPENDED_UNTIL, untilMillis).commit()
    }

    fun suspensionUntil(): Long = prefs.getLong(KEY_SUSPENDED_UNTIL, 0L)

    fun clearSuspension() {
        prefs.edit().remove(KEY_SUSPENDED_UNTIL).commit()
    }

    fun session(): SessionInfo? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            val json = JSONObject(raw)
            SessionInfo(
                startedAt = json.optLong("startedAt", 0L),
                endAt = json.optLong("endAt", 0L),
                tier = json.optString("tier", "DETERRENT"),
                source = json.optString("source", "unknown")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readSettings(): NightSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return NightSettings()
        return try {
            settingsFromJson(JSONObject(raw)).normalized()
        } catch (_: Exception) {
            NightSettings()
        }
    }

    companion object {
        private const val PREFS = "nuit_verrouillee"
        private const val KEY_SETTINGS = "settings_v1"
        private const val KEY_SESSION = "session_v1"
        private const val KEY_SUSPENDED_UNTIL = "suspended_until"

        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore {
            return instance ?: synchronized(this) {
                instance ?: SettingsStore(
                    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                ).also { instance = it }
            }
        }

        internal fun settingsToJson(s: NightSettings): JSONObject {
            val vip = JSONArray()
            s.vipContacts.forEach {
                vip.put(JSONObject().put("name", it.name).put("number", it.number))
            }
            return JSONObject()
                .put("enabled", s.enabled)
                .put("startMinutes", s.startMinutes)
                .put("endMinutes", s.endMinutes)
                .put("activeDays", JSONArray(s.activeDays.sorted()))
                .put("countdownSeconds", s.countdownSeconds)
                .put("maxDurationHours", s.maxDurationHours)
                .put("emergencyMethod", s.emergencyMethod.name)
                .put("codeSalt", s.codeSalt)
                .put("codeHash", s.codeHash)
                .put("vipContacts", vip)
                .put("wakeAlarmEnabled", s.wakeAlarmEnabled)
                .put("wakeAlarmMinutes", s.wakeAlarmMinutes)
                .put("alarmSoundUri", s.alarmSoundUri)
                .put("snoozeMinutes", s.snoozeMinutes)
                .put("lockAnnounceEnabled", s.lockAnnounceEnabled)
                .put("screenOffEnabled", s.screenOffEnabled)
                .put("screenOffDelaySeconds", s.screenOffDelaySeconds)
                .put("themeHue", s.themeHue)
                .put("confirmedAutostart", s.confirmedAutostart)
                .put("confirmedBackgroundActivity", s.confirmedBackgroundActivity)
                .put("confirmedRecentsLock", s.confirmedRecentsLock)
                .put("onboardingDone", s.onboardingDone)
        }

        internal fun settingsFromJson(json: JSONObject): NightSettings {
            val days = mutableSetOf<Int>()
            json.optJSONArray("activeDays")?.let { arr ->
                for (i in 0 until arr.length()) days.add(arr.optInt(i))
            }
            val vips = mutableListOf<VipContact>()
            json.optJSONArray("vipContacts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    vips.add(
                        VipContact(
                            name = o.optString("name", "Contact"),
                            number = o.optString("number", "")
                        )
                    )
                }
            }
            return NightSettings(
                enabled = json.optBoolean("enabled", false),
                startMinutes = json.optInt("startMinutes", 23 * 60),
                endMinutes = json.optInt("endMinutes", 6 * 60 + 30),
                activeDays = if (days.isEmpty()) setOf(1, 2, 3, 4, 5, 6, 7) else days,
                countdownSeconds = json.optInt("countdownSeconds", 60),
                maxDurationHours = json.optInt("maxDurationHours", 12),
                emergencyMethod = runCatching {
                    EmergencyMethod.valueOf(json.optString("emergencyMethod", "GESTURE"))
                }.getOrDefault(EmergencyMethod.GESTURE),
                codeSalt = json.optString("codeSalt", "").ifBlank { null },
                codeHash = json.optString("codeHash", "").ifBlank { null },
                vipContacts = vips,
                wakeAlarmEnabled = json.optBoolean("wakeAlarmEnabled", true),
                wakeAlarmMinutes = json.optInt("wakeAlarmMinutes", 6 * 60 + 30),
                alarmSoundUri = json.optString("alarmSoundUri", "").ifBlank { null },
                snoozeMinutes = json.optInt("snoozeMinutes", 5),
                // Reprend au besoin l'ancienne clé de la sonnerie de verrouillage (3e série).
                lockAnnounceEnabled = json.optBoolean(
                    "lockAnnounceEnabled",
                    json.optBoolean("lockAlarmEnabled", true)
                ),
                screenOffEnabled = json.optBoolean("screenOffEnabled", true),
                screenOffDelaySeconds = json.optInt(
                    "screenOffDelaySeconds",
                    NightSettings.DEFAULT_SCREEN_OFF_DELAY_SECONDS
                ),
                // Les anciennes préférences stockaient un nom de thème (`theme`) : on le
                // convertit en teinte ; `themeHue` est désormais la source de vérité.
                themeHue = if (json.has("themeHue")) {
                    json.optInt("themeHue", AppTheme.DEFAULT_HUE)
                } else {
                    AppTheme.fromName(json.optString("theme", AppTheme.BLUE.name)).hue
                },
                confirmedAutostart = json.optBoolean("confirmedAutostart", false),
                confirmedBackgroundActivity = json.optBoolean("confirmedBackgroundActivity", false),
                confirmedRecentsLock = json.optBoolean("confirmedRecentsLock", false),
                onboardingDone = json.optBoolean("onboardingDone", false)
            )
        }
    }
}
