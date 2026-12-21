package com.nuitverrouillee.app.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.core.DndController
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.data.NightSettings

enum class SetupId {
    NOTIFICATIONS,
    EXACT_ALARM,
    BATTERY,
    OVERLAY,
    DND,
    FULL_SCREEN,
    ACCESSIBILITY,
    AUTOSTART,
    BACKGROUND,
    RECENTS,
    CONTACTS
}

data class SetupCheck(
    val id: SetupId,
    val title: String,
    val detail: String,
    val colorOsPath: String? = null,
    val ok: Boolean,
    val manual: Boolean = false,
    val blocking: Boolean = false
)

/**
 * Contrôles d'installation. Les réglages ColorOS « démarrage automatique »,
 * « activité en arrière-plan » et « verrouillage dans les récents » ne sont pas
 * détectables par une app : on demande une confirmation explicite à l'utilisateur.
 */
object Onboarding {

    fun checks(context: Context, settings: NightSettings): List<SetupCheck> {
        val packageName = context.packageName
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val exactAlarms = if (Build.VERSION.SDK_INT >= 31) {
            alarmManager?.canScheduleExactAlarms() == true
        } else {
            true
        }
        val battery = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(packageName) == true
        val overlay = Settings.canDrawOverlays(context)
        val dnd = DndController.hasAccess(context)
        val fullScreen = if (Build.VERSION.SDK_INT >= 34) {
            context.getSystemService(NotificationManager::class.java)
                ?.canUseFullScreenIntent() == true
        } else {
            true
        }
        val accessibility = Kiosk.isAccessibilityEnabled(context)
        val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val contacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        return listOf(
            SetupCheck(
                id = SetupId.NOTIFICATIONS,
                title = "Notifications",
                detail = "Affiche la notification discrète du mode nuit et le réveil.",
                colorOsPath = "Paramètres > Applications > Nuit Verrouillée > Notifications",
                ok = notifications
            ),
            SetupCheck(
                id = SetupId.EXACT_ALARM,
                title = "Alarmes exactes",
                detail = "Utile au contrôle +3 min et au watchdog. Le début et la fin utilisent " +
                    "setAlarmClock et restent exacts même si cette autorisation est refusée.",
                colorOsPath = "Paramètres > Applications > Accès spéciaux > Alarmes et rappels",
                ok = exactAlarms
            ),
            SetupCheck(
                id = SetupId.BATTERY,
                title = "Optimisation de la batterie",
                detail = "Sans exclusion, ColorOS tue le service pendant la nuit.",
                colorOsPath = "Paramètres > Batterie > Optimisation de la batterie > Ne pas optimiser",
                ok = battery,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.OVERLAY,
                title = "Afficher par-dessus les autres apps",
                detail = "Indispensable pour réafficher le verrou après extinction de l'écran.",
                colorOsPath = "Paramètres > Applications > Accès spéciaux > Afficher par-dessus",
                ok = overlay,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.DND,
                title = "Accès Ne pas déranger",
                detail = "Active le mode Priorité : alarmes et appels favoris autorisés, le reste muet.",
                colorOsPath = "Paramètres > Son et vibration > Ne pas déranger > Appels : favoris",
                ok = dnd,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.ACCESSIBILITY,
                title = "Service d'accessibilité",
                detail = "Chien de garde et geste d'urgence quand l'écran de verrou n'a pas le focus.",
                colorOsPath = "Paramètres > Accessibilité > Applications installées > Nuit Verrouillée",
                ok = accessibility,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.FULL_SCREEN,
                title = "Notifications plein écran",
                detail = "Permet au réveil de s'afficher même si le lancement d'Activity est bloqué.",
                colorOsPath = "Paramètres > Applications > Accès spéciaux > Notifications plein écran",
                ok = fullScreen
            ),
            SetupCheck(
                id = SetupId.AUTOSTART,
                title = "Démarrage automatique",
                detail = "À autoriser dans ColorOS, sinon le mode ne repart pas après un redémarrage.",
                colorOsPath = "Paramètres > Applications > Démarrage automatique > Nuit Verrouillée",
                ok = settings.confirmedAutostart,
                manual = true,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.BACKGROUND,
                title = "Activité en arrière-plan",
                detail = "Autoriser l'activité en arrière-plan pour relancer l'écran de verrou.",
                colorOsPath = "Applications > Nuit Verrouillée > Batterie > Autoriser l'activité en arrière-plan",
                ok = settings.confirmedBackgroundActivity,
                manual = true,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.RECENTS,
                title = "Verrouiller dans les récents",
                detail = "Évite qu'un balayage dans les récents tue l'application.",
                colorOsPath = "Récents > appui long sur la carte > Verrouiller (cadenas)",
                ok = settings.confirmedRecentsLock,
                manual = true,
                blocking = true
            ),
            SetupCheck(
                id = SetupId.CONTACTS,
                title = "Contacts",
                detail = "Nécessaire pour choisir les contacts VIP et les marquer favoris.",
                colorOsPath = "Paramètres > Applications > Nuit Verrouillée > Autorisations > Contacts",
                ok = contacts
            )
        )
    }

    /**
     * Ouvre le meilleur écran système disponible. Retourne false si même le repli échoue.
     *
     * [SuppressLint] BatteryLife : l'exemption batterie est indispensable au verrou nocturne et
     * l'app n'est pas distribuée sur le Play Store (politique non applicable).
     */
    @SuppressLint("BatteryLife")
    fun open(context: Context, id: SetupId): Boolean {
        val packageName = context.packageName
        val appDetails = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName")
        )
        val intent: Intent = when (id) {
            SetupId.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

            SetupId.EXACT_ALARM -> if (Build.VERSION.SDK_INT >= 31) {
                Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM")
                    .setData(Uri.parse("package:$packageName"))
            } else {
                appDetails
            }

            SetupId.BATTERY -> Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )

            SetupId.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )

            SetupId.DND -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            SetupId.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            SetupId.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= 34) {
                Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT")
                    .setData(Uri.parse("package:$packageName"))
            } else {
                appDetails
            }

            SetupId.AUTOSTART -> {
                return OemIntents.openAutostart(context)
            }

            SetupId.BACKGROUND -> {
                return OemIntents.openBackgroundActivity(context)
            }

            SetupId.RECENTS, SetupId.CONTACTS -> appDetails
        }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            OemIntents.openAppDetails(context)
        }
    }
}
