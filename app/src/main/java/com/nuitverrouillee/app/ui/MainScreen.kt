package com.nuitverrouillee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuitverrouillee.app.alarm.LockAnnounce
import com.nuitverrouillee.app.core.Kiosk
import com.nuitverrouillee.app.core.LockAnnounceText
import com.nuitverrouillee.app.core.LockTier
import com.nuitverrouillee.app.core.NightModeController
import com.nuitverrouillee.app.core.TimeWindow
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.data.LogEvent
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.onboarding.OemIntents
import com.nuitverrouillee.app.onboarding.Onboarding
import com.nuitverrouillee.app.schedule.NightScheduler
import com.nuitverrouillee.app.ui.theme.Danger
import com.nuitverrouillee.app.ui.theme.Moon
import com.nuitverrouillee.app.ui.theme.Success
import com.nuitverrouillee.app.ui.theme.Warning
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    onOpenOnboarding: () -> Unit,
    onOpenEmergency: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val controller = remember { NightModeController.get(context) }
    val settings by store.settings.collectAsState()
    val session by controller.session.collectAsState()

    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val zonedNow = remember(now) { TimeWindow.toZoned(now) }
    val window = remember(settings.startMinutes, settings.endMinutes, settings.activeDays, now) {
        TimeWindow.activeWindow(
            zonedNow,
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
    }
    val nextStart = remember(settings.startMinutes, settings.endMinutes, settings.activeDays, now) {
        TimeWindow.nextStart(
            zonedNow,
            settings.startMinutes,
            settings.endMinutes,
            settings.activeDays
        )
    }
    val tier = remember(now / 5_000L, session) { Kiosk.detectTier(context) }
    val suspended = session == null &&
        TimeWindow.suspensionActive(store.suspensionUntil(), now, window)
    val blockingIssues = remember(settings, now / 5_000L) {
        Onboarding.checks(context, settings).count { it.blocking && !it.ok }
    }
    val accessibilityEnabled = remember(now / 5_000L) {
        Kiosk.isAccessibilityEnabled(context)
    }
    var showTestDialog by remember { mutableStateOf(false) }
    var holoPreviewMinutes by remember { mutableStateOf(0) }

    val active = session != null
    val statusTitle = when {
        active && tier == LockTier.REINFORCED -> "Verrouillé"
        active -> "Verrouillé — dégradé"
        settings.enabled && suspended -> "Suspendu"
        settings.enabled -> "Activé"
        else -> "Inactif"
    }
    val statusColor = when {
        active && tier == LockTier.REINFORCED -> Success
        active -> Warning
        settings.enabled -> Moon
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusDetail = when {
        active && session != null -> {
            val end = TimeWindow.toZoned(session!!.endAt).let { it.hour * 60 + it.minute }
            "Verrou actif jusqu'à ${TimeWindow.formatTime(end)}"
        }
        suspended -> {
            val until = window?.end?.let {
                TimeWindow.formatTime(it.hour * 60 + it.minute)
            } ?: "la fin de la fenêtre"
            "Sortie d'urgence : relance automatique en pause jusqu'à $until. " +
                "Le verrou reste réactivable."
        }
        settings.enabled && nextStart != null -> "Prochaine activation : ${TimeWindow.formatDateTime(nextStart)}"
        settings.enabled -> "Aucune occurrence planifiée."
        else -> "Le mode nuit est désactivé."
    }

    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            title = "Nuit Verrouillée",
            subtitle = "Verrou nocturne local · aucune donnée envoyée"
        ) {
        Section("État") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                    Text(
                        text = statusDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (active) {
                    StatusPill(
                        text = if (tier == LockTier.REINFORCED) "N2 renforcé" else "N2 dégradé",
                        color = if (tier == LockTier.REINFORCED) Success else Warning
                    )
                }
            }

            if (active && session != null) {
                val end = TimeWindow.toZoned(session!!.endAt).let { it.hour * 60 + it.minute }
                Text(
                    "Fin automatique : ${TimeWindow.formatTime(end)} " +
                        "(plafond ${settings.maxDurationHours} h)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (active && tier == LockTier.DETERRENT) {
                Text(
                    "Verrou dégradé : autorisez l'affichage par-dessus les autres apps, " +
                        "le service d'accessibilité et l'accès Ne pas déranger pour un confinement complet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning
                )
            }

            if (!accessibilityEnabled) {
                Text(
                    "Accessibilité désactivée : le verrou ne pourra pas fonctionner. " +
                        "Réactivez le service d'accessibilité de Nuit Verrouillée dans les réglages.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Danger
                )
            }

            if (settings.enabled && suspended) {
                OutlinedButton(
                    onClick = {
                        store.clearSuspension()
                        EventLog.get(context).append(
                            LogEvent.RECOVERY,
                            "suspension_cleared source=manual"
                        )
                        controller.onUiResume()
                        NightScheduler.rescheduleAll(context)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Réactiver pour cette nuit")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Interrupteur général", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (settings.enabled) "Le mode s'active et se coupe automatiquement."
                        else "Planification désactivée.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { value ->
                        val wasSuspended = store.suspensionUntil() > System.currentTimeMillis()
                        store.update { it.copy(enabled = value) }
                        if (value && wasSuspended) store.clearSuspension()
                        EventLog.get(context).append(
                            LogEvent.TIER,
                            "switch_enabled=$value" +
                                if (value && wasSuspended) " suspension_cleared" else ""
                        )
                        if (value) {
                            controller.onUiResume()
                        } else {
                            controller.endMode(NightModeController.REASON_USER)
                        }
                        NightScheduler.rescheduleAll(context)
                    }
                )
            }
        }

        Section("Apparence") {
            Text(
                "Thème de couleur (application immédiate). Glissez sur la ligne de teinte : " +
                    "les accents et les cadres suivent la couleur choisie. L'écran de verrouillage " +
                    "garde un fond noir pur et une teinte très sombre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Teinte",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "${settings.themeHue}°",
                    style = MaterialTheme.typography.labelLarge,
                    color = Moon
                )
            }
            HueBar(
                hue = settings.themeHue,
                onHueChange = { hue ->
                    store.update { it.copy(themeHue = hue) }
                }
            )
        }

        if (blockingIssues > 0) {
            Section("Installation à terminer") {
                Text(
                    "$blockingIssues réglage(s) indispensable(s) manquent. Sans eux, " +
                        "le verrou reste dissuasif et peut être contourné.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning
                )
                OutlinedButton(onClick = onOpenOnboarding, modifier = Modifier.fillMaxWidth()) {
                    Text("Ouvrir l'assistant")
                }
            }
        }

        Section("Aide ColorOS") {
            Text(
                "Pour que le verrou reparte après un redémarrage, activez « Lancement " +
                    "automatique » et « Activité en arrière-plan » pour Nuit Verrouillée.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { OemIntents.openAppDetails(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Ouvrir les réglages de l'application")
            }
        }

        Section("Horaires") {
            TimeRow("Début", settings.startMinutes) { minutes ->
                store.update { it.copy(startMinutes = minutes) }
                NightScheduler.rescheduleAll(context)
            }
            TimeRow("Fin", settings.endMinutes) { minutes ->
                store.update { it.copy(endMinutes = minutes) }
                NightScheduler.rescheduleAll(context)
            }
            Text(
                "Durée : ${formatDuration(TimeWindow.durationMinutes(settings.startMinutes, settings.endMinutes))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text("Jours actifs", style = MaterialTheme.typography.bodyLarge)
            DaySelector(
                selected = settings.activeDays,
                onToggle = { day ->
                    val nextDays = if (day in settings.activeDays) {
                        settings.activeDays - day
                    } else {
                        settings.activeDays + day
                    }
                    if (nextDays.isNotEmpty()) {
                        store.update { it.copy(activeDays = nextDays) }
                        NightScheduler.rescheduleAll(context)
                    }
                }
            )
            if (window != null) {
                Text(
                    "Fenêtre en cours : jusqu'à ${TimeWindow.formatTime(
                        TimeWindow.toZoned(window.end.toInstant().toEpochMilli()).let { it.hour * 60 + it.minute }
                    )}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Moon
                )
            }
        }

        val announcePhrase = LockAnnounceText.scheduledPhrase(settings)
        Section("Hologramme et annonce vocale") {
            SettingRow(
                title = "Hologramme et annonce au verrouillage",
                description = "À ${TimeWindow.formatTime(settings.startMinutes)}, une animation " +
                    "holographique s'affiche, puis la voix annonce : « $announcePhrase » " +
                    "La durée suit vos horaires."
            ) {
                Switch(
                    checked = settings.lockAnnounceEnabled && settings.enabled,
                    enabled = settings.enabled,
                    onCheckedChange = { value ->
                        store.update { it.copy(lockAnnounceEnabled = value) }
                        if (!value) LockAnnounce.stop(context, "disabled")
                        EventLog.get(context).append(
                            LogEvent.TIER,
                            "lock_announce_enabled=$value"
                        )
                    }
                )
            }
            if (!settings.enabled) {
                Text(
                    "L'hologramme et l'annonce ne se lancent que lorsque l'interrupteur " +
                        "général est actif.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning
                )
            } else {
                Text(
                    "Écran éteint : voix seule, sans lumière. Le test de verrou reste muet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = {
                    val previewMinutes = LockAnnounceText.scheduledMinutes(store.current)
                    LockAnnounce.speak(context, previewMinutes, source = "preview")
                    holoPreviewMinutes = previewMinutes
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tester l'animation")
            }
        }

        Section("Écran nocturne") {
            SettingRow(
                title = "Éteindre l'écran pendant le verrou",
                description = "Après le délai sans interaction, l'écran passe en noir pur (contenu " +
                    "masqué, luminosité minimale) sans endormir l'appareil, pour que le geste " +
                    "d'urgence reste actif. En fin de session, l'écran est mis en veille."
            ) {
                Switch(
                    checked = settings.screenOffEnabled,
                    onCheckedChange = { value ->
                        store.update { it.copy(screenOffEnabled = value) }
                    }
                )
            }
            if (settings.screenOffEnabled) {
                Text("Délai sans interaction", style = MaterialTheme.typography.bodyLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        15 to "15 s",
                        30 to "30 s",
                        60 to "1 min",
                        120 to "2 min",
                        300 to "5 min"
                    ).forEach { (seconds, label) ->
                        val selected = settings.screenOffDelaySeconds == seconds
                        val shape = RoundedCornerShape(50)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .border(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape
                                )
                                .clickable {
                                    store.update { it.copy(screenOffDelaySeconds = seconds) }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                maxLines = 1,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    "Le premier toucher ou une touche volume réaffiche le verrou. Le bouton " +
                        "Power endort réellement l'appareil et le réveille. Le geste d'urgence " +
                        "et le code de secours restent disponibles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "L'écran suivra le délai de veille du système (aucun maintien d'écran par le verrou).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Section("Réveil") {
            SettingRow(
                title = "Alarme intégrée",
                description = "Seul réveil garanti pendant le verrou (l'app Horloge système peut être masquée)."
            ) {
                Switch(
                    checked = settings.wakeAlarmEnabled && settings.enabled,
                    enabled = settings.enabled,
                    onCheckedChange = { value ->
                        store.update { it.copy(wakeAlarmEnabled = value) }
                        NightScheduler.rescheduleAll(context)
                    }
                )
            }
            if (!settings.enabled) {
                Text(
                    "Le réveil intégré ne sonne que lorsque l'interrupteur général est actif.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning
                )
            }
            if (settings.wakeAlarmEnabled) {
                TimeRow("Heure du réveil", settings.wakeAlarmMinutes) { minutes ->
                    store.update { it.copy(wakeAlarmMinutes = minutes) }
                    NightScheduler.rescheduleAll(context)
                }
                Text(
                    "Report de ${settings.snoozeMinutes} min disponible depuis l'écran de réveil.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Section("Sécurité") {
            OutlinedButton(onClick = onOpenEmergency, modifier = Modifier.fillMaxWidth()) {
                Text("Sortie d'urgence, code et contacts VIP")
            }
            OutlinedButton(onClick = onOpenOnboarding, modifier = Modifier.fillMaxWidth()) {
                Text("Réglages ColorOS et permissions")
            }
            OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
                Text("Journal local")
            }
        }

        Section("Tests") {
            Text(
                "Vérifiez le verrou avant la première nuit. Le test se termine seul et " +
                    "la sortie d'urgence reste disponible.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { showTestDialog = true },
                enabled = session == null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tester le verrou (2 minutes)")
            }
        }

            Text(
                "Aucune permission INTERNET n'est déclarée. Le verrou utilise l'épinglage " +
                    "d'écran, l'accessibilité, l'affichage par-dessus et le mode Ne pas déranger.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val previewMinutes = holoPreviewMinutes
        if (previewMinutes > 0) {
            LockHoloOverlay(
                minutes = previewMinutes,
                source = "preview",
                onFinished = { holoPreviewMinutes = 0 }
            )
        }
    }

    if (showTestDialog) {
        AlertDialog(
            onDismissRequest = { showTestDialog = false },
            title = { Text("Tester le verrou ?") },
            text = {
                Text(
                    "L'écran de verrouillage s'affiche immédiatement pendant 2 minutes. " +
                        "Sortie d'urgence : maintenir Volume Bas enfoncé et, sans le relâcher, " +
                        "appuyer 5 fois sur Volume Haut ; ou saisir votre code de secours."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showTestDialog = false
                    controller.testLock(2)
                }) {
                    Text("Démarrer le test", color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestDialog = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun DaySelector(
    selected: Set<Int>,
    onToggle: (Int) -> Unit
) {
    val labels = listOf("L", "M", "M", "J", "V", "S", "D")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val day = index + 1
            Box(Modifier.weight(1f)) {
                FilterChip(
                    selected = day in selected,
                    onClick = { onToggle(day) },
                    label = {
                        Text(label, fontSize = 13.sp, modifier = Modifier.fillMaxWidth())
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun formatDuration(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins == 0) "$hours h" else "$hours h ${mins.toString().padStart(2, '0')}"
}
