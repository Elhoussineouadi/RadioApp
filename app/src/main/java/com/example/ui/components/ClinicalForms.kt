package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.CareStage
import com.example.data.ClinicalDateUtils
import com.example.data.ClinicalInputValidators
import com.example.data.ClinicalPresets
import com.example.data.Patient
import com.example.data.PatientInput
import com.example.data.Treatment
import com.example.data.TreatmentInput
import com.example.ui.theme.ClinicalMonoMedium
import kotlin.math.abs

@Composable
internal fun ClinicalFormDialogShell(
    title: String,
    isSaving: Boolean,
    validationError: String?,
    saveButtonTag: String,
    maxWidth: Dp = 560.dp,
    onDismiss: () -> Unit,
    onSaveClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = maxWidth)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (validationError != null) {
                        ClinicalErrorBanner(message = validationError)
                    }
                    content()
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSaving
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onSaveClick,
                        enabled = !isSaving,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag(saveButtonTag)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> PresetChipRow(
    items: List<T>,
    isSelected: (T) -> Boolean,
    labelFor: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            FilterChip(
                selected = isSelected(item),
                onClick = { onSelect(item) },
                label = { Text(labelFor(item), style = MaterialTheme.typography.labelMedium) }
            )
        }
    }
}

@Composable
fun PatientFormDialog(
    initialPatient: Patient? = null,
    existingPatients: List<Patient> = emptyList(),
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (PatientInput) -> Unit
) {
    var nom by remember(initialPatient) { mutableStateOf(initialPatient?.nom ?: "") }
    var prenom by remember(initialPatient) { mutableStateOf(initialPatient?.prenom ?: "") }
    var origine by remember(initialPatient) { mutableStateOf(initialPatient?.origine ?: "") }
    var phone by remember(initialPatient) {
        mutableStateOf(ClinicalInputValidators.filterDigitsOnly(initialPatient?.phone ?: ""))
    }
    var secondaryPhone by remember(initialPatient) {
        mutableStateOf(ClinicalInputValidators.filterDigitsOnly(initialPatient?.secondaryPhone ?: ""))
    }
    var showSecondaryPhone by remember(initialPatient) {
        mutableStateOf(!initialPatient?.secondaryPhone.isNullOrBlank())
    }
    var careStage by remember(initialPatient) {
        mutableStateOf(initialPatient?.resolvedCareStage() ?: CareStage.EN_ATTENTE)
    }
    var dossierNumber by remember(initialPatient) {
        mutableStateOf(ClinicalInputValidators.filterDossierCode(initialPatient?.dossierNumber ?: ""))
    }
    var notes by remember(initialPatient) { mutableStateOf(initialPatient?.notes ?: "") }
    var confirmDuplicateName by remember(initialPatient) { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val nomErrMsg = stringResource(R.string.patient_error_nom_required)
    val prenomErrMsg = stringResource(R.string.patient_error_prenom_required)
    val origineErrMsg = stringResource(R.string.patient_error_origine_alpha)
    val phoneErrMsg = stringResource(R.string.patient_error_phone_invalid)
    val secondaryPhoneErrMsg = stringResource(R.string.patient_error_phone_secondary_invalid)
    val duplicatePhoneErrMsg = stringResource(R.string.patient_error_phone_duplicate)
    val dossierErrMsg = stringResource(R.string.patient_error_dossier_invalid)
    val dupDossierPrefix = stringResource(R.string.patient_duplicate_dossier_error)
    val dupNamePrefix = stringResource(R.string.patient_duplicate_name_warning)

    val otherPatients = remember(existingPatients, initialPatient?.id) {
        existingPatients.filter { it.id != initialPatient?.id }
    }
    val cleanNomPreview = remember(nom) { ClinicalInputValidators.collapseSpaces(nom) }
    val cleanPrenomPreview = remember(prenom) { ClinicalInputValidators.collapseSpaces(prenom) }
    val cleanDossierPreview = remember(dossierNumber) { ClinicalInputValidators.filterDossierCode(dossierNumber) }

    val duplicateDossierMatch = remember(otherPatients, cleanDossierPreview) {
        if (cleanDossierPreview.isBlank()) null
        else otherPatients.firstOrNull {
            it.dossierNumber.trim().equals(cleanDossierPreview, ignoreCase = true)
        }
    }
    val duplicateNameMatch = remember(otherPatients, cleanNomPreview, cleanPrenomPreview) {
        if (cleanNomPreview.isBlank() || cleanPrenomPreview.isBlank()) null
        else otherPatients.firstOrNull {
            ClinicalInputValidators.collapseSpaces(it.nom).equals(cleanNomPreview, ignoreCase = true) &&
                ClinicalInputValidators.collapseSpaces(it.prenom).equals(cleanPrenomPreview, ignoreCase = true)
        }
    }

    val nomError = nom.isNotEmpty() && !ClinicalInputValidators.isValidPersonName(cleanNomPreview)
    val prenomError = prenom.isNotEmpty() && !ClinicalInputValidators.isValidPersonName(cleanPrenomPreview)
    val phoneError = phone.isNotEmpty() && !ClinicalInputValidators.isValidOptionalPhone(phone)
    val secondaryPhoneError = secondaryPhone.isNotEmpty() && !ClinicalInputValidators.isValidOptionalPhone(secondaryPhone)

    ClinicalFormDialogShell(
        title = if (initialPatient == null) {
            stringResource(R.string.patient_form_new_title)
        } else {
            stringResource(R.string.patient_form_edit_title)
        },
        isSaving = isSaving,
        validationError = validationError,
        saveButtonTag = "save_patient_button",
        maxWidth = 540.dp,
        onDismiss = onDismiss,
        onSaveClick = {
            val cleanNom = ClinicalInputValidators.collapseSpaces(nom)
            val cleanPrenom = ClinicalInputValidators.collapseSpaces(prenom)
            val cleanOrigine = ClinicalInputValidators.collapseSpaces(origine)
            val cleanPhone = ClinicalInputValidators.filterDigitsOnly(phone)
            val cleanSecondaryPhone = if (showSecondaryPhone) {
                ClinicalInputValidators.filterDigitsOnly(secondaryPhone)
            } else {
                ""
            }
            val cleanDossier = ClinicalInputValidators.filterDossierCode(dossierNumber)
            val cleanNotes = ClinicalInputValidators.stripControlChars(notes).trim()

            when {
                !ClinicalInputValidators.isValidPersonName(cleanNom) -> validationError = nomErrMsg
                !ClinicalInputValidators.isValidPersonName(cleanPrenom) -> validationError = prenomErrMsg
                !ClinicalInputValidators.isValidOptionalOrigin(cleanOrigine) -> validationError = origineErrMsg
                !ClinicalInputValidators.isValidOptionalPhone(cleanPhone) -> validationError = phoneErrMsg
                !ClinicalInputValidators.isValidOptionalPhone(cleanSecondaryPhone) -> validationError = secondaryPhoneErrMsg
                cleanPhone.isNotEmpty() && cleanSecondaryPhone.isNotEmpty() && cleanPhone == cleanSecondaryPhone ->
                    validationError = duplicatePhoneErrMsg
                !ClinicalInputValidators.isValidOptionalDossier(cleanDossier) -> validationError = dossierErrMsg
                duplicateDossierMatch != null ->
                    validationError = "$dupDossierPrefix ${duplicateDossierMatch.fullName()} (${duplicateDossierMatch.dossierNumber})."
                duplicateNameMatch != null && !confirmDuplicateName ->
                    validationError = "$dupNamePrefix ${duplicateNameMatch.fullName()}. Cochez la confirmation pour continuer."
                else -> onSave(
                    PatientInput(
                        nom = cleanNom,
                        prenom = cleanPrenom,
                        origine = cleanOrigine,
                        dossierNumber = cleanDossier,
                        phone = cleanPhone,
                        secondaryPhone = cleanSecondaryPhone,
                        careStage = careStage,
                        notes = cleanNotes
                    )
                )
            }
        }
    ) {
        OutlinedTextField(
            value = nom,
            onValueChange = {
                nom = ClinicalInputValidators.filterAlphaSpace(it, ClinicalInputValidators.MAX_NAME_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.patient_field_nom)) },
            supportingText = { Text(stringResource(R.string.patient_hint_alpha_only)) },
            isError = nomError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Text
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_nom_input")
        )

        OutlinedTextField(
            value = prenom,
            onValueChange = {
                prenom = ClinicalInputValidators.filterAlphaSpace(it, ClinicalInputValidators.MAX_NAME_LENGTH)
                confirmDuplicateName = false
                validationError = null
            },
            label = { Text(stringResource(R.string.patient_field_prenom)) },
            supportingText = { Text(stringResource(R.string.patient_hint_alpha_only)) },
            isError = prenomError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                keyboardType = KeyboardType.Text
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_prenom_input")
        )

        if (duplicateNameMatch != null) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("duplicate_name_warning_banner")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = buildString {
                                append("$dupNamePrefix ${duplicateNameMatch.fullName()}")
                                if (duplicateNameMatch.dossierNumber.isNotBlank()) {
                                    append(" (${duplicateNameMatch.dossierNumber})")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                confirmDuplicateName = !confirmDuplicateName
                                validationError = null
                            }
                    ) {
                        Checkbox(
                            checked = confirmDuplicateName,
                            onCheckedChange = {
                                confirmDuplicateName = it
                                validationError = null
                            },
                            modifier = Modifier.testTag("confirm_duplicate_name_checkbox")
                        )
                        Text(
                            text = stringResource(R.string.patient_duplicate_confirm_checkbox),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = phone,
            onValueChange = {
                phone = ClinicalInputValidators.filterDigitsOnly(it, ClinicalInputValidators.MAX_PHONE_DIGITS)
                validationError = null
            },
            label = { Text(stringResource(R.string.patient_field_phone)) },
            placeholder = { Text("Ex. 0612345678") },
            supportingText = { Text(stringResource(R.string.patient_hint_digits_only)) },
            isError = phoneError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_phone_input")
        )

        if (!showSecondaryPhone) {
            TextButton(
                onClick = { showSecondaryPhone = true },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("add_secondary_phone_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.patient_add_secondary_phone))
            }
        } else {
            OutlinedTextField(
                value = secondaryPhone,
                onValueChange = {
                    secondaryPhone = ClinicalInputValidators.filterDigitsOnly(it, ClinicalInputValidators.MAX_PHONE_DIGITS)
                    validationError = null
                },
                label = { Text(stringResource(R.string.patient_field_phone_secondary)) },
                placeholder = { Text("Ex. 0522123456") },
                supportingText = { Text(stringResource(R.string.patient_hint_digits_only)) },
                isError = secondaryPhoneError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            secondaryPhone = ""
                            showSecondaryPhone = false
                            validationError = null
                        },
                        modifier = Modifier.testTag("remove_secondary_phone_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.patient_remove_secondary_phone),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("patient_secondary_phone_input")
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.patient_field_care_stage),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PresetChipRow(
                items = CareStage.entries,
                isSelected = { careStage == it },
                labelFor = { it.label },
                onSelect = { careStage = it }
            )
        }

        OutlinedTextField(
            value = origine,
            onValueChange = {
                origine = ClinicalInputValidators.filterAlphaSpace(it, ClinicalInputValidators.MAX_ORIGINE_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.patient_field_origine)) },
            placeholder = { Text("Ex. Casablanca, Rabat, Fès…") },
            supportingText = { Text(stringResource(R.string.patient_hint_alpha_only)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_origine_input")
        )

        OutlinedTextField(
            value = dossierNumber,
            onValueChange = {
                dossierNumber = ClinicalInputValidators.filterDossierCode(it, ClinicalInputValidators.MAX_DOSSIER_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.patient_field_dossier)) },
            placeholder = { Text("Ex. RT-2026-0142") },
            isError = duplicateDossierMatch != null,
            supportingText = {
                Text(
                    if (duplicateDossierMatch != null) {
                        "$dupDossierPrefix ${duplicateDossierMatch.fullName()}"
                    } else {
                        stringResource(R.string.patient_hint_dossier)
                    }
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_dossier_input")
        )

        OutlinedTextField(
            value = notes,
            onValueChange = {
                notes = ClinicalInputValidators.stripControlChars(it, ClinicalInputValidators.MAX_NOTES_LENGTH)
            },
            label = { Text(stringResource(R.string.patient_field_notes)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_notes_input")
        )
    }
}

@Composable
fun TreatmentFormDialog(
    initialTreatment: Treatment? = null,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (TreatmentInput) -> Unit
) {
    var localisation by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.localisation ?: "")
    }
    var technique by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.technique ?: "VMAT")
    }
    var doseText by remember(initialTreatment) {
        mutableStateOf(
            if (initialTreatment != null) ClinicalDateUtils.formatGyNumber(initialTreatment.doseTotalGy)
            else "50"
        )
    }
    var plannedText by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.fractionsPlanned?.toString() ?: "25")
    }
    var completedText by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.fractionsCompleted?.toString() ?: "0")
    }
    var startDate by remember(initialTreatment) {
        mutableStateOf(
            initialTreatment?.startDate?.ifBlank { ClinicalDateUtils.todayIso() }
                ?: ClinicalDateUtils.todayIso()
        )
    }
    var endDate by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.endDate ?: "")
    }
    var notes by remember(initialTreatment) {
        mutableStateOf(initialTreatment?.notes ?: "")
    }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val locErrMsg = stringResource(R.string.treatment_error_localisation)
    val techErrMsg = stringResource(R.string.treatment_error_technique)
    val doseErrMsg = stringResource(R.string.treatment_error_dose)
    val plannedErrMsg = stringResource(R.string.treatment_error_fractions_planned)
    val completedErrMsg = stringResource(R.string.treatment_error_fractions_completed)
    val startErrMsg = stringResource(R.string.treatment_error_start_date)

    val parsedDose = doseText.replace(",", ".").toDoubleOrNull()
    val parsedPlanned = plannedText.toLongOrNull()
    val parsedCompleted = completedText.toLongOrNull()

    if (showStartDatePicker) {
        ClinicalDatePickerDialog(
            initialIsoDate = startDate,
            onDateSelected = {
                startDate = it
                showStartDatePicker = false
                validationError = null
            },
            onDismiss = { showStartDatePicker = false }
        )
    }

    if (showEndDatePicker) {
        ClinicalDatePickerDialog(
            initialIsoDate = endDate.ifBlank { startDate },
            onDateSelected = {
                endDate = it
                showEndDatePicker = false
            },
            onDismiss = { showEndDatePicker = false }
        )
    }

    ClinicalFormDialogShell(
        title = if (initialTreatment == null) {
            stringResource(R.string.treatment_form_new_title)
        } else {
            stringResource(R.string.treatment_form_edit_title)
        },
        isSaving = isSaving,
        validationError = validationError,
        saveButtonTag = "save_treatment_button",
        maxWidth = 580.dp,
        onDismiss = onDismiss,
        onSaveClick = {
            val cleanLoc = ClinicalInputValidators.collapseSpaces(localisation)
            val cleanTech = ClinicalInputValidators.collapseSpaces(technique)
            val dose = doseText.replace(",", ".").toDoubleOrNull()
            val planned = plannedText.toLongOrNull()
            val completed = completedText.toLongOrNull()
            when {
                !ClinicalInputValidators.isValidLocalisation(cleanLoc) -> validationError = locErrMsg
                !ClinicalInputValidators.isValidTechnique(cleanTech) -> validationError = techErrMsg
                dose == null || dose <= 0.0 || dose > 200.0 -> validationError = doseErrMsg
                planned == null || planned !in 1L..100L -> validationError = plannedErrMsg
                completed == null || completed !in 0L..planned -> validationError = completedErrMsg
                !ClinicalDateUtils.isValidIsoDate(startDate) -> validationError = startErrMsg
                else -> {
                    val initialSessions = initialTreatment?.sessionDates
                        ?: if (completed > 0L) listOf(startDate) else emptyList()
                    onSave(
                        TreatmentInput(
                            localisation = cleanLoc,
                            technique = cleanTech,
                            doseTotalGy = dose,
                            fractionsCompleted = completed,
                            fractionsPlanned = planned,
                            startDate = startDate,
                            endDate = endDate,
                            sessionDates = initialSessions,
                            notes = ClinicalInputValidators.stripControlChars(notes).trim()
                        )
                    )
                }
            }
        }
    ) {
        OutlinedTextField(
            value = localisation,
            onValueChange = {
                localisation = ClinicalInputValidators.filterLocalisation(it, ClinicalInputValidators.MAX_LOCALISATION_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.treatment_field_localisation)) },
            placeholder = { Text("Ex. Sein gauche, Prostate, Cavum…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("treatment_localisation_input")
        )
        PresetChipRow(
            items = ClinicalPresets.localisations,
            isSelected = { localisation.equals(it, ignoreCase = true) },
            labelFor = { it },
            onSelect = { localisation = it; validationError = null }
        )

        OutlinedTextField(
            value = technique,
            onValueChange = {
                technique = ClinicalInputValidators.filterTechnique(it, ClinicalInputValidators.MAX_TECHNIQUE_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.treatment_field_technique)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("treatment_technique_input")
        )
        PresetChipRow(
            items = ClinicalPresets.techniques,
            isSelected = { technique.equals(it, ignoreCase = true) },
            labelFor = { it },
            onSelect = { technique = it; validationError = null }
        )

        OutlinedTextField(
            value = doseText,
            onValueChange = {
                doseText = ClinicalInputValidators.filterDecimalNumber(it, ClinicalInputValidators.MAX_DOSE_LENGTH)
                validationError = null
            },
            label = { Text(stringResource(R.string.treatment_field_dose_total)) },
            singleLine = true,
            suffix = { Text("Gy") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("treatment_dose_input")
        )
        PresetChipRow(
            items = ClinicalPresets.dosePresetsGy,
            isSelected = { parsedDose != null && abs(parsedDose - it) < 0.01 },
            labelFor = { "${ClinicalDateUtils.formatGyNumber(it)} Gy" },
            onSelect = { doseText = ClinicalDateUtils.formatGyNumber(it); validationError = null }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = completedText,
                onValueChange = {
                    if (it.all { ch -> ch.isDigit() } && it.length <= 3) {
                        completedText = it
                        validationError = null
                    }
                },
                label = { Text("Séances faites *") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("treatment_fractions_completed_input")
            )
            OutlinedTextField(
                value = plannedText,
                onValueChange = {
                    if (it.all { ch -> ch.isDigit() } && it.length <= 3) {
                        plannedText = it
                        validationError = null
                    }
                },
                label = { Text("Total séances *") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("treatment_fractions_planned_input")
            )
        }
        PresetChipRow(
            items = ClinicalPresets.fractionPresets,
            isSelected = { parsedPlanned == it },
            labelFor = { "$it fr" },
            onSelect = { plannedText = it.toString(); validationError = null }
        )

        if (parsedDose != null && parsedDose > 0.0 && parsedPlanned != null && parsedPlanned >= 1L) {
            val dosePerFr = parsedDose / parsedPlanned.toDouble()
            val done = (parsedCompleted ?: 0L).coerceIn(0L, parsedPlanned)
            val delivered = parsedDose * done.toDouble() / parsedPlanned.toDouble()
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.treatment_dose_per_fraction),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "${ClinicalDateUtils.formatGyNumber(dosePerFr)} Gy / fr",
                            style = ClinicalMonoMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.treatment_dose_delivered),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = ClinicalDateUtils.formatGy(delivered),
                            style = ClinicalMonoMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DateFieldButton(
                label = stringResource(R.string.treatment_field_start_date),
                value = ClinicalDateUtils.formatDisplayDate(startDate),
                onClick = { showStartDatePicker = true },
                onClear = null,
                modifier = Modifier
                    .weight(1f)
                    .testTag("treatment_start_date_button")
            )
            DateFieldButton(
                label = stringResource(R.string.treatment_field_end_date),
                value = if (endDate.isNotBlank()) ClinicalDateUtils.formatDisplayDate(endDate) else "Optionnelle",
                onClick = { showEndDatePicker = true },
                onClear = if (endDate.isNotBlank()) ({ endDate = "" }) else null,
                modifier = Modifier
                    .weight(1f)
                    .testTag("treatment_end_date_button")
            )
        }

        OutlinedTextField(
            value = notes,
            onValueChange = {
                notes = ClinicalInputValidators.stripControlChars(it, ClinicalInputValidators.MAX_NOTES_LENGTH)
            },
            label = { Text(stringResource(R.string.treatment_field_notes)) },
            placeholder = { Text("Ex. 6 MV, bolus 5 mm, contrôle CBCT…") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("treatment_notes_input")
        )
    }
}

@Composable
internal fun DateFieldButton(
    label: String,
    value: String,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = if (onClear != null) 2.dp else 10.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarToday,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = value,
                        style = ClinicalMonoMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
            if (onClear != null) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = stringResource(R.string.action_clear_date),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
