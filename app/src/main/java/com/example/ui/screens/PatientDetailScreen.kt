package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Appointment
import com.example.data.AppointmentStatus
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.PatientWithTreatments
import com.example.data.TeamRole
import com.example.data.Treatment
import com.example.export.ClinicalReportFormatter
import com.example.export.ClinicalReportPdfGenerator
import com.example.ui.components.CareStageBadge
import com.example.ui.components.ClinicalDatePickerDialog
import com.example.ui.components.ClinicalHeroSurface
import com.example.ui.components.CompactKpiTile
import com.example.ui.components.DestructiveConfirmDialog
import com.example.ui.components.DoseArcGauge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExportReportSheet
import com.example.ui.components.FractionProgressBar
import com.example.ui.components.PatientMonogramAvatar
import com.example.ui.components.StatusPill
import com.example.ui.components.TechniqueBadge
import com.example.ui.components.dialPatientPhone
import com.example.ui.theme.ClinicalMonoMedium
import com.example.ui.theme.ClinicalMonoSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PatientDetailScreen(
    entry: PatientWithTreatments,
    onBack: () -> Unit,
    onEditPatient: (Patient) -> Unit,
    onDeletePatient: (Patient, List<String>, List<String>) -> Unit,
    onAddTreatment: () -> Unit,
    onEditTreatment: (Treatment) -> Unit,
    onDeleteTreatment: (Treatment) -> Unit,
    onLogSessionToday: (Treatment) -> Unit,
    onLogSessionWithDate: (Treatment, String) -> Unit,
    onDecrementSession: (Treatment) -> Unit,
    onRemoveSessionDate: (Treatment, Int) -> Unit,
    onScheduleAppointment: () -> Unit,
    onEditAppointment: (Appointment) -> Unit,
    onUpdateAppointmentStatus: (Appointment, AppointmentStatus, Treatment?) -> Unit,
    onDeleteAppointment: (Appointment) -> Unit,
    currentRole: TeamRole = TeamRole.ADMIN
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var showDeletePatientConfirm by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var treatmentPendingDelete by remember { mutableStateOf<Treatment?>(null) }
    var appointmentPendingDelete by remember { mutableStateOf<Appointment?>(null) }
    var treatmentForDateLog by remember { mutableStateOf<Treatment?>(null) }

    val patient = entry.patient
    val treatmentMap = remember(entry.treatments) { entry.treatments.associateBy { it.id } }
    val sortedAppointments = remember(entry.appointments) {
        entry.appointments.sortedWith(compareByDescending<Appointment> { it.date }.thenByDescending { it.timeSlot })
    }

    if (showExportSheet) {
        val formattedSummary = remember(entry) { ClinicalReportFormatter.formatPatientText(entry) }
        ExportReportSheet(
            title = stringResource(R.string.export_patient_sheet_title),
            subject = "Fiche radiothérapie — ${patient.fullName()}",
            fileBaseName = ClinicalReportFormatter.patientFileBaseName(patient),
            formattedText = formattedSummary,
            generatePdfBytes = { ClinicalReportPdfGenerator.generatePatientPdfBytes(entry) },
            onDismiss = { showExportSheet = false }
        )
    }

    if (showDeletePatientConfirm) {
        DestructiveConfirmDialog(
            title = stringResource(R.string.detail_delete_patient_confirm_title),
            body = stringResource(R.string.detail_delete_patient_confirm_body),
            onConfirm = {
                showDeletePatientConfirm = false
                onDeletePatient(
                    patient,
                    entry.treatments.map { it.id },
                    entry.appointments.map { it.id }
                )
            },
            onDismiss = { showDeletePatientConfirm = false }
        )
    }

    val pendingApptDelete = appointmentPendingDelete
    if (pendingApptDelete != null) {
        DestructiveConfirmDialog(
            title = stringResource(R.string.agenda_delete_confirm_title),
            body = stringResource(R.string.agenda_delete_confirm_body),
            onConfirm = {
                appointmentPendingDelete = null
                onDeleteAppointment(pendingApptDelete)
            },
            onDismiss = { appointmentPendingDelete = null }
        )
    }

    val pendingTrDelete = treatmentPendingDelete
    if (pendingTrDelete != null) {
        DestructiveConfirmDialog(
            title = stringResource(R.string.treatment_delete_confirm_title),
            body = stringResource(R.string.treatment_delete_confirm_body),
            onConfirm = {
                treatmentPendingDelete = null
                onDeleteTreatment(pendingTrDelete)
            },
            onDismiss = { treatmentPendingDelete = null }
        )
    }

    val pendingDateLog = treatmentForDateLog
    if (pendingDateLog != null) {
        ClinicalDatePickerDialog(
            initialIsoDate = ClinicalDateUtils.todayIso(),
            onDateSelected = { selectedDate ->
                treatmentForDateLog = null
                onLogSessionWithDate(pendingDateLog, selectedDate)
            },
            onDismiss = { treatmentForDateLog = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = patient.fullName(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.detail_back),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.testTag("detail_share_patient_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.detail_share_patient),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (currentRole.canEditPatient) {
                        IconButton(
                            onClick = { onEditPatient(patient) },
                            modifier = Modifier.testTag("detail_edit_patient_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.detail_edit_patient),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    if (currentRole.canDeletePatient) {
                        IconButton(
                            onClick = { showDeletePatientConfirm = true },
                            modifier = Modifier.testTag("detail_delete_patient_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.detail_delete_patient),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            if (currentRole.canCreateTreatment) {
                ExtendedFloatingActionButton(
                    onClick = onAddTreatment,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.detail_add_treatment)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_treatment_fab")
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "patient_hero_card") {
                    ClinicalHeroSurface {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                PatientMonogramAvatar(
                                    initials = patient.initials(),
                                    size = 54.dp,
                                    inverted = true
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = patient.fullName(),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = patient.origine.ifBlank {
                                                stringResource(R.string.detail_origin_unspecified)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                                        )
                                    }
                                    if (patient.dossierNumber.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "IP / Dossier : ${patient.dossierNumber}",
                                            style = ClinicalMonoSmall,
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    CareStageBadge(stage = patient.resolvedCareStage())
                                }
                                if (entry.treatments.isNotEmpty()) {
                                    DoseArcGauge(
                                        progress = entry.overallProgress(),
                                        centerValue = "${(entry.overallProgress() * 100).toInt()}%",
                                        centerSubtitle = "${entry.totalFractionsCompleted()}/${entry.totalFractionsPlanned()}",
                                        gaugeSize = 84.dp,
                                        activeColor = MaterialTheme.colorScheme.secondaryContainer
                                    )
                                }
                            }

                            if (patient.phone.isNotBlank() || patient.secondaryPhone.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (patient.phone.isNotBlank()) {
                                        Surface(
                                            onClick = { dialPatientPhone(context, patient.phone) },
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("detail_call_patient_button")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Phone,
                                                    contentDescription = stringResource(R.string.agenda_action_call),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = patient.phone,
                                                    style = ClinicalMonoSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (patient.secondaryPhone.isNotBlank()) {
                                        Surface(
                                            onClick = { dialPatientPhone(context, patient.secondaryPhone) },
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f),
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("detail_call_secondary_phone_button")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Phone,
                                                    contentDescription = stringResource(R.string.agenda_action_call),
                                                    tint = MaterialTheme.colorScheme.secondaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = patient.secondaryPhone,
                                                    style = ClinicalMonoSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (currentRole.canManageAppointments) {
                                Surface(
                                    onClick = onScheduleAppointment,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("detail_schedule_rdv_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Event,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.detail_schedule_rdv),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            if (patient.notes.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = patient.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.92f),
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "patient_stats") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CompactKpiTile(
                            label = stringResource(R.string.detail_stat_localisations),
                            value = entry.treatments.size.toString(),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        CompactKpiTile(
                            label = stringResource(R.string.detail_stat_dose),
                            value = ClinicalDateUtils.formatGy(entry.totalDoseGy()),
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        CompactKpiTile(
                            label = stringResource(R.string.detail_stat_fractions),
                            value = "${entry.totalFractionsCompleted()}/${entry.totalFractionsPlanned()}",
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item(key = "patient_export_action") {
                    OutlinedButton(
                        onClick = { showExportSheet = true },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("detail_export_report_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.export_patient_button),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                item(key = "patient_appointments_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.detail_appointments_section)} (${sortedAppointments.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (currentRole.canManageAppointments) {
                            TextButton(onClick = onScheduleAppointment) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.agenda_add_fab))
                            }
                        }
                    }
                }

                if (sortedAppointments.isNotEmpty()) {
                    items(
                        items = sortedAppointments,
                        key = { "appt_${it.id}" }
                    ) { appt ->
                        val linked = appt.treatmentId.takeIf { it.isNotBlank() }?.let { treatmentMap[it] }
                        AppointmentCard(
                            appointment = appt,
                            patient = patient,
                            linkedTreatment = linked,
                            hasConflict = false,
                            showDateBadge = true,
                            showPatientHeader = false,
                            canEdit = currentRole.canManageAppointments,
                            canDelete = currentRole.canDeleteAppointment,
                            canUpdateStatus = currentRole.canUpdateAppointmentStatus,
                            onOpenPatient = null,
                            onUpdateStatus = { st -> onUpdateAppointmentStatus(appt, st, linked) },
                            onEdit = { onEditAppointment(appt) },
                            onDelete = { appointmentPendingDelete = appt }
                        )
                    }
                }

                item(key = "localisations_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.detail_localisations_section),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${entry.treatments.size}",
                            style = ClinicalMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (entry.treatments.isEmpty()) {
                    item(key = "empty_treatments") {
                        EmptyStateCard(
                            icon = Icons.Filled.MedicalServices,
                            title = stringResource(R.string.detail_no_treatments_title),
                            subtitle = stringResource(R.string.detail_no_treatments_subtitle),
                            actionLabel = if (currentRole.canCreateTreatment) stringResource(R.string.detail_add_treatment) else null,
                            actionIcon = if (currentRole.canCreateTreatment) Icons.Filled.Add else null,
                            onAction = if (currentRole.canCreateTreatment) onAddTreatment else null
                        )
                    }
                } else {
                    items(
                        items = entry.treatments,
                        key = { it.id }
                    ) { treatment ->
                        TreatmentDetailCard(
                            treatment = treatment,
                            canEditProtocol = currentRole.canEditTreatmentProtocol,
                            canDelete = currentRole.canDeleteTreatment,
                            canLogSession = currentRole.canEditTreatmentManualProgress,
                            onEdit = { onEditTreatment(treatment) },
                            onDelete = { treatmentPendingDelete = treatment },
                            onLogToday = { onLogSessionToday(treatment) },
                            onPickDate = { treatmentForDateLog = treatment },
                            onDecrement = { onDecrementSession(treatment) },
                            onRemoveDate = { idx -> onRemoveSessionDate(treatment, idx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TreatmentDetailCard(
    treatment: Treatment,
    canEditProtocol: Boolean,
    canDelete: Boolean,
    canLogSession: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLogToday: () -> Unit,
    onPickDate: () -> Unit,
    onDecrement: () -> Unit,
    onRemoveDate: (Int) -> Unit
) {
    val isDone = treatment.completedStatus()

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDone) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("treatment_detail_card_${treatment.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = treatment.localisation,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TechniqueBadge(technique = treatment.technique)
                        StatusPill(isCompleted = isDone)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canEditProtocol) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.testTag("edit_treatment_${treatment.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.treatment_edit),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_treatment_${treatment.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.treatment_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DosimetryMetricColumn(
                        label = stringResource(R.string.treatment_dose_total),
                        value = ClinicalDateUtils.formatGy(treatment.doseTotalGy)
                    )
                    DosimetryMetricColumn(
                        label = stringResource(R.string.treatment_dose_per_fraction),
                        value = "${ClinicalDateUtils.formatGyNumber(treatment.dosePerFractionGy())} Gy"
                    )
                    DosimetryMetricColumn(
                        label = stringResource(R.string.treatment_dose_delivered),
                        value = ClinicalDateUtils.formatGy(treatment.deliveredDoseGy()),
                        alignment = Alignment.End
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = ClinicalDateUtils.formatDateRange(treatment.startDate, treatment.endDate),
                    style = ClinicalMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.treatment_fractions_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FractionProgressBar(
                    completed = treatment.fractionsCompleted,
                    planned = treatment.fractionsPlanned,
                    isCompleted = isDone
                )
            }

            if (isDone) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Protocole complet — ${ClinicalDateUtils.formatGy(treatment.doseTotalGy)} délivrés",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (canLogSession) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onLogToday,
                        enabled = !isDone,
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("log_session_today_${treatment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.treatment_add_session_today),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onPickDate,
                        enabled = !isDone,
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("log_session_date_${treatment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.treatment_add_session_date),
                            maxLines = 1
                        )
                    }

                    OutlinedIconButton(
                        onClick = onDecrement,
                        enabled = treatment.fractionsCompleted > 0L,
                        modifier = Modifier.testTag("decrement_session_${treatment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Remove,
                            contentDescription = stringResource(R.string.treatment_decrement_session),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (treatment.sessionDates.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${stringResource(R.string.treatment_session_dates_title)} (${treatment.sessionDates.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        treatment.sessionDates.forEachIndexed { index, isoDate ->
                            InputChip(
                                selected = false,
                                onClick = { if (canLogSession) onRemoveDate(index) },
                                enabled = canLogSession,
                                label = {
                                    Text(
                                        text = "#${index + 1} · ${ClinicalDateUtils.formatShortDate(isoDate)}",
                                        style = ClinicalMonoSmall
                                    )
                                },
                                trailingIcon = if (canLogSession) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Retirer la date",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                } else null
                            )
                        }
                    }
                }
            }

            if (treatment.notes.isNotBlank()) {
                Text(
                    text = treatment.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DosimetryMetricColumn(
    label: String,
    value: String,
    alignment: Alignment.Horizontal = Alignment.Start
) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = ClinicalMonoMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
