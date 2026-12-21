package com.nuitverrouillee.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import com.nuitverrouillee.app.core.EmergencyCode
import com.nuitverrouillee.app.data.EmergencyMethod
import com.nuitverrouillee.app.data.SettingsStore
import com.nuitverrouillee.app.onboarding.ContactsHelper
import com.nuitverrouillee.app.ui.theme.Danger
import com.nuitverrouillee.app.ui.theme.MoonDim
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EmergencySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val settings by store.settings.collectAsState()
    val scope = rememberCoroutineScope()

    var showCodeDialog by remember { mutableStateOf(false) }
    var confirmDeleteCode by remember { mutableStateOf(false) }
    var starMessage by remember { mutableStateOf<String?>(null) }
    var pendingStar by remember { mutableStateOf(false) }

    fun starVipContacts() {
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                ContactsHelper.starContacts(
                    context,
                    settings.vipContacts.map { it.number }
                )
            }
            starMessage = if (count > 0) {
                "$count contact(s) marqué(s) favori(s). Vérifiez que « Appels des favoris » est actif dans Ne pas déranger."
            } else {
                "Aucun contact n'a pu être marqué. Ajoutez-les manuellement aux favoris dans l'app Contacts."
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            scope.launch {
                val contact = withContext(Dispatchers.IO) {
                    ContactsHelper.readPhone(context, uri)
                }
                if (contact != null) {
                    store.update { current ->
                        current.copy(vipContacts = current.vipContacts + contact)
                    }
                }
            }
        }
    }

    val writeContactsPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingStar) {
            pendingStar = false
            starVipContacts()
        }
    }

    val hasWriteContacts = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED

    ScreenScaffold(
        title = "Urgence",
        subtitle = "Sortie, code long et contacts VIP",
        onBack = onBack
    ) {
        Section("Méthode de déverrouillage") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.emergencyMethod == EmergencyMethod.GESTURE,
                    onClick = { store.update { it.copy(emergencyMethod = EmergencyMethod.GESTURE) } },
                    label = { Text("Geste volume") }
                )
                FilterChip(
                    selected = settings.emergencyMethod == EmergencyMethod.CODE,
                    onClick = { store.update { it.copy(emergencyMethod = EmergencyMethod.CODE) } },
                    label = { Text("Code long") }
                )
            }
            Text(
                "Geste : maintenir Volume Bas enfoncé, puis appuyer 5 fois sur Volume Haut " +
                    "(moins de 5 s) sans relâcher Volume Bas. Il fonctionne aussi en écran noir " +
                    "pur pendant le verrou.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Les deux méthodes restent toujours actives : ce choix ne change que la mise en avant. " +
                    "Le code long est le secours si les boutons volume sont cassés.",
                style = MaterialTheme.typography.bodySmall,
                color = MoonDim
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { showCodeDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (settings.hasEmergencyCode) "Modifier le code" else "Définir un code")
                }
                if (settings.hasEmergencyCode) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { confirmDeleteCode = true }) {
                        Text("Supprimer", color = Danger)
                    }
                }
            }
            if (settings.hasEmergencyCode) {
                Text(
                    "Code de secours actif · ${EmergencyCode.MIN_LENGTH}–${EmergencyCode.MAX_LENGTH} chiffres · haché PBKDF2",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Aucun code défini : la sortie repose uniquement sur le geste volume. " +
                        "Définissez un code de secours si les touches volume sont fragiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger
                )
            }
        }

        Section("Délai de réflexion") {
            var countdown by remember(settings.countdownSeconds) {
                mutableFloatStateOf(settings.countdownSeconds.toFloat())
            }
            Text(
                "Compte à rebours avant déverrouillage : ${countdown.roundToInt()} s",
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = countdown,
                onValueChange = { countdown = it },
                valueRange = 20f..300f,
                steps = 27,
                onValueChangeFinished = {
                    store.update { it.copy(countdownSeconds = countdown.roundToInt()) }
                }
            )
            Text(
                "Minimum 20 s. Un bouton Annuler reste affiché pendant tout le compte à rebours.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Section("Garde-fou absolu") {
            var maxHours by remember(settings.maxDurationHours) {
                mutableFloatStateOf(settings.maxDurationHours.toFloat())
            }
            Text(
                "Durée maximale du verrou : ${maxHours.roundToInt()} h",
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = maxHours,
                onValueChange = { maxHours = it },
                valueRange = 1f..12f,
                steps = 10,
                onValueChangeFinished = {
                    store.update { it.copy(maxDurationHours = maxHours.roundToInt()) }
                }
            )
            Text(
                "Même si l'heure de fin est mal réglée ou si le réveil ne sonne pas, " +
                    "le mode se coupe à cette limite.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Section("Contacts VIP") {
            Text(
                "Toujours joignables pendant le verrou : un numéro composé directement depuis " +
                    "l'écran de verrouillage, et les appels entrants des favoris autorisés par le DND.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (settings.vipContacts.isEmpty()) {
                Text(
                    "Aucun contact VIP.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MoonDim
                )
            }
            settings.vipContacts.forEach { contact ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(contact.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            contact.number,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        store.update { current ->
                            current.copy(
                                vipContacts = current.vipContacts.filterNot {
                                    it.number == contact.number
                                }
                            )
                        }
                    }) {
                        Text("Retirer", color = Danger)
                    }
                }
            }
            OutlinedButton(
                onClick = { picker.launch(null) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Ajouter un contact VIP")
            }
            if (settings.vipContacts.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        if (hasWriteContacts) {
                            starVipContacts()
                        } else {
                            pendingStar = true
                            writeContactsPermission.launch(Manifest.permission.WRITE_CONTACTS)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Marquer les VIP comme favoris")
                }
                Text(
                    "Android n'autorise pas une app à ajouter un numéro à la liste blanche DND. " +
                        "Marquer les VIP comme favoris (et activer « Appels des favoris » dans " +
                        "Ne pas déranger) est la seule méthode fiable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MoonDim
                )
            }
            starMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MoonDim)
            }
        }

        Section("Appel d'urgence") {
            Text(
                "Le 112 est toujours accessible depuis l'écran de verrouillage. " +
                    "L'appel sort temporairement de l'épinglage : c'est volontaire, pour laisser " +
                    "le composeur système s'afficher.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "À tester sur votre appareil : le composeur Oppo doit rester accessible pendant " +
                    "le verrou. Voir la checklist de tests.",
                style = MaterialTheme.typography.bodySmall,
                color = MoonDim
            )
        }
    }

    if (showCodeDialog) {
        CodeSetupDialog(
            onDismiss = { showCodeDialog = false },
            onConfirm = { code ->
                showCodeDialog = false
                scope.launch {
                    val hash = withContext(Dispatchers.Default) { EmergencyCode.create(code) }
                    store.update {
                        it.copy(codeSalt = hash.salt, codeHash = hash.hash)
                    }
                }
            }
        )
    }

    if (confirmDeleteCode) {
        AlertDialog(
            onDismissRequest = { confirmDeleteCode = false },
            title = { Text("Supprimer le code ?") },
            text = {
                Text(
                    "Le geste volume restera la seule sortie d'urgence. " +
                        "En cas de boutons cassés, il faudra passer par le mode sans échec ou ADB."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteCode = false
                    store.update { it.copy(codeSalt = null, codeHash = null) }
                }) {
                    Text("Supprimer", color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteCode = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun CodeSetupDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = EmergencyCode.isValidFormat(first) && first == second

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Code de secours") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "10 à 16 chiffres. Il sera demandé après le compte à rebours. " +
                        "Il est stocké haché (PBKDF2-SHA256) et ne quitte jamais l'appareil.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it.filter(Char::isDigit).take(16) },
                    label = { Text("Code") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = second,
                    onValueChange = { second = it.filter(Char::isDigit).take(16) },
                    label = { Text("Confirmer le code") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                if (first.isNotEmpty() && first.length < EmergencyCode.MIN_LENGTH) {
                    Text(
                        "Encore ${EmergencyCode.MIN_LENGTH - first.length} chiffre(s).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MoonDim
                    )
                }
                if (second.isNotEmpty() && first != second) {
                    Text(
                        "Les deux saisies diffèrent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Danger
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(first) },
                enabled = valid
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
