package com.nuitverrouillee.app.onboarding

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Accès aux écrans ColorOS/OPPO. Les noms de composants varient selon la build
 * (ColorOS 12 → 17) : on essaie une liste de candidats connus, puis on retombe
 * sur la fiche de l'application. Aucun de ces écrans n'est garanti.
 */
object OemIntents {

    private val AUTOSTART_CANDIDATES = listOf(
        "com.coloros.safecenter/.permission.startup.StartupAppListActivity",
        "com.oplus.safecenter/.permission.startup.StartupAppListActivity",
        "com.coloros.oppoguardelf/.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter/.startupapp.StartupAppListActivity",
        "com.oplus.safecenter/.startupapp.StartupAppListActivity",
        "com.coloros.safecenter/com.coloros.safecenter.permission.startup.StartupAppListActivity"
    )

    private val BACKGROUND_CANDIDATES = listOf(
        "com.coloros.safecenter/.privacy.permission.AppPermissionManagerActivity",
        "com.oplus.safecenter/.privacy.permission.AppPermissionManagerActivity",
        "com.coloros.safecenter/.appfreeze.AppFreezeManagerActivity",
        "com.oplus.safecenter/.appfreeze.AppFreezeManagerActivity",
        "com.coloros.oppoguardelf/.powermanager.fuelgaue.PowerUsageModelActivity"
    )

    fun openAutostart(context: Context): Boolean {
        if (openFirst(context, AUTOSTART_CANDIDATES)) return true
        return openAppDetails(context)
    }

    fun openBackgroundActivity(context: Context): Boolean {
        if (openFirst(context, BACKGROUND_CANDIDATES)) return true
        return openAppDetails(context)
    }

    fun openAppDetails(context: Context): Boolean {
        return try {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun openFirst(context: Context, candidates: List<String>): Boolean {
        for (spec in candidates) {
            val component = ComponentName.unflattenFromString(spec) ?: continue
            try {
                context.startActivity(
                    Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return true
            } catch (_: Throwable) {
                // Composant absent sur cette build : candidat suivant.
            }
        }
        return false
    }
}
