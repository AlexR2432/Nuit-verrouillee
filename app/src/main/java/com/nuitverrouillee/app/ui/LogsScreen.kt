package com.nuitverrouillee.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nuitverrouillee.app.data.AppTrace
import com.nuitverrouillee.app.data.EventLog
import com.nuitverrouillee.app.ui.theme.Danger
import com.nuitverrouillee.app.ui.theme.MoonDim

@Composable
fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val log = remember { EventLog.get(context) }
    val trace = remember { AppTrace.get(context) }
    var entries by remember { mutableStateOf(log.read(400)) }
    var traceEntries by remember { mutableStateOf(trace.read()) }
    var confirmClear by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    fun refresh() {
        entries = log.read(400)
        traceEntries = trace.read()
    }

    ScreenScaffold(
        title = "Journal local",
        subtitle = "Activations, fins et sorties d'urgence",
        onBack = onBack
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(
                    ClipData.newPlainText(
                        "Nuit Verrouillée",
                        log.asText() + "\n\n" + trace.asText()
                    )
                )
                copied = true
            }) {
                Text(if (copied) "Copié" else "Copier")
            }
            OutlinedButton(onClick = { refresh() }) {
                Text("Rafraîchir")
            }
            TextButton(onClick = { confirmClear = true }) {
                Text("Effacer", color = Danger)
            }
        }

        Text(
            "Aucun envoi réseau : le journal est un simple fichier local.",
            style = MaterialTheme.typography.bodySmall,
            color = MoonDim
        )

        if (traceEntries.isNotEmpty()) {
            Text(
                "Trace planification et accessibilité (50 dernières entrées)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            traceEntries.reversed().forEach { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Text(
                        entry.formattedDate(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MoonDim
                    )
                    Text(
                        "${entry.action} — ${if (entry.ok) "OK" else "ÉCHEC"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (entry.exception.isNotBlank()) {
                        Text(
                            entry.exception,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        }

        if (entries.isEmpty()) {
            Text(
                "Aucun événement enregistré.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        entries.forEach { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    entry.formattedDate(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MoonDim
                )
                Text(
                    entry.type,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (entry.detail.isNotBlank()) {
                    Text(
                        entry.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Effacer le journal ?") },
            text = { Text("Les événements passés ne pourront pas être récupérés.") },
            confirmButton = {
                TextButton(onClick = {
                    log.clear()
                    trace.clear()
                    entries = emptyList()
                    traceEntries = emptyList()
                    confirmClear = false
                }) {
                    Text("Effacer", color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Annuler") }
            }
        )
    }
}
