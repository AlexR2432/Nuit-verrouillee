package com.nuitverrouillee.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.onboarding.Onboarding
import com.nuitverrouillee.app.onboarding.SetupCheck
import com.nuitverrouillee.app.onboarding.SetupId
import com.nuitverrouillee.app.ui.theme.Danger
import com.nuitverrouillee.app.ui.theme.MoonDim
import com.nuitverrouillee.app.ui.theme.Success
import com.nuitverrouillee.app.ui.theme.Warning
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val settings by store.settings.collectAsState()

    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_500L)
            tick++
        }
    }
    val checks = remember(settings, tick) { Onboarding.checks(context, settings) }
    val ready = checks.none { it.blocking && !it.ok }
    val okCount = checks.count { it.ok }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val contactsPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun openCheck(id: SetupId) {
        when (id) {
            SetupId.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    Onboarding.open(context, id)
                }
            }

            SetupId.CONTACTS -> contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            else -> Onboarding.open(context, id)
        }
    }

    ScreenScaffold(
        title = "Assistant d'installation",
        subtitle = "ColorOS 17 · $okCount/${checks.size} étapes validées",
        onBack = onBack
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, if (ready) Success.copy(alpha = 0.4f) else Warning.copy(alpha = 0.4f))
        ) {
            Text(
                text = if (ready) {
                    "Tout est prêt pour un verrou renforcé. Terminez l'assistant pour masquer les alertes."
                } else {
                    "Les étapes marquées d'un point orange/rouge sont nécessaires. " +
                        "Les chemins de menu sont indicatifs : Oppo les déplace parfois. " +
                        "Le bouton « Ouvrir » tente l'écran exact puis la fiche de l'application."
                },
                modifier = Modifier.padding(14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (ready) Success else Warning
            )
        }

        checks.forEach { check ->
            SetupCard(
                check = check,
                onOpen = { openCheck(check.id) },
                onManualToggle = {
                    store.update { current ->
                        when (check.id) {
                            SetupId.AUTOSTART -> current.copy(
                                confirmedAutostart = !current.confirmedAutostart
                            )

                            SetupId.BACKGROUND -> current.copy(
                                confirmedBackgroundActivity = !current.confirmedBackgroundActivity
                            )

                            SetupId.RECENTS -> current.copy(
                                confirmedRecentsLock = !current.confirmedRecentsLock
                            )

                            else -> current
                        }
                    }
                }
            )
        }

        Button(
            onClick = {
                store.update { it.copy(onboardingDone = true) }
                onBack()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (ready) "Terminer l'assistant" else "Terminer malgré les étapes manquantes")
        }

        Text(
            "Rappel : sans le service d'accessibilité, le geste d'urgence ne fonctionne " +
                "que lorsque l'écran de verrouillage est au premier plan. Le code de secours " +
                "reste toujours disponible.",
            style = MaterialTheme.typography.bodySmall,
            color = MoonDim
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SetupCard(
    check: SetupCheck,
    onOpen: () -> Unit,
    onManualToggle: () -> Unit
) {
    val borderColor = when {
        check.ok -> Success.copy(alpha = 0.35f)
        check.manual -> Warning.copy(alpha = 0.4f)
        else -> Danger.copy(alpha = 0.35f)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 5.dp)) {
                    StatusDot(ok = check.ok, manual = check.manual)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(check.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        check.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            check.colorOsPath?.let {
                Text(
                    "Chemin probable : $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MoonDim
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpen) {
                    Text(if (check.ok) "Vérifier" else "Ouvrir les réglages")
                }
                if (check.manual) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (check.ok) "Confirmé" else "À faire",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (check.ok) Success else Warning
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = check.ok, onCheckedChange = { onManualToggle() })
                }
            }
            if (check.colorOsPath == null) {
                Text(
                    "Écran standard Android.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}
