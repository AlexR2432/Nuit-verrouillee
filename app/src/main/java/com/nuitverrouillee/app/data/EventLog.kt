package com.nuitverrouillee.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Types d'événements journalisés (aucune donnée sensible, aucun réseau). */
object LogEvent {
    const val MODE_START = "MODE_START"
    const val MODE_END = "MODE_END"
    const val MODE_END_MAX_DURATION = "MODE_END_MAX_DURATION"
    const val EMERGENCY_REQUEST = "EMERGENCY_REQUEST"
    const val EMERGENCY_CANCELLED = "EMERGENCY_CANCELLED"
    const val EMERGENCY_EXIT = "EMERGENCY_EXIT"
    const val EMERGENCY_BAD_CODE = "EMERGENCY_BAD_CODE"
    const val RECOVERY = "RECOVERY"
    const val SERVICE_KILLED = "SERVICE_KILLED"
    const val BOOT = "BOOT"
    const val DND = "DND"
    const val ALARM_FIRED = "ALARM_FIRED"
    const val ALARM_STOPPED = "ALARM_STOPPED"
    const val ALARM_SNOOZED = "ALARM_SNOOZED"
    const val LOCK_ANNOUNCE = "LOCK_ANNOUNCE"
    const val LOCK_HOLO = "LOCK_HOLO"
    const val LOCK_TASK = "LOCK_TASK"
    const val SCREEN = "SCREEN"
    const val TIER = "TIER"
    const val ACCESSIBILITY = "ACCESSIBILITY"
    const val EXPORT = "EXPORT"
}

data class LogEntry(
    val timestamp: Long,
    val type: String,
    val detail: String
) {
    fun formattedDate(): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRANCE).format(Date(timestamp))
}

/**
 * Journal local append-only. Rotation simple pour borner la taille.
 * Aucune permission réseau n'est déclarée dans le manifeste.
 */
class EventLog private constructor(root: File) {

    private val file = File(root, "journal.log")
    private val guard = Any()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE)

    fun append(type: String, detail: String = "") {
        synchronized(guard) {
            try {
                if (file.exists() && file.length() > MAX_BYTES) {
                    val backup = File(file.parentFile, "journal.old.log")
                    if (backup.exists()) backup.delete()
                    file.renameTo(backup)
                }
                val safeDetail = detail.replace('|', '/').replace('\n', ' ').take(400)
                file.appendText("${System.currentTimeMillis()}|$type|$safeDetail\n")
            } catch (_: Exception) {
                // Le journal ne doit jamais faire échouer le verrou.
            }
        }
    }

    fun append(type: String, detail: String, timestamp: Long) {
        synchronized(guard) {
            try {
                if (file.exists() && file.length() > MAX_BYTES) {
                    val backup = File(file.parentFile, "journal.old.log")
                    if (backup.exists()) backup.delete()
                    file.renameTo(backup)
                }
                val safeDetail = detail.replace('|', '/').replace('\n', ' ').take(400)
                file.appendText("$timestamp|$type|$safeDetail\n")
            } catch (_: Exception) {
            }
        }
    }

    fun read(limit: Int = 300): List<LogEntry> {
        synchronized(guard) {
            if (!file.exists()) return emptyList()
            return try {
                file.readLines()
                    .asSequence()
                    .mapNotNull { line ->
                        val parts = line.split('|', limit = 3)
                        if (parts.size < 2) return@mapNotNull null
                        LogEntry(
                            timestamp = parts[0].toLongOrNull() ?: 0L,
                            type = parts[1],
                            detail = parts.getOrElse(2) { "" }
                        )
                    }
                    .toList()
                    .takeLast(limit)
                    .reversed()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun asText(limit: Int = 500): String = buildString {
        appendLine("Nuit Verrouillée — journal local")
        appendLine("Aucune donnée n'a quitté l'appareil.")
        appendLine()
        read(limit).forEach {
            appendLine("${dateFormat.format(Date(it.timestamp))}  ${it.type}  ${it.detail}")
        }
    }

    fun clear() {
        synchronized(guard) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val MAX_BYTES = 256_000L

        @Volatile
        private var instance: EventLog? = null

        fun get(context: Context): EventLog {
            return instance ?: synchronized(this) {
                instance ?: EventLog(context.applicationContext.filesDir).also { instance = it }
            }
        }
    }
}
