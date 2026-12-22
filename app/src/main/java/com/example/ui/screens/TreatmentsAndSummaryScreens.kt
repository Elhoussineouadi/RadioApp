package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Appointment
import com.example.data.AppointmentStatus
import com.example.data.CareStage
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.TeamRole
import com.example.data.Treatment
import com.example.data.Workspace
import com.example.data.WorkspaceInvite
import com.example.data.WorkspaceMember
import com.example.export.ClinicalReportFormatter
import com.example.export.ClinicalReportPdfGenerator
import com.example.export.ServiceReportSnapshot
import com.example.ui.components.ClinicalHeroSurface
import com.example.ui.components.CompactKpiTile
import com.example.ui.components.DoseArcGauge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExportReportSheet
import com.example.ui.components.FractionProgressBar
import com.example.ui.components.IncomingInvitesBanner
import com.example.ui.components.ScheduleConfigCard
import com.example.ui.components.StatusPill
import com.example.ui.components.TeamManagementCard
import com.example.ui.components.TeamRoleBadge
import com.example.ui.components.TechniqueBadge
import com.example.ui.components.techniqueColors
import com.example.ui.theme.ClinicalMonoMedium
import com.example.ui.theme.ClinicalMonoSmall

@Composable
fun TreatmentsOverviewScreen(
    patients: List<Patient>,
    treatments: List<Treatment>,
    selectedTechnique: String?,
    onSelectTechnique: (String?) -> Unit,
    onOpenPatient: (String) -> Unit,
    onLogSessionToday: (Treatment) -> Unit,
    canLogSession: Boolean = true,
    modifier: Modifier = Modifier
) {
    val patientMap = remember(patients) { patients.associateBy { it.id } }
    val availableTechniques = remember(treatments) {
        treatments.map { it.technique }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filteredTreatments = remember(treatments, selectedTechnique) {
        if (selectedTechnique == null) treatments
        else treatments.filter { it.technique.equals(selectedTechnique, ignoreCase = true) }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (availableTechniques.isNotEmpty()) {
                item(key = "technique_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedTechnique == null,
                            onClick = { onSelectTechnique(null) },
                            label = { Text(stringResource(R.string.treatments_filter_all)) }
                        )
                        availableTechniques.forEach { tech ->
                            FilterChip(
                                selected = selectedTechnique == tech,
                                onClick = {
                                    onSelectTechnique(if (selectedTechnique == tech) null else tech)
                                },
                                label = { Text(tech) }
                            )
                        }
                    }
                }
            }

            if (filteredTreatments.isEmpty()) {
                item(key = "empty_treatments_overview") {
                    EmptyStateCard(
                        icon = Icons.Filled.MedicalServices,
                        title = stringResource(R.string.treatments_empty_title),
                        subtitle = stringResource(R.string.treatments_empty_subtitle)
                    )
                }
            } else {
                items(
                    items = filteredTreatments,
                    key = { it.id }
                ) { treatment ->
                    val patient = patientMap[treatment.patientId]
                    val isDone = treatment.completedStatus()
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onOpenPatient(treatment.patientId) }
                            .testTag("overview_treatment_${treatment.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = treatment.localisation,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(patient?.fullName() ?: "Patient")
                                            val orig = patient?.origine.orEmpty()
                                            if (orig.isNotBlank()) {
                                                append(" • ")
                                                append(orig)
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TechniqueBadge(technique = treatment.technique)
                                    StatusPill(isCompleted = isDone)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CalendarMonth,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = ClinicalDateUtils.formatDateRange(
                                            treatment.startDate,
                                            treatment.endDate
                                        ),
                                        style = ClinicalMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = ClinicalDateUtils.formatGy(treatment.doseTotalGy),
                                    style = ClinicalMonoMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            FractionProgressBar(
                                completed = treatment.fractionsCompleted,
                                planned = treatment.fractionsPlanned,
                                isCompleted = isDone
                            )

                            if (!isDone && canLogSession) {
                                Button(
                                    onClick = { onLogSessionToday(treatment) },
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("overview_log_session_${treatment.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = stringResource(R.string.treatment_add_session_today))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClinicalSummaryScreen(
    patients: List<Patient>,
    treatments: List<Treatment>,
    appointments: List<Appointment>,
    userName: String?,
    userEmail: String?,
    currentUserId: String,
    workspace: Workspace?,
    currentRole: TeamRole,
    members: List<WorkspaceMember>,
    incomingInvites: List<WorkspaceInvite>,
    sentInvites: List<WorkspaceInvite>,
    hasLegacyData: Boolean,
    isSaving: Boolean,
    isMigrating: Boolean,
    onRenameWorkspace: (String) -> Unit,
    onUpdateScheduleConfig: (List<String>, List<String>, (Boolean) -> Unit) -> Unit,
    onInviteMember: (String, TeamRole, (Boolean) -> Unit) -> Unit,
    onRevokeInvite: (String) -> Unit,
    onAcceptInvite: (WorkspaceInvite) -> Unit,
    onUpdateMemberRole: (WorkspaceMember, TeamRole) -> Unit,
    onRemoveMember: (WorkspaceMember) -> Unit,
    onMigrateLegacyData: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showExportSheet by remember { mutableStateOf(false) }
    val todayIso = remember { ClinicalDateUtils.todayIso() }

    if (showExportSheet) {
        val snapshot = remember(patients, treatments, appointments, userName) {
            ServiceReportSnapshot(
                patients = patients,
                treatments = treatments,
                appointments = appointments,
                generatedBy = userName
            )
        }
        val formattedText = remember(snapshot) {
            ClinicalReportFormatter.formatServiceReportText(snapshot)
        }
        ExportReportSheet(
            title = stringResource(R.string.export_service_sheet_title),
            subject = "Rapport d'activité Radiothérapie — ${ClinicalDateUtils.formatDisplayDate(todayIso)}",
            fileBaseName = ClinicalReportFormatter.serviceFileBaseName(),
            formattedText = formattedText,
            generatePdfBytes = { ClinicalReportPdfGenerator.generateServicePdfBytes(snapshot) },
            onDismiss = { showExportSheet = false }
        )
    }
    val totalPatients = patients.size
    val totalTreatments = treatments.size
    val completedTreatments = remember(treatments) { treatments.count { it.completedStatus() } }
    val totalFractionsDone = remember(treatments) { treatments.sumOf { it.fractionsCompleted } }
    val totalFractionsPlanned = remember(treatments) { treatments.sumOf { it.fractionsPlanned } }
    val totalDoseDelivered = remember(treatments) { treatments.sumOf { it.deliveredDoseGy() } }
    val completionRatio = if (totalFractionsPlanned > 0L) {
        (totalFractionsDone.toFloat() / totalFractionsPlanned.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val todayActiveAppointments = remember(appointments, todayIso) {
        appointments.filter { it.date == todayIso && it.resolvedStatus() != AppointmentStatus.ANNULE }
    }
    val waitingRoomNow = remember(todayActiveAppointments) {
        todayActiveAppointments.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }
    }
    val doneToday = remember(todayActiveAppointments) {
        todayActiveAppointments.count { it.resolvedStatus() == AppointmentStatus.TERMINE }
    }

    val pipelineCounts = remember(patients) {
        CareStage.entries.mapNotNull { stage ->
            val count = patients.count { it.resolvedCareStage() == stage }
            if (count > 0) stage.label to count else null
        }
    }

    val activeAppointments = remember(appointments) {
        appointments.filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
    }
    val machineLoadCounts = remember(activeAppointments) {
        activeAppointments.groupingBy { it.machineOrRoom.ifBlank { "Non précisée" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    val techniqueCounts = remember(treatments) {
        treatments.groupingBy { it.technique.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
    }

    val localisationCounts = remember(treatments) {
        treatments.groupingBy { it.localisation.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "summary_hero_console") {
                ClinicalHeroSurface {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "DOSE CUMULÉE DÉLIVRÉE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                            )
                            Text(
                                text = ClinicalDateUtils.formatGy(totalDoseDelivered),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = "$totalFractionsDone / $totalFractionsPlanned séances réalisées",
                                style = ClinicalMonoSmall,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            )
                        }
                        DoseArcGauge(
                            progress = completionRatio,
                            centerValue = "${(completionRatio * 100).toInt()}%",
                            centerSubtitle = "global",
                            gaugeSize = 104.dp,
                            activeColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    }
                }
            }

            item(key = "summary_export_action") {
                Button(
                    onClick = { showExportSheet = true },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("service_export_report_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.export_service_button))
                }
            }

            item(key = "summary_kpis_today") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactKpiTile(
                        label = "RDV aujourd'hui",
                        value = todayActiveAppointments.size.toString(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "Salle d'attente",
                        value = waitingRoomNow.toString(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "Effectués auj.",
                        value = "$doneToday/${todayActiveAppointments.size}",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "summary_kpis_row_1") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactKpiTile(
                        label = "Patients suivis",
                        value = totalPatients.toString(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "Localisations",
                        value = totalTreatments.toString(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "Terminés",
                        value = "$completedTreatments/$totalTreatments",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "pipeline_breakdown") {
                BreakdownCard(
                    title = stringResource(R.string.summary_pipeline_title),
                    entries = pipelineCounts,
                    total = totalPatients,
                    useTechniqueAccent = false
                )
            }

            item(key = "machines_breakdown") {
                BreakdownCard(
                    title = stringResource(R.string.summary_machines_title),
                    entries = machineLoadCounts,
                    total = activeAppointments.size,
                    useTechniqueAccent = false
                )
            }

            item(key = "techniques_breakdown") {
                BreakdownCard(
                    title = stringResource(R.string.summary_techniques_title),
                    entries = techniqueCounts.map { it.key to it.value },
                    total = totalTreatments,
                    useTechniqueAccent = true
                )
            }

            item(key = "localisations_breakdown") {
                BreakdownCard(
                    title = stringResource(R.string.summary_localisations_title),
                    entries = localisationCounts.map { it.key to it.value },
                    total = totalTreatments,
                    useTechniqueAccent = false
                )
            }

            item(key = "team_incoming_invites") {
                IncomingInvitesBanner(
                    invites = incomingInvites,
                    isBusy = isSaving,
                    onAcceptInvite = onAcceptInvite
                )
            }

            item(key = "schedule_config_card") {
                ScheduleConfigCard(
                    workspace = workspace,
                    canEdit = currentRole.canManageTeam,
                    isSaving = isSaving,
                    onSaveConfig = onUpdateScheduleConfig
                )
            }

            item(key = "team_management_card") {
                TeamManagementCard(
                    workspace = workspace,
                    currentUserId = currentUserId,
                    currentRole = currentRole,
                    members = members,
                    sentInvites = sentInvites,
                    hasLegacyData = hasLegacyData,
                    isSaving = isSaving,
                    isMigrating = isMigrating,
                    onRenameWorkspace = onRenameWorkspace,
                    onInviteMember = onInviteMember,
                    onRevokeInvite = onRevokeInvite,
                    onUpdateMemberRole = onUpdateMemberRole,
                    onRemoveMember = onRemoveMember,
                    onMigrateLegacyData = onMigrateLegacyData
                )
            }

            item(key = "account_card") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.summary_account_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = userName?.ifBlank { "Praticien" } ?: "Praticien",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!userEmail.isNullOrBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            TeamRoleBadge(role = currentRole)
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.summary_sign_out))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownCard(
    title: String,
    entries: List<Pair<String, Int>>,
    total: Int,
    useTechniqueAccent: Boolean
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (entries.isEmpty() || total <= 0) {
                Text(
                    text = stringResource(R.string.summary_no_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                entries.forEach { (label, count) ->
                    val ratio = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    val barColor: Color = if (useTechniqueAccent) {
                        techniqueColors(label).second
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$count (${(ratio * 100).toInt()}%)",
                                style = ClinicalMonoSmall,
                                color = barColor
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}
