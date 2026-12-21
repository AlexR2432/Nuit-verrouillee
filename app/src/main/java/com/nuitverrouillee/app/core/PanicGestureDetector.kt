package com.nuitverrouillee.app.core

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Geste d'urgence volontairement contraignant :
 * maintenir Volume Bas enfoncé, puis appuyer 5 fois sur Volume Haut en moins de 5 s.
 *
 * Utilisable par l'Activity de verrouillage (dispatchKeyEvent) ET par le service
 * d'accessibilité (filtrage des touches) quand l'écran de verrou n'a pas le focus.
 *
 * Le maintien doit durer au moins [minHoldMs]. Si les 5 appuis arrivent avant la fin
 * du maintien (geste naturel : on appuie vite puis on continue de tenir), le
 * déclenchement est différé jusqu'à l'échéance du maintien. Sans cela, un utilisateur
 * qui relâche aussitôt après le 5e appui ne déclencherait jamais la sortie d'urgence.
 */
class PanicGestureDetector(
    private val requiredPresses: Int = 5,
    private val windowMs: Long = 5_000L,
    private val minHoldMs: Long = 2_000L,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val onProgress: (presses: Int, required: Int) -> Unit = { _, _ -> },
    private val onTriggered: () -> Unit
) {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingTrigger: Runnable? = null
    private var holdingDown = false
    private var holdStartedAt = 0L
    private val pressTimestamps = ArrayDeque<Long>()

    fun onVolumeDown(pressed: Boolean) {
        if (pressed) {
            if (!holdingDown) {
                cancelPending()
                holdingDown = true
                holdStartedAt = clock()
                pressTimestamps.clear()
                onProgress(0, requiredPresses)
            }
        } else {
            cancelPending()
            holdingDown = false
            pressTimestamps.clear()
            onProgress(0, requiredPresses)
        }
    }

    fun onVolumeUpPressed() {
        if (!holdingDown) {
            cancelPending()
            pressTimestamps.clear()
            onProgress(0, requiredPresses)
            return
        }
        val now = clock()
        while (pressTimestamps.isNotEmpty() && now - pressTimestamps.first() > windowMs) {
            pressTimestamps.removeFirst()
        }
        pressTimestamps.addLast(now)
        val heldLongEnough = now - holdStartedAt >= minHoldMs
        if (pressTimestamps.size >= requiredPresses) {
            if (heldLongEnough) {
                trigger()
            } else {
                // 5 appuis atteints mais maintien trop court : on attend l'échéance
                // tout en affichant 5/5, puis on déclenche si le doigt tient toujours.
                cancelPending()
                onProgress(requiredPresses, requiredPresses)
                val runnable = Runnable {
                    pendingTrigger = null
                    if (holdingDown && clock() - holdStartedAt >= minHoldMs) trigger()
                }
                pendingTrigger = runnable
                handler.postDelayed(runnable, (minHoldMs - (now - holdStartedAt)).coerceAtLeast(1L))
            }
        } else {
            onProgress(pressTimestamps.size.coerceAtMost(requiredPresses - 1), requiredPresses)
        }
    }

    fun reset() {
        cancelPending()
        holdingDown = false
        holdStartedAt = 0L
        pressTimestamps.clear()
        onProgress(0, requiredPresses)
    }

    private fun trigger() {
        cancelPending()
        pressTimestamps.clear()
        holdingDown = false
        onTriggered()
    }

    private fun cancelPending() {
        pendingTrigger?.let { handler.removeCallbacks(it) }
        pendingTrigger = null
    }
}
