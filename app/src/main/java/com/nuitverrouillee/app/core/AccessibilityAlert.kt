package com.nuitverrouillee.app.core

import android.content.Context
import com.nuitverrouillee.app.data.AppTrace
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.service.Notifications

/**
 * ColorOS coupe le service d'accessibilité à chaque redémarrage : aucune API ne permet
 * à l'application de le réactiver elle-même. On alerte l'utilisateur à chaque point de
 * reprise où le mode pourrait devoir fonctionner.
 */
object AccessibilityAlert {

    fun check(context: Context, trigger: String) {
        val ctx = context.applicationContext
        if (Kiosk.isAccessibilityEnabled(ctx)) return
        val posted = Notifications.postAccessibilityDisabled(ctx)
        val result = if (posted) "posted" else "not_posted"
        AppTrace.get(ctx).recordDetail(
            action = "ACCESSIBILITY_OFF",
            ok = posted,
            detail = "trigger=$trigger notification=$result"
        )
        EventLog.get(ctx).append(
            LogEvent.ACCESSIBILITY,
            "disabled trigger=$trigger notification=$result"
        )
    }
}
