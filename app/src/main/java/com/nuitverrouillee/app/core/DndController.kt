package com.nuitverrouillee.app.core

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent

/**
 * Ne pas déranger en mode PRIORITÉ (et non « alarmes uniquement ») :
 * c'est le seul filtre qui laisse sonner les appels des contacts favoris.
 * Les catégories ALARMES et APPELS sont réactivées, et l'ancienne politique
 * est sauvegardée puis restaurée à la fin du mode.
 */
object DndController {

    private const val PREFS = "dnd_backup"

    /** Constante @SystemApi : valeur 1 = seules les conversations importantes. */
    private const val CONVERSATION_SENDERS_IMPORTANT = 1

    fun hasAccess(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return try {
            nm.isNotificationPolicyAccessGranted
        } catch (_: Throwable) {
            false
        }
    }

    fun enable(context: Context, log: EventLog): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!hasAccess(context)) {
            log.append(LogEvent.DND, "access_denied")
            return false
        }
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean("saved", false)) {
                val policy = nm.notificationPolicy
                prefs.edit()
                    .putInt("filter", nm.currentInterruptionFilter)
                    .putInt("categories", policy.priorityCategories)
                    .putInt("callSenders", policy.priorityCallSenders)
                    .putInt("messageSenders", policy.priorityMessageSenders)
                    .putInt(
                        "conversationSenders",
                        if (Build.VERSION.SDK_INT >= 30) {
                            policy.priorityConversationSenders
                        } else {
                            CONVERSATION_SENDERS_IMPORTANT
                        }
                    )
                    .putBoolean("saved", true)
                    .commit()
            }

            val current = nm.notificationPolicy
            val categories = current.priorityCategories or
                NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
                NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
            val callSenders =
                if (current.priorityCallSenders == NotificationManager.Policy.PRIORITY_SENDERS_ANY) {
                    current.priorityCallSenders
                } else {
                    // Favoris (contacts marqués d'une étoile) : seuls les VIP sonnent.
                    NotificationManager.Policy.PRIORITY_SENDERS_STARRED
                }
            val policy = if (Build.VERSION.SDK_INT >= 30) {
                NotificationManager.Policy(
                    categories,
                    callSenders,
                    current.priorityMessageSenders,
                    current.priorityConversationSenders
                )
            } else {
                @Suppress("DEPRECATION")
                NotificationManager.Policy(categories, callSenders, current.priorityMessageSenders)
            }
            nm.setNotificationPolicy(policy)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            log.append(LogEvent.DND, "priority_enabled")
            true
        } catch (t: Throwable) {
            log.append(LogEvent.DND, "error=${t.javaClass.simpleName}")
            false
        }
    }

    fun restore(context: Context, log: EventLog) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("saved", false)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        try {
            if (nm != null && nm.isNotificationPolicyAccessGranted) {
                val categories = prefs.getInt("categories", NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS)
                val callSenders = prefs.getInt("callSenders", NotificationManager.Policy.PRIORITY_SENDERS_ANY)
                val messageSenders = prefs.getInt("messageSenders", NotificationManager.Policy.PRIORITY_SENDERS_ANY)
                val conversationSenders = prefs.getInt(
                    "conversationSenders",
                    if (Build.VERSION.SDK_INT >= 30) {
                        CONVERSATION_SENDERS_IMPORTANT
                    } else {
                        0
                    }
                )
                val policy = if (Build.VERSION.SDK_INT >= 30) {
                    NotificationManager.Policy(categories, callSenders, messageSenders, conversationSenders)
                } else {
                    @Suppress("DEPRECATION")
                    NotificationManager.Policy(categories, callSenders, messageSenders)
                }
                nm.setNotificationPolicy(policy)
                nm.setInterruptionFilter(
                    prefs.getInt("filter", NotificationManager.INTERRUPTION_FILTER_ALL)
                )
                log.append(LogEvent.DND, "restored")
            }
        } catch (t: Throwable) {
            log.append(LogEvent.DND, "restore_error=${t.javaClass.simpleName}")
        } finally {
            prefs.edit().putBoolean("saved", false).apply()
        }
    }

    /** Appelé au démarrage : répare un DND resté en place après un kill du process. */
    fun restoreIfStale(context: Context, log: EventLog) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("saved", false)) {
            restore(context, log)
        }
    }
}
