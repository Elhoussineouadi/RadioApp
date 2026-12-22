package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Appointment
import com.example.data.AppointmentInput
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.ClinicalDateUtils
import com.example.data.ClinicalInputValidators
import com.example.data.ClinicalPresets
import com.example.data.Patient
import com.example.data.Treatment
import com.example.ui.theme.ClinicalMonoSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentFormDialog(
    patients: List<Patient>,
    treatments: List<Treatment>,
    existingAppointments: List<Appointment> = emptyList(),
    configuredMachines: List<String> = ClinicalPresets.roomsAndMachines,
    configuredTimeSlots: List<String> = ClinicalPresets.timeSlots,
    initialAppointment: Appointment? = null,
    preselectedPatientId: String? = null,
    initialDateIso: String = ClinicalDateUtils.todayIso(),
    initialMachineOrRoom: String? = null,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (AppointmentInput) -> Unit,
    onSaveSeries: ((List<AppointmentInput>) -> Unit)? = null
) {
    val machines = remember(configuredMachines) {
        configuredMachines.filter { it.isNotBlank() }.ifEmpty { ClinicalPresets.roomsAndMachines }
    }
    val slots = remember(configuredTimeSlots) {
        configuredTimeSlots.filter { ClinicalDateUtils.isValidTimeSlot(it) }.ifEmpty { ClinicalPresets.timeSlots }
    }
    val defaultPatientId = initialAppointment?.patientId
        ?: preselectedPatientId
        ?: patients.firstOrNull()?.id
        ?: ""
    val defaultRoom = initialAppointment?.machineOrRoom?.takeIf { it.isNotBlank() }
        ?: initialMachineOrRoom?.takeIf { it.isNotBlank() }
        ?: machines.firstOrNull()
        ?: AppointmentType.SEANCE.defaultRoom

    var selectedPatientId by remember(initialAppointment, preselectedPatientId) {
        mutableStateOf(defaultPatientId)
    }
    var selectedType by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.resolvedType() ?: AppointmentType.SEANCE)
    }
    var selectedTreatmentId by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.treatmentId ?: "")
    }
    var dateIso by remember(initialAppointment, initialDateIso) {
        mutableStateOf(initialAppointment?.date?.ifBlank { initialDateIso } ?: initialDateIso)
    }
    var timeSlot by remember(initialAppointment, slots) {
        mutableStateOf(initialAppointment?.timeSlot?.ifBlank { slots.firstOrNull() ?: "09:00" } ?: slots.firstOrNull() ?: "09:00")
    }
    var machineOrRoom by remember(initialAppointment, initialMachineOrRoom, machines) {
        mutableStateOf(defaultRoom)
    }
    var status by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.resolvedStatus() ?: AppointmentStatus.PLANIFIE)
    }
    var notes by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.notes ?: "")
    }

    // Batch recurring series options (available only when creating a new SEANCE)
    var enableSeries by remember(initialAppointment) { mutableStateOf(false) }
    var seriesCountText by remember { mutableStateOf("10") }
    var includeSaturday by remember { mutableStateOf(false) }
    var skipConflicts by remember { mutableStateOf(true) }

    var patientMenuExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val patientErrMsg = stringResource(R.string.appointment_error_patient)
    val timeErrMsg = stringResource(R.string.appointment_error_time)
    val roomErrMsg = stringResource(R.string.appointment_error_room)
    val seriesCountErrMsg = stringResource(R.string.appointment_series_error_count)

    val selectedPatient = remember(patients, selectedPatientId) {
        patients.firstOrNull { it.id == selectedPatientId }
    }
    val patientTreatments = remember(treatments, selectedPatientId) {
        treatments.filter { it.patientId == selectedPatientId }
    }
    val canUseSeries = initialAppointment == null && selectedType == AppointmentType.SEANCE && onSaveSeries != null

    val occupiedDatesForSlot = remember(existingAppointments, machineOrRoom, timeSlot) {
        val cleanRoom = ClinicalInputValidators.collapseSpaces(machineOrRoom).lowercase()
        val cleanTime = timeSlot.trim()
        existingAppointments
            .filter {
                it.resolvedStatus() != AppointmentStatus.ANNULE &&
                    it.machineOrRoom.trim().lowercase() == cleanRoom &&
                    it.timeSlot.trim() == cleanTime
            }
            .map { it.date }
            .toSet()
    }

    val parsedSeriesCount = seriesCountText.toIntOrNull()?.coerceIn(1, 50)
    val previewSeriesDates = remember(canUseSeries, enableSeries, dateIso, parsedSeriesCount, includeSaturday, skipConflicts, occupiedDatesForSlot) {
        if (!canUseSeries || !enableSeries || parsedSeriesCount == null) emptyList()
        else ClinicalDateUtils.buildSeriesDates(
            startIso = dateIso,
            count = parsedSeriesCount,
            includeSaturday = includeSaturday,
            skipDates = if (skipConflicts) occupiedDatesForSlot else emptySet()
        )
    }
    val previewConflictCount = remember(previewSeriesDates, occupiedDatesForSlot) {
        previewSeriesDates.count { it in occupiedDatesForSlot }
    }

    if (showDatePicker) {
        ClinicalDatePickerDialog(
            initialIsoDate = dateIso,
            onDateSelected = {
                dateIso = it
                showDatePicker = false
                validationError = null
            },
            onDismiss = { showDatePicker = false }
        )
    }

    ClinicalFormDialogShell(
        title = if (initialAppointment == null) {
            stringResource(R.string.appointment_form_new_title)
        } else {
            stringResource(R.string.appointment_form_edit_title)
        },
        isSaving = isSaving,
        validationError = validationError,
        saveButtonTag = "save_appointment_button",
        maxWidth = 580.dp,
        onDismiss = onDismiss,
        onSaveClick = {
            val cleanTime = timeSlot.trim()
            val cleanRoom = ClinicalInputValidators.collapseSpaces(machineOrRoom)
            val cleanNotes = ClinicalInputValidators.stripControlChars(notes).trim()
            val rawCount = seriesCountText.toIntOrNull()
            when {
                selectedPatientId.isBlank() || selectedPatient == null -> validationError = patientErrMsg
                !ClinicalDateUtils.isValidTimeSlot(cleanTime) -> validationError = timeErrMsg
                !ClinicalInputValidators.isValidRoomName(cleanRoom) -> validationError = roomErrMsg
                !ClinicalDateUtils.isValidIsoDate(dateIso) -> validationError = "Date invalide."
                canUseSeries && enableSeries && (rawCount == null || rawCount !in 1..50) ->
                    validationError = seriesCountErrMsg
                else -> {
                    val validTreatmentId = if (selectedType == AppointmentType.SEANCE &&
                        patientTreatments.any { it.id == selectedTreatmentId }
                    ) {
                        selectedTreatmentId
                    } else {
                        ""
                    }
                    if (canUseSeries && enableSeries && rawCount != null && onSaveSeries != null) {
                        val dates = ClinicalDateUtils.buildSeriesDates(
                            startIso = dateIso,
                            count = rawCount,
                            includeSaturday = includeSaturday,
                            skipDates = if (skipConflicts) occupiedDatesForSlot else emptySet()
                        )
                        val seriesInputs = dates.map { iso ->
                            AppointmentInput(
                                patientId = selectedPatientId,
                                treatmentId = validTreatmentId,
                                date = iso,
                                timeSlot = cleanTime,
                                type = selectedType,
                                machineOrRoom = cleanRoom,
                                status = status,
                                notes = cleanNotes
                            )
                        }
                        onSaveSeries(seriesInputs)
                    } else {
                        onSave(
                            AppointmentInput(
                                patientId = selectedPatientId,
                                treatmentId = validTreatmentId,
                                date = dateIso,
                                timeSlot = cleanTime,
                                type = selectedType,
                                machineOrRoom = cleanRoom,
                                status = status,
                                notes = cleanNotes
                            )
                        )
                    }
                }
            }
        }
    ) {
        ExposedDropdownMenuBox(
            expanded = patientMenuExpanded,
            onExpandedChange = {
                if (initialAppointment == null && preselectedPatientId == null && patients.isNotEmpty()) {
                    patientMenuExpanded = !patientMenuExpanded
                }
            }
        ) {
            OutlinedTextField(
                value = selectedPatient?.let {
                    buildString {
                        append(it.fullName())
                        if (it.dossierNumber.isNotBlank()) append(" (${it.dossierNumber})")
                    }
                } ?: "",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.appointment_field_patient)) },
                trailingIcon = {
                    if (initialAppointment == null && preselectedPatientId == null) {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = patientMenuExpanded)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .testTag("appointment_patient_selector")
            )
            ExposedDropdownMenu(
                expanded = patientMenuExpanded,
                onDismissRequest = { patientMenuExpanded = false }
            ) {
                patients.forEach { pat ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = buildString {
                                    append(pat.fullName())
                                    if (pat.origine.isNotBlank()) append(" • ${pat.origine}")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        onClick = {
                            selectedPatientId = pat.id
                            val preferred = treatments.firstOrNull {
                                it.patientId == pat.id && !it.completedStatus()
                            }
                            selectedTreatmentId = preferred?.id ?: ""
                            if (preferred != null) {
                                val remaining = (preferred.fractionsPlanned - preferred.fractionsCompleted).toInt()
                                if (remaining in 1..50) seriesCountText = remaining.toString()
                            }
                            patientMenuExpanded = false
                            validationError = null
                        }
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.appointment_field_type),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PresetChipRow(
                items = AppointmentType.entries,
                isSelected = { selectedType == it },
                labelFor = { it.label },
                onSelect = { newType ->
                    selectedType = newType
                    if (initialAppointment == null) {
                        machineOrRoom = machines.firstOrNull {
                            it.equals(newType.defaultRoom, ignoreCase = true)
                        } ?: newType.defaultRoom
                    }
                    if (newType == AppointmentType.SEANCE && selectedTreatmentId.isBlank()) {
                        val preferred = patientTreatments.firstOrNull { !it.completedStatus() }
                            ?: patientTreatments.firstOrNull()
                        selectedTreatmentId = preferred?.id ?: ""
                        if (preferred != null) {
                            val remaining = (preferred.fractionsPlanned - preferred.fractionsCompleted).toInt()
                            if (remaining in 1..50) seriesCountText = remaining.toString()
                        }
                    } else if (newType != AppointmentType.SEANCE) {
                        enableSeries = false
                    }
                }
            )
        }

        if (selectedType == AppointmentType.SEANCE && patientTreatments.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.appointment_field_treatment),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PresetChipRow(
                    items = listOf<Treatment?>(null) + patientTreatments,
                    isSelected = { (it?.id ?: "") == selectedTreatmentId },
                    labelFor = { tr ->
                        if (tr == null) "Non liée"
                        else "${tr.localisation} (${tr.fractionsCompleted}/${tr.fractionsPlanned})"
                    },
                    onSelect = { tr ->
                        selectedTreatmentId = tr?.id ?: ""
                        if (tr != null) {
                            val remaining = (tr.fractionsPlanned - tr.fractionsCompleted).toInt()
                            if (remaining in 1..50) seriesCountText = remaining.toString()
                        }
                    }
                )
            }
        }

        DateFieldButton(
            label = if (canUseSeries && enableSeries) "Date de début de la série *"
            else stringResource(R.string.appointment_field_date),
            value = ClinicalDateUtils.formatDayHeader(dateIso),
            onClick = { showDatePicker = true },
            onClear = null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_date_button")
        )

        OutlinedTextField(
            value = timeSlot,
            onValueChange = {
                timeSlot = ClinicalInputValidators.filterTimeSlot(it)
                validationError = null
            },
            label = { Text(stringResource(R.string.appointment_field_time)) },
            placeholder = { Text("09:00") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_time_input")
        )
        PresetChipRow(
            items = slots,
            isSelected = { timeSlot == it },
            labelFor = { it },
            onSelect = { timeSlot = it; validationError = null }
        )

        OutlinedTextField(
            value = machineOrRoom,
            onValueChange = {
                machineOrRoom = ClinicalInputValidators.filterRoomName(it, ClinicalInputValidators.MAX_ROOM_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.appointment_field_room)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_room_input")
        )
        PresetChipRow(
            items = machines,
            isSelected = { machineOrRoom.equals(it, ignoreCase = true) },
            labelFor = { it },
            onSelect = { machineOrRoom = it; validationError = null }
        )

        if (canUseSeries) {
            Surface(
                color = if (enableSeries) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(
                    1.dp,
                    if (enableSeries) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EventRepeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.appointment_series_toggle),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Switch(
                            checked = enableSeries,
                            onCheckedChange = {
                                enableSeries = it
                                validationError = null
                            },
                            modifier = Modifier.testTag("appointment_series_switch")
                        )
                    }

                    if (enableSeries) {
                        OutlinedTextField(
                            value = seriesCountText,
                            onValueChange = {
                                seriesCountText = ClinicalInputValidators.filterDigitsOnly(it, 2)
                                validationError = null
                            },
                            label = { Text(stringResource(R.string.appointment_series_count_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("appointment_series_count_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !includeSaturday,
                                onClick = { includeSaturday = false },
                                label = { Text(stringResource(R.string.appointment_series_mon_fri)) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("series_mon_fri_chip")
                            )
                            FilterChip(
                                selected = includeSaturday,
                                onClick = { includeSaturday = true },
                                label = { Text(stringResource(R.string.appointment_series_mon_sat)) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("series_mon_sat_chip")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.appointment_series_skip_conflicts),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = skipConflicts,
                                onCheckedChange = { skipConflicts = it },
                                modifier = Modifier.testTag("series_skip_conflicts_switch")
                            )
                        }

                        if (previewSeriesDates.isNotEmpty()) {
                            Surface(
                                color = if (previewConflictCount > 0) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    if (previewConflictCount > 0) {
                                        Icon(
                                            imageVector = Icons.Filled.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = "${previewSeriesDates.size} séances : " +
                                            "${ClinicalDateUtils.formatShortDate(previewSeriesDates.first())} → " +
                                            "${ClinicalDateUtils.formatShortDate(previewSeriesDates.last())}" +
                                            if (previewConflictCount > 0) " • $previewConflictCount conflit(s)"
                                            else " • aucun conflit",
                                        style = ClinicalMonoSmall,
                                        color = if (previewConflictCount > 0) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.appointment_field_status),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PresetChipRow(
                items = AppointmentStatus.entries,
                isSelected = { status == it },
                labelFor = { it.label },
                onSelect = { status = it }
            )
        }

        OutlinedTextField(
            value = notes,
            onValueChange = {
                notes = ClinicalInputValidators.stripControlChars(it, ClinicalInputValidators.MAX_NOTES_LENGTH)
            },
            label = { Text(stringResource(R.string.appointment_field_notes)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_notes_input")
        )
    }
}
