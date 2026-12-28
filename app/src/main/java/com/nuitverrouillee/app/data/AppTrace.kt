package com.nuitverrouillee.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TraceEntry(
    val timestamp: Long,
    val action: String,
    val ok: Boolean,
    val exception: String
) {
    fun formattedDate(): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRANCE).format(Date(timestamp))
}

/**
 * Trace persistante et légère des opérations de planification et des alertes
 * d'accessibilité. Bornée aux [maxEntries] dernières entrées, sans donnée personnelle.
 */
class TraceFile(
    private val file: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val guard = Any()

    fun record(action: String, ok: Boolean, exception: Throwable? = null) {
        recordDetail(action, ok, exception?.let { formatException(it) } ?: "")
    }

    fun recordDetail(action: String, ok: Boolean, detail: String = "") {
        synchronized(guard) {
            try {
                val safeAction = sanitize(action).ifEmpty { "event" }
                val safeDetail = sanitize(detail)
                val line = "${clock()}|$safeAction|${if (ok) "OK" else "FAIL"}|$safeDetail"
                val lines = readLines().takeLast((maxEntries - 1).coerceAtLeast(0)) + line
                file.parentFile?.mkdirs()
                file.writeText(lines.joinToString("\n", postfix = "\n"))
            } catch (_: Exception) {
                // La trace ne doit jamais faire échouer le verrou.
            }
        }
    }

    fun read(): List<TraceEntry> {
        synchronized(guard) {
            return readLines().mapNotNull { line ->
                val parts = line.split('|', limit = 4)
                if (parts.size < 3) return@mapNotNull null
                TraceEntry(
                    timestamp = parts[0].toLongOrNull() ?: 0L,
                    action = parts[1],
                    ok = parts[2] == "OK",
                    exception = parts.getOrElse(3) { "" }
                )
            }
        }
    }

    fun asText(): String = buildString {
        appendLine("Nuit Verrouillée — trace ($maxEntries dernières entrées)")
        appendLine("Aucune donnée personnelle.")
        appendLine()
        read().forEach { entry ->
            val line = buildString {
                append(entry.formattedDate())
                append("  ")
                append(if (entry.ok) "OK" else "ÉCHEC")
                append("  ")
                append(entry.action)
                if (entry.exception.isNotBlank()) {
                    append("  ")
                    append(entry.exception)
                }
            }
            appendLine(line)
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

    private fun readLines(): List<String> {
        return try {
            if (!file.exists()) emptyList() else file.readLines().filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 50
        private const val MAX_FIELD_LENGTH = 200

        fun sanitize(value: String): String =
            value
                .replace('|', '/')
                .replace('\n', ' ')
                .replace('\r', ' ')
                .trim()
                .take(MAX_FIELD_LENGTH)

        fun formatException(throwable: Throwable): String {
            val name = throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name }
            val message = throwable.message?.let { sanitize(it) }.orEmpty()
            return if (message.isBlank()) name else "$name: $message"
        }
    }
}

/** Accès applicatif à la trace persistante (fichier privé, aucune donnée sensible). */
object AppTrace {
    private const val FILE_NAME = "app_trace.log"

    @Volatile
    private var instance: TraceFile? = null

    fun get(context: Context): TraceFile {
        return instance ?: synchronized(this) {
            instance ?: TraceFile(File(context.applicationContext.filesDir, FILE_NAME)).also {
                instance = it
            }
        }
    }
}
