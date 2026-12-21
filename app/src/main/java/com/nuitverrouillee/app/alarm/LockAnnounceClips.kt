package com.nuitverrouillee.app.alarm

import com.nuitverrouillee.app.R
import com.nuitverrouillee.app.core.LockAnnounceText

/**
 * Choix des clips audio pré-générés pour annoncer une durée de verrou.
 * Pur (aucun accès Android), donc testable.
 */
object LockAnnounceClips {

    const val MAX_MINUTES = LockAnnounceText.MAX_MINUTES

    /**
     * Son de démarrage holographique (synthèse procédurale inspirée des interfaces
     * science-fiction), joué une fois avant la phrase, à chaque annonce.
     */
    val INTRO: Int = R.raw.lock_holo_boot

    fun clipsFor(totalMinutes: Int): List<Int> {
        val minutes = totalMinutes.coerceIn(1, MAX_MINUTES)
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> listOf(minuteOnly[m])
            m == 0 -> listOf(hourFull[h])
            else -> listOf(hourAnd[h], minuteClips[m])
        }
    }

    private val hourFull = intArrayOf(
        0,
        R.raw.lock_announce_h_1, R.raw.lock_announce_h_2, R.raw.lock_announce_h_3,
        R.raw.lock_announce_h_4, R.raw.lock_announce_h_5, R.raw.lock_announce_h_6,
        R.raw.lock_announce_h_7, R.raw.lock_announce_h_8, R.raw.lock_announce_h_9,
        R.raw.lock_announce_h_10, R.raw.lock_announce_h_11, R.raw.lock_announce_h_12
    )

    private val hourAnd = intArrayOf(
        0,
        R.raw.lock_announce_he_1, R.raw.lock_announce_he_2, R.raw.lock_announce_he_3,
        R.raw.lock_announce_he_4, R.raw.lock_announce_he_5, R.raw.lock_announce_he_6,
        R.raw.lock_announce_he_7, R.raw.lock_announce_he_8, R.raw.lock_announce_he_9,
        R.raw.lock_announce_he_10, R.raw.lock_announce_he_11
    )

    private val minuteOnly = intArrayOf(
        0,
        R.raw.lock_announce_only_1, R.raw.lock_announce_only_2, R.raw.lock_announce_only_3,
        R.raw.lock_announce_only_4, R.raw.lock_announce_only_5, R.raw.lock_announce_only_6,
        R.raw.lock_announce_only_7, R.raw.lock_announce_only_8, R.raw.lock_announce_only_9,
        R.raw.lock_announce_only_10, R.raw.lock_announce_only_11, R.raw.lock_announce_only_12,
        R.raw.lock_announce_only_13, R.raw.lock_announce_only_14, R.raw.lock_announce_only_15,
        R.raw.lock_announce_only_16, R.raw.lock_announce_only_17, R.raw.lock_announce_only_18,
        R.raw.lock_announce_only_19, R.raw.lock_announce_only_20, R.raw.lock_announce_only_21,
        R.raw.lock_announce_only_22, R.raw.lock_announce_only_23, R.raw.lock_announce_only_24,
        R.raw.lock_announce_only_25, R.raw.lock_announce_only_26, R.raw.lock_announce_only_27,
        R.raw.lock_announce_only_28, R.raw.lock_announce_only_29, R.raw.lock_announce_only_30,
        R.raw.lock_announce_only_31, R.raw.lock_announce_only_32, R.raw.lock_announce_only_33,
        R.raw.lock_announce_only_34, R.raw.lock_announce_only_35, R.raw.lock_announce_only_36,
        R.raw.lock_announce_only_37, R.raw.lock_announce_only_38, R.raw.lock_announce_only_39,
        R.raw.lock_announce_only_40, R.raw.lock_announce_only_41, R.raw.lock_announce_only_42,
        R.raw.lock_announce_only_43, R.raw.lock_announce_only_44, R.raw.lock_announce_only_45,
        R.raw.lock_announce_only_46, R.raw.lock_announce_only_47, R.raw.lock_announce_only_48,
        R.raw.lock_announce_only_49, R.raw.lock_announce_only_50, R.raw.lock_announce_only_51,
        R.raw.lock_announce_only_52, R.raw.lock_announce_only_53, R.raw.lock_announce_only_54,
        R.raw.lock_announce_only_55, R.raw.lock_announce_only_56, R.raw.lock_announce_only_57,
        R.raw.lock_announce_only_58, R.raw.lock_announce_only_59
    )

    private val minuteClips = intArrayOf(
        0,
        R.raw.lock_announce_m_1, R.raw.lock_announce_m_2, R.raw.lock_announce_m_3,
        R.raw.lock_announce_m_4, R.raw.lock_announce_m_5, R.raw.lock_announce_m_6,
        R.raw.lock_announce_m_7, R.raw.lock_announce_m_8, R.raw.lock_announce_m_9,
        R.raw.lock_announce_m_10, R.raw.lock_announce_m_11, R.raw.lock_announce_m_12,
        R.raw.lock_announce_m_13, R.raw.lock_announce_m_14, R.raw.lock_announce_m_15,
        R.raw.lock_announce_m_16, R.raw.lock_announce_m_17, R.raw.lock_announce_m_18,
        R.raw.lock_announce_m_19, R.raw.lock_announce_m_20, R.raw.lock_announce_m_21,
        R.raw.lock_announce_m_22, R.raw.lock_announce_m_23, R.raw.lock_announce_m_24,
        R.raw.lock_announce_m_25, R.raw.lock_announce_m_26, R.raw.lock_announce_m_27,
        R.raw.lock_announce_m_28, R.raw.lock_announce_m_29, R.raw.lock_announce_m_30,
        R.raw.lock_announce_m_31, R.raw.lock_announce_m_32, R.raw.lock_announce_m_33,
        R.raw.lock_announce_m_34, R.raw.lock_announce_m_35, R.raw.lock_announce_m_36,
        R.raw.lock_announce_m_37, R.raw.lock_announce_m_38, R.raw.lock_announce_m_39,
        R.raw.lock_announce_m_40, R.raw.lock_announce_m_41, R.raw.lock_announce_m_42,
        R.raw.lock_announce_m_43, R.raw.lock_announce_m_44, R.raw.lock_announce_m_45,
        R.raw.lock_announce_m_46, R.raw.lock_announce_m_47, R.raw.lock_announce_m_48,
        R.raw.lock_announce_m_49, R.raw.lock_announce_m_50, R.raw.lock_announce_m_51,
        R.raw.lock_announce_m_52, R.raw.lock_announce_m_53, R.raw.lock_announce_m_54,
        R.raw.lock_announce_m_55, R.raw.lock_announce_m_56, R.raw.lock_announce_m_57,
        R.raw.lock_announce_m_58, R.raw.lock_announce_m_59
    )
}
