package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Appointment
import com.example.data.AppointmentInput
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.ClinicalDateUtils
import com.example.data.ClinicalPresets
import com.example.data.Patient
import com.example.data.Treatment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentFormDialog(
    patients: List<Patient>,
    treatments: List<Treatment>,
    initialAppointment: Appointment? = null,
    preselectedPatientId: String? = null,
    initialDateIso: String = ClinicalDateUtils.todayIso(),
    initialMachineOrRoom: String? = null,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (AppointmentInput) -> Unit
) {
    val defaultPatientId = initialAppointment?.patientId
        ?: preselectedPatientId
        ?: patients.firstOrNull()?.id
        ?: ""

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
    var timeSlot by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.timeSlot?.ifBlank { "09:00" } ?: "09:00")
    }
    var machineOrRoom by remember(initialAppointment, initialMachineOrRoom) {
        mutableStateOf(
            initialAppointment?.machineOrRoom?.ifBlank { selectedType.defaultRoom }
                ?: initialMachineOrRoom?.takeIf { it.isNotBlank() }
                ?: selectedType.defaultRoom
        )
    }
    var status by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.resolvedStatus() ?: AppointmentStatus.PLANIFIE)
    }
    var notes by remember(initialAppointment) {
        mutableStateOf(initialAppointment?.notes ?: "")
    }

    var patientMenuExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val patientErrMsg = stringResource(R.string.appointment_error_patient)
    val timeErrMsg = stringResource(R.string.appointment_error_time)
    val roomErrMsg = stringResource(R.string.appointment_error_room)

    val selectedPatient = remember(patients, selectedPatientId) {
        patients.firstOrNull { it.id == selectedPatientId }
    }
    val patientTreatments = remember(treatments, selectedPatientId) {
        treatments.filter { it.patientId == selectedPatientId }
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
            val cleanRoom = machineOrRoom.trim()
            when {
                selectedPatientId.isBlank() || selectedPatient == null -> validationError = patientErrMsg
                !ClinicalDateUtils.isValidTimeSlot(cleanTime) -> validationError = timeErrMsg
                cleanRoom.isEmpty() || cleanRoom.length > 80 -> validationError = roomErrMsg
                !ClinicalDateUtils.isValidIsoDate(dateIso) -> validationError = "Date invalide."
                else -> {
                    val validTreatmentId = if (selectedType == AppointmentType.SEANCE &&
                        patientTreatments.any { it.id == selectedTreatmentId }
                    ) {
                        selectedTreatmentId
                    } else {
                        ""
                    }
                    onSave(
                        AppointmentInput(
                            patientId = selectedPatientId,
                            treatmentId = validTreatmentId,
                            date = dateIso,
                            timeSlot = cleanTime,
                            type = selectedType,
                            machineOrRoom = cleanRoom,
                            status = status,
                            notes = notes.trim()
                        )
                    )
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
                            selectedTreatmentId = treatments.firstOrNull {
                                it.patientId == pat.id && !it.completedStatus()
                            }?.id ?: ""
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
                        machineOrRoom = newType.defaultRoom
                    }
                    if (newType == AppointmentType.SEANCE && selectedTreatmentId.isBlank()) {
                        selectedTreatmentId = patientTreatments.firstOrNull { !it.completedStatus() }?.id
                            ?: patientTreatments.firstOrNull()?.id
                            ?: ""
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
                    onSelect = { selectedTreatmentId = it?.id ?: "" }
                )
            }
        }

        DateFieldButton(
            label = stringResource(R.string.appointment_field_date),
            value = ClinicalDateUtils.formatDayHeader(dateIso),
            onClick = { showDatePicker = true },
            onClear = null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_date_button")
        )

        OutlinedTextField(
            value = timeSlot,
            onValueChange = { if (it.length <= 5) timeSlot = it; validationError = null },
            label = { Text(stringResource(R.string.appointment_field_time)) },
            placeholder = { Text("09:00") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_time_input")
        )
        PresetChipRow(
            items = ClinicalPresets.timeSlots,
            isSelected = { timeSlot == it },
            labelFor = { it },
            onSelect = { timeSlot = it; validationError = null }
        )

        OutlinedTextField(
            value = machineOrRoom,
            onValueChange = { if (it.length <= 80) machineOrRoom = it; validationError = null },
            label = { Text(stringResource(R.string.appointment_field_room)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_room_input")
        )
        PresetChipRow(
            items = ClinicalPresets.roomsAndMachines,
            isSelected = { machineOrRoom.equals(it, ignoreCase = true) },
            labelFor = { it },
            onSelect = { machineOrRoom = it; validationError = null }
        )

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
            onValueChange = { if (it.length <= 500) notes = it },
            label = { Text(stringResource(R.string.appointment_field_notes)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appointment_notes_input")
        )
    }
}
