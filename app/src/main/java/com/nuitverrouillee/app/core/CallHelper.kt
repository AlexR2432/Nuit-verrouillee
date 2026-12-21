package com.nuitverrouillee.app.core

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri

/**
 * Aides téléphonie. On n'utilise que des API sans permission supplémentaire :
 * AudioManager.mode est suffisant pour savoir qu'un appel est en cours, et
 * les appels d'urgence (112) sont exemptés de CALL_PHONE par Android.
 */
object CallHelper {

    const val EMERGENCY_NUMBER = "112"

    fun isInCall(context: Context): Boolean {
        return try {
            val am = context.getSystemService(AudioManager::class.java) ?: return false
            am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
        } catch (_: Throwable) {
            false
        }
    }

    fun placeCall(context: Context, number: String): Boolean {
        val digits = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (digits.isBlank()) return false
        val uri = Uri.parse("tel:" + Uri.encode(digits))
        // Autorise brièvement une app externe (composeur) : le temps de l'appel.
        UiGuard.externalCallUntil = System.currentTimeMillis() + 5 * 60_000L
        return try {
            context.startActivity(
                Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Throwable) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
