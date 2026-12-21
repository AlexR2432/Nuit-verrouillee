package com.nuitverrouillee.app.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.nuitverrouillee.app.core.LockAnnounceText
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent

/**
 * Annonce vocale de verrouillage : prononcée au début effectif d'une session (donc calée sur
 * l'heure de début programmée), y compris écran éteint.
 *
 * Un court son de démarrage holographique (inspiré des interfaces science-fiction) précède
 * la phrase, puis une voix de synthèse neuronale française, masculine et posée (inspirée de
 * l'assistant « Jarvis »), pré-générée et embarquée dans `res/raw` : elle fonctionne hors ligne
 * sans dépendre du moteur TTS du téléphone. Elle est diffusée sur le canal `USAGE_ALARM`
 * (audible en Ne pas déranger Priorité pendant le verrou), sans jamais rallumer l'écran.
 * Un `PARTIAL_WAKE_LOCK` borné couvre la courte lecture.
 */
object LockAnnounce {

    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var queue: List<Int> = emptyList()
    private var nextIndex = 0
    private var generation = 0

    @Volatile
    private var active = false

    private val audioAttributes: AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    /** Garde-fou si un lecteur ne rappelle jamais la fin du clip. */
    private const val TIMEOUT_MS = 30_000L

    fun isActive(): Boolean = active

    /**
     * Annonce « Verrouillage du téléphone pendant … » pour [totalMinutes] minutes de verrou.
     * [source] est journalisée (`auto`, `boot`, `preview`…). Une nouvelle annonce remplace
     * celle en cours (`replaced`). Le son de démarrage [LockAnnounceClips.INTRO] précède la
     * suite de clips vocaux ; `clips` dans le journal compte les clips vocaux.
     */
    fun speak(
        context: Context,
        totalMinutes: Int,
        source: String,
        phrase: String = LockAnnounceText.phraseForMinutes(totalMinutes)
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { speak(context, totalMinutes, source, phrase) }
            return
        }
        val ctx = context.applicationContext
        val log = EventLog.get(ctx)
        synchronized(lock) {
            generation++
            val gen = generation
            releaseLocked(log, "replaced", logStop = active)
            active = true
            val minutes = totalMinutes.coerceIn(1, LockAnnounceClips.MAX_MINUTES)
            val voiceClips = LockAnnounceClips.clipsFor(minutes)
            queue = listOf(LockAnnounceClips.INTRO) + voiceClips
            nextIndex = 0
            log.append(
                LogEvent.LOCK_ANNOUNCE,
                "start source=$source minutes=$minutes clips=${voiceClips.size} phrase=\"$phrase\""
            )
            wakeLock = try {
                val pm = ctx.getSystemService(PowerManager::class.java)
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nuit:lock_announce")?.apply {
                    setReferenceCounted(false)
                    acquire(TIMEOUT_MS)
                }
            } catch (_: Throwable) {
                null
            }
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({
                synchronized(lock) {
                    if (gen == generation && active) {
                        log.append(LogEvent.LOCK_ANNOUNCE, "timeout")
                        releaseLocked(log, "timeout", logStop = true)
                    }
                }
            }, TIMEOUT_MS)
            playNextLocked(ctx, gen, log)
        }
    }

    fun stop(context: Context, reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { stop(context, reason) }
            return
        }
        val log = EventLog.get(context.applicationContext)
        synchronized(lock) {
            if (!active && player == null) return
            generation++
            releaseLocked(log, reason, logStop = active)
        }
    }

    private fun playNextLocked(ctx: Context, gen: Int, log: EventLog) {
        if (gen != generation) return
        if (nextIndex >= queue.size) {
            releaseLocked(log, "done", logStop = true)
            return
        }
        val index = nextIndex++
        val resId = queue[index]
        try {
            val mp = MediaPlayer.create(ctx, resId, audioAttributes, 0)
            if (mp == null) {
                log.append(LogEvent.LOCK_ANNOUNCE, "clip_unavailable index=$index")
                playNextLocked(ctx, gen, log)
                return
            }
            player = mp
            mp.setOnCompletionListener {
                synchronized(lock) {
                    if (gen != generation) return@synchronized
                    try {
                        mp.release()
                    } catch (_: Throwable) {
                    }
                    if (player === mp) player = null
                    playNextLocked(ctx, gen, log)
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                log.append(LogEvent.LOCK_ANNOUNCE, "media_error what=$what extra=$extra")
                synchronized(lock) {
                    if (gen == generation) releaseLocked(log, "error", logStop = true)
                }
                true
            }
            mp.start()
        } catch (t: Throwable) {
            log.append(LogEvent.LOCK_ANNOUNCE, "play_error=${t.javaClass.simpleName}")
            releaseLocked(log, "error", logStop = true)
        }
    }

    private fun releaseLocked(log: EventLog, reason: String, logStop: Boolean) {
        val wasActive = active
        handler.removeCallbacksAndMessages(null)
        try {
            player?.stop()
        } catch (_: Throwable) {
        }
        try {
            player?.release()
        } catch (_: Throwable) {
        }
        player = null
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        wakeLock = null
        queue = emptyList()
        nextIndex = 0
        active = false
        if (logStop && wasActive) log.append(LogEvent.LOCK_ANNOUNCE, "stop reason=$reason")
    }
}
