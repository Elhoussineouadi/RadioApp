package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ClinicalDateUtils
import com.example.data.ClinicalInputValidators
import com.example.data.ClinicalPresets
import com.example.data.Workspace
import com.example.ui.theme.ClinicalMonoSmall

private const val MAX_MACHINES = 20
private const val MAX_TIME_SLOTS = 40

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleConfigCard(
    workspace: Workspace?,
    canEdit: Boolean,
    isSaving: Boolean,
    onSaveConfig: (machines: List<String>, timeSlots: List<String>, onComplete: (Boolean) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditor by remember { mutableStateOf(false) }

    val machines = remember(workspace) {
        workspace?.resolvedMachines() ?: ClinicalPresets.roomsAndMachines
    }
    val timeSlots = remember(workspace) {
        workspace?.resolvedTimeSlots() ?: ClinicalPresets.timeSlots
    }

    if (showEditor) {
        ScheduleConfigDialog(
            initialMachines = machines,
            initialTimeSlots = timeSlots,
            isSaving = isSaving,
            onDismiss = { showEditor = false },
            onSave = { newMachines, newSlots ->
                onSaveConfig(newMachines, newSlots) { ok ->
                    if (ok) showEditor = false
                }
            }
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("schedule_config_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.config_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${machines.size} salles • ${timeSlots.size} créneaux",
                            style = ClinicalMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.config_machines_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    machines.forEach { machine ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = machine,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.config_slots_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val slotPreview = if (timeSlots.size > 10) {
                    "${timeSlots.take(10).joinToString("  •  ")}  •  +${timeSlots.size - 10}"
                } else {
                    timeSlots.joinToString("  •  ")
                }
                Text(
                    text = slotPreview,
                    style = ClinicalMonoSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (canEdit) {
                OutlinedButton(
                    onClick = { showEditor = true },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("configure_schedule_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.config_edit_button))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleConfigDialog(
    initialMachines: List<String>,
    initialTimeSlots: List<String>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<String>, List<String>) -> Unit
) {
    var machines by remember(initialMachines) { mutableStateOf(initialMachines) }
    var timeSlots by remember(initialTimeSlots) { mutableStateOf(initialTimeSlots.sorted()) }
    var machineDraft by remember { mutableStateOf("") }
    var slotDraft by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val minMachineError = stringResource(R.string.config_error_min_machine)
    val minSlotError = stringResource(R.string.config_error_min_slot)

    val addMachine = {
        val cleaned = ClinicalInputValidators.collapseSpaces(machineDraft)
        when {
            cleaned.isBlank() || !ClinicalInputValidators.isValidRoomName(cleaned) -> {
                errorMessage = "Nom de machine ou salle invalide (lettres, chiffres, parenthèses)."
            }
            machines.any { it.equals(cleaned, ignoreCase = true) } -> {
                errorMessage = "Cette machine ou salle existe déjà."
            }
            machines.size >= MAX_MACHINES -> {
                errorMessage = "Maximum $MAX_MACHINES machines ou salles."
            }
            else -> {
                machines = machines + cleaned
                machineDraft = ""
                errorMessage = null
            }
        }
    }

    val addSlot = {
        val cleaned = slotDraft.trim()
        when {
            !ClinicalDateUtils.isValidTimeSlot(cleaned) -> {
                errorMessage = "Entrez une heure valide au format HH:mm (ex. 08:15)."
            }
            timeSlots.contains(cleaned) -> {
                errorMessage = "Ce créneau horaire existe déjà."
            }
            timeSlots.size >= MAX_TIME_SLOTS -> {
                errorMessage = "Maximum $MAX_TIME_SLOTS créneaux horaires."
            }
            else -> {
                timeSlots = (timeSlots + cleaned).sorted()
                slotDraft = ""
                errorMessage = null
            }
        }
    }

    ClinicalFormDialogShell(
        title = stringResource(R.string.config_card_title),
        isSaving = isSaving,
        validationError = errorMessage,
        saveButtonTag = "schedule_config_save_button",
        onDismiss = onDismiss,
        onSaveClick = {
            when {
                machines.isEmpty() -> errorMessage = minMachineError
                timeSlots.isEmpty() -> errorMessage = minSlotError
                else -> {
                    errorMessage = null
                    onSave(machines, timeSlots.sorted())
                }
            }
        }
    ) {
        Text(
            text = stringResource(R.string.config_card_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Machines & rooms section
        Text(
            text = "${stringResource(R.string.config_machines_label)} (${machines.size}/$MAX_MACHINES)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = machineDraft,
                onValueChange = {
                    machineDraft = ClinicalInputValidators.filterRoomName(it)
                    errorMessage = null
                },
                label = { Text(stringResource(R.string.config_add_machine_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .weight(1f)
                    .testTag("config_machine_input")
            )
            IconButton(
                onClick = addMachine,
                enabled = !isSaving && machines.size < MAX_MACHINES,
                modifier = Modifier.testTag("config_add_machine_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Ajouter la machine",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            machines.forEach { machine ->
                InputChip(
                    selected = false,
                    onClick = {
                        if (machines.size > 1) {
                            machines = machines - machine
                            errorMessage = null
                        } else {
                            errorMessage = minMachineError
                        }
                    },
                    label = { Text(machine, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Retirer $machine",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Time slots section
        Text(
            text = "${stringResource(R.string.config_slots_label)} (${timeSlots.size}/$MAX_TIME_SLOTS)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = slotDraft,
                onValueChange = {
                    slotDraft = ClinicalInputValidators.filterTimeSlot(it)
                    errorMessage = null
                },
                label = { Text(stringResource(R.string.config_add_slot_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("config_slot_input")
            )
            IconButton(
                onClick = addSlot,
                enabled = !isSaving && timeSlots.size < MAX_TIME_SLOTS,
                modifier = Modifier.testTag("config_add_slot_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Ajouter le créneau",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            timeSlots.forEach { slot ->
                InputChip(
                    selected = false,
                    onClick = {
                        if (timeSlots.size > 1) {
                            timeSlots = timeSlots - slot
                            errorMessage = null
                        } else {
                            errorMessage = minSlotError
                        }
                    },
                    label = { Text(slot, style = ClinicalMonoSmall) },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Retirer $slot",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        TextButton(
            onClick = {
                machines = ClinicalPresets.roomsAndMachines
                timeSlots = ClinicalPresets.timeSlots.sorted()
                errorMessage = null
            },
            modifier = Modifier
                .align(Alignment.Start)
                .height(48.dp)
                .testTag("config_reset_defaults_button")
        ) {
            Icon(
                imageVector = Icons.Filled.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.config_reset_defaults))
        }
    }
}
