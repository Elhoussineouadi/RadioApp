package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Appointment
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.ClinicalDateUtils
import com.example.data.ClinicalPresets
import com.example.data.Patient
import com.example.data.Treatment
import com.example.export.ClinicalReportFormatter
import com.example.export.DailyAgendaPdfGenerator
import com.example.export.DailyAgendaSnapshot
import com.example.ui.AgendaScope
import com.example.ui.components.AppointmentStatusPill
import com.example.ui.components.AppointmentTypeBadge
import com.example.ui.components.CalendarDayMarker
import com.example.ui.components.CalendarDisplayMode
import com.example.ui.components.ClinicalCalendarCard
import com.example.ui.components.ClinicalDatePickerDialog
import com.example.ui.components.ClinicalHeroSurface
import com.example.ui.components.DestructiveConfirmDialog
import com.example.ui.components.DoseArcGauge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExportReportSheet
import com.example.ui.components.dialPatientPhone
import com.example.ui.components.sharePlainText
import com.example.ui.theme.ClinicalMonoMedium
import com.example.ui.theme.ClinicalMonoSmall

@Composable
fun AgendaScreen(
    patients: List<Patient>,
    treatments: List<Treatment>,
    appointments: List<Appointment>,
    agendaDate: String,
    agendaScope: AgendaScope,
    typeFilter: AppointmentType?,
    machineFilter: String?,
    onSelectDate: (String) -> Unit,
    onShiftDate: (Int) -> Unit,
    onSelectScope: (AgendaScope) -> Unit,
    onSelectTypeFilter: (AppointmentType?) -> Unit,
    onSelectMachineFilter: (String?) -> Unit,
    onOpenPatient: (String) -> Unit,
    onAddAppointment: () -> Unit,
    onEditAppointment: (Appointment) -> Unit,
    onUpdateStatus: (Appointment, AppointmentStatus, Treatment?) -> Unit,
    onDeleteAppointment: (Appointment) -> Unit,
    canCreateAppointment: Boolean = true,
    canEditAppointment: Boolean = true,
    canDeleteAppointment: Boolean = true,
    canUpdateStatus: Boolean = true,
    configuredMachines: List<String> = ClinicalPresets.roomsAndMachines,
    workspaceName: String = "Service de Radiothérapie",
    generatedBy: String? = null,
    modifier: Modifier = Modifier
) {
    var calendarMode by rememberSaveable { mutableStateOf(CalendarDisplayMode.MONTH) }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Appointment?>(null) }
    var showDailyExportSheet by remember { mutableStateOf(false) }

    val todayIso = remember { ClinicalDateUtils.todayIso() }
    val patientMap = remember(patients) { patients.associateBy { it.id } }
    val treatmentMap = remember(treatments) { treatments.associateBy { it.id } }

    val availableMachines = remember(configuredMachines, appointments) {
        (configuredMachines + appointments.map { it.machineOrRoom })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    val conflictIds = remember(appointments) {
        appointments
            .filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
            .groupBy {
                Triple(it.date, it.timeSlot.trim(), it.machineOrRoom.trim().lowercase())
            }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.id }
            .toSet()
    }

    val filteredForCalendar = remember(appointments, typeFilter, machineFilter) {
        appointments.filter { appt ->
            val matchesType = typeFilter == null || appt.resolvedType() == typeFilter
            val matchesMachine = machineFilter == null ||
                appt.machineOrRoom.equals(machineFilter, ignoreCase = true)
            matchesType && matchesMachine
        }
    }

    val dayMarkers = remember(filteredForCalendar, conflictIds) {
        filteredForCalendar
            .filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
            .groupBy { it.date }
            .mapValues { (_, list) ->
                CalendarDayMarker(
                    activeCount = list.size,
                    hasWaiting = list.any { it.resolvedStatus() == AppointmentStatus.ARRIVE },
                    allCompleted = list.isNotEmpty() && list.all { it.resolvedStatus() == AppointmentStatus.TERMINE },
                    hasConflict = list.any { it.id in conflictIds }
                )
            }
    }

    val dayAppointments = remember(filteredForCalendar, agendaDate) {
        filteredForCalendar.filter { it.date == agendaDate }
    }
    val activeDayCount = remember(dayAppointments) {
        dayAppointments.count { it.resolvedStatus() != AppointmentStatus.ANNULE }
    }
    val waitingRoomCount = remember(dayAppointments) {
        dayAppointments.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }
    }
    val doneCount = remember(dayAppointments) {
        dayAppointments.count { it.resolvedStatus() == AppointmentStatus.TERMINE }
    }
    val absentCount = remember(dayAppointments) {
        dayAppointments.count { it.resolvedStatus() == AppointmentStatus.ABSENT }
    }
    val dayProgress = if (activeDayCount > 0) {
        (doneCount.toFloat() / activeDayCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val displayedAppointments = remember(filteredForCalendar, agendaDate, agendaScope, todayIso) {
        filteredForCalendar
            .filter { appt ->
                when (agendaScope) {
                    AgendaScope.DAY -> appt.date == agendaDate
                    AgendaScope.UPCOMING -> appt.date >= todayIso && appt.resolvedStatus() != AppointmentStatus.ANNULE
                    AgendaScope.ALL -> true
                }
            }
            .sortedWith(compareBy<Appointment> { it.date }.thenBy { it.timeSlot })
    }

    val morningAppointments = remember(displayedAppointments, agendaScope) {
        if (agendaScope == AgendaScope.DAY) {
            displayedAppointments.filter { it.timeSlot < "13:00" }
        } else {
            emptyList()
        }
    }
    val afternoonAppointments = remember(displayedAppointments, agendaScope) {
        if (agendaScope == AgendaScope.DAY) {
            displayedAppointments.filter { it.timeSlot >= "13:00" }
        } else {
            emptyList()
        }
    }

    if (showDatePicker) {
        ClinicalDatePickerDialog(
            initialIsoDate = agendaDate,
            onDateSelected = {
                showDatePicker = false
                onSelectDate(it)
            },
            onDismiss = { showDatePicker = false }
        )
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        DestructiveConfirmDialog(
            title = stringResource(R.string.agenda_delete_confirm_title),
            body = stringResource(R.string.agenda_delete_confirm_body),
            onConfirm = {
                pendingDelete = null
                onDeleteAppointment(toDelete)
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (showDailyExportSheet) {
        val snapshot = remember(agendaDate, machineFilter, workspaceName, patients, treatments, appointments, generatedBy) {
            DailyAgendaSnapshot(
                dateIso = agendaDate,
                machineFilter = machineFilter,
                workspaceName = workspaceName,
                patients = patients,
                treatments = treatments,
                appointments = appointments,
                generatedBy = generatedBy
            )
        }
        val formattedText = remember(snapshot) {
            ClinicalReportFormatter.formatDailyAgendaText(snapshot)
        }
        ExportReportSheet(
            title = stringResource(R.string.export_agenda_sheet_title),
            subject = "Planning Radiothérapie — ${ClinicalDateUtils.formatDisplayDate(agendaDate)}",
            fileBaseName = ClinicalReportFormatter.dailyAgendaFileBaseName(agendaDate, machineFilter),
            formattedText = formattedText,
            generatePdfBytes = { DailyAgendaPdfGenerator.generateDailyAgendaPdfBytes(snapshot) },
            onDismiss = { showDailyExportSheet = false }
        )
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
            item(key = "agenda_hero_card") {
                ClinicalHeroSurface {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "ACCUEIL & PLANNING • ${ClinicalDateUtils.formatShortDate(agendaDate)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                AgendaHeroStat(value = activeDayCount.toString(), label = "RDV")
                                AgendaHeroStat(value = waitingRoomCount.toString(), label = "En salle")
                                AgendaHeroStat(value = doneCount.toString(), label = "Faits")
                                AgendaHeroStat(value = absentCount.toString(), label = "Absents")
                            }
                        }
                        DoseArcGauge(
                            progress = dayProgress,
                            centerValue = "${(dayProgress * 100).toInt()}%",
                            centerSubtitle = "effectués",
                            gaugeSize = 86.dp,
                            activeColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    }
                }
            }

            item(key = "interactive_calendar") {
                ClinicalCalendarCard(
                    selectedDateIso = agendaDate,
                    todayIso = todayIso,
                    mode = calendarMode,
                    dayMarkers = dayMarkers,
                    onSelectDate = onSelectDate,
                    onShiftWeek = onShiftDate,
                    onModeChange = { calendarMode = it },
                    onOpenDatePicker = { showDatePicker = true }
                )
            }

            item(key = "agenda_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = agendaScope == AgendaScope.DAY,
                            onClick = { onSelectScope(AgendaScope.DAY) },
                            label = { Text(stringResource(R.string.agenda_scope_day)) },
                            modifier = Modifier.testTag("agenda_scope_day")
                        )
                        FilterChip(
                            selected = agendaScope == AgendaScope.UPCOMING,
                            onClick = { onSelectScope(AgendaScope.UPCOMING) },
                            label = { Text(stringResource(R.string.agenda_scope_upcoming)) },
                            modifier = Modifier.testTag("agenda_scope_upcoming")
                        )
                        FilterChip(
                            selected = agendaScope == AgendaScope.ALL,
                            onClick = { onSelectScope(AgendaScope.ALL) },
                            label = { Text(stringResource(R.string.agenda_scope_all)) },
                            modifier = Modifier.testTag("agenda_scope_all")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = machineFilter == null,
                            onClick = { onSelectMachineFilter(null) },
                            label = { Text(stringResource(R.string.agenda_all_machines)) },
                            modifier = Modifier.testTag("agenda_machine_all")
                        )
                        availableMachines.forEach { machine ->
                            FilterChip(
                                selected = machineFilter.equals(machine, ignoreCase = true),
                                onClick = {
                                    onSelectMachineFilter(
                                        if (machineFilter.equals(machine, ignoreCase = true)) null else machine
                                    )
                                },
                                label = { Text(machine) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = typeFilter == null,
                            onClick = { onSelectTypeFilter(null) },
                            label = { Text("Tous types") }
                        )
                        AppointmentType.entries.forEach { apptType ->
                            FilterChip(
                                selected = typeFilter == apptType,
                                onClick = {
                                    onSelectTypeFilter(if (typeFilter == apptType) null else apptType)
                                },
                                label = { Text(apptType.label) }
                            )
                        }
                    }
                }
            }

            item(key = "selected_day_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (agendaScope) {
                            AgendaScope.DAY -> ClinicalDateUtils.formatDayHeader(agendaDate)
                            AgendaScope.UPCOMING -> "Prochains rendez-vous"
                            AgendaScope.ALL -> "Tous les rendez-vous"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${displayedAppointments.size} RDV",
                            style = ClinicalMonoSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        IconButton(
                            onClick = { showDailyExportSheet = true },
                            modifier = Modifier.testTag("agenda_export_daily_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = stringResource(R.string.agenda_export_button),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (displayedAppointments.isEmpty()) {
                item(key = "empty_agenda") {
                    Spacer(modifier = Modifier.height(6.dp))
                    EmptyStateCard(
                        icon = if (patients.isEmpty()) Icons.Filled.EventBusy else Icons.Filled.EventNote,
                        title = stringResource(R.string.agenda_empty_day_title),
                        subtitle = if (patients.isEmpty()) {
                            stringResource(R.string.agenda_need_patient_notice)
                        } else {
                            stringResource(R.string.agenda_empty_day_subtitle)
                        },
                        actionLabel = if (patients.isNotEmpty() && canCreateAppointment) stringResource(R.string.agenda_add_fab) else null,
                        actionIcon = if (patients.isNotEmpty() && canCreateAppointment) Icons.Filled.Add else null,
                        onAction = if (patients.isNotEmpty() && canCreateAppointment) onAddAppointment else null
                    )
                }
            } else if (agendaScope == AgendaScope.DAY) {
                if (morningAppointments.isNotEmpty()) {
                    item(key = "period_morning_header") {
                        SchedulePeriodHeader(
                            icon = Icons.Filled.WbSunny,
                            title = stringResource(R.string.agenda_period_morning),
                            count = morningAppointments.size
                        )
                    }
                    appointmentCardItems(
                        appointments = morningAppointments,
                        patientMap = patientMap,
                        treatmentMap = treatmentMap,
                        conflictIds = conflictIds,
                        showDateBadge = false,
                        canEdit = canEditAppointment,
                        canDelete = canDeleteAppointment,
                        canUpdateStatus = canUpdateStatus,
                        onOpenPatient = onOpenPatient,
                        onUpdateStatus = onUpdateStatus,
                        onEdit = onEditAppointment,
                        onRequestDelete = { pendingDelete = it }
                    )
                }

                if (afternoonAppointments.isNotEmpty()) {
                    item(key = "period_afternoon_header") {
                        SchedulePeriodHeader(
                            icon = Icons.Filled.WbTwilight,
                            title = stringResource(R.string.agenda_period_afternoon),
                            count = afternoonAppointments.size
                        )
                    }
                    appointmentCardItems(
                        appointments = afternoonAppointments,
                        patientMap = patientMap,
                        treatmentMap = treatmentMap,
                        conflictIds = conflictIds,
                        showDateBadge = false,
                        canEdit = canEditAppointment,
                        canDelete = canDeleteAppointment,
                        canUpdateStatus = canUpdateStatus,
                        onOpenPatient = onOpenPatient,
                        onUpdateStatus = onUpdateStatus,
                        onEdit = onEditAppointment,
                        onRequestDelete = { pendingDelete = it }
                    )
                }
            } else {
                appointmentCardItems(
                    appointments = displayedAppointments,
                    patientMap = patientMap,
                    treatmentMap = treatmentMap,
                    conflictIds = conflictIds,
                    showDateBadge = true,
                    canEdit = canEditAppointment,
                    canDelete = canDeleteAppointment,
                    canUpdateStatus = canUpdateStatus,
                    onOpenPatient = onOpenPatient,
                    onUpdateStatus = onUpdateStatus,
                    onEdit = onEditAppointment,
                    onRequestDelete = { pendingDelete = it }
                )
            }
        }
    }
}

private fun LazyListScope.appointmentCardItems(
    appointments: List<Appointment>,
    patientMap: Map<String, Patient>,
    treatmentMap: Map<String, Treatment>,
    conflictIds: Set<String>,
    showDateBadge: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    canUpdateStatus: Boolean,
    onOpenPatient: (String) -> Unit,
    onUpdateStatus: (Appointment, AppointmentStatus, Treatment?) -> Unit,
    onEdit: (Appointment) -> Unit,
    onRequestDelete: (Appointment) -> Unit
) {
    items(
        items = appointments,
        key = { it.id }
    ) { appointment ->
        val patient = patientMap[appointment.patientId]
        val linkedTreatment = appointment.treatmentId.takeIf { it.isNotBlank() }?.let {
            treatmentMap[it]
        }
        AppointmentCard(
            appointment = appointment,
            patient = patient,
            linkedTreatment = linkedTreatment,
            hasConflict = appointment.id in conflictIds,
            showDateBadge = showDateBadge,
            showPatientHeader = true,
            canEdit = canEdit,
            canDelete = canDelete,
            canUpdateStatus = canUpdateStatus,
            onOpenPatient = { patient?.let { onOpenPatient(it.id) } },
            onUpdateStatus = { newStatus ->
                onUpdateStatus(appointment, newStatus, linkedTreatment)
            },
            onEdit = { onEdit(appointment) },
            onDelete = { onRequestDelete(appointment) }
        )
    }
}

@Composable
private fun SchedulePeriodHeader(
    icon: ImageVector,
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = count.toString(),
            style = ClinicalMonoSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AgendaHeroStat(value: String, label: String) {
    Column {
        Text(
            text = value,
            style = ClinicalMonoMedium,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
        )
    }
}

@Composable
fun AppointmentCard(
    appointment: Appointment,
    patient: Patient?,
    linkedTreatment: Treatment?,
    hasConflict: Boolean,
    showDateBadge: Boolean,
    showPatientHeader: Boolean,
    onOpenPatient: (() -> Unit)?,
    onUpdateStatus: (AppointmentStatus) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    canEdit: Boolean = true,
    canDelete: Boolean = true,
    canUpdateStatus: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val status = appointment.resolvedStatus()
    val type = appointment.resolvedType()
    val borderColor = when {
        hasConflict -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
        status == AppointmentStatus.ARRIVE -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
        status == AppointmentStatus.TERMINE -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("appointment_card_${appointment.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = appointment.timeSlot,
                            style = ClinicalMonoMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        if (showDateBadge) {
                            Text(
                                text = ClinicalDateUtils.formatShortDate(appointment.date),
                                style = ClinicalMonoSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .let { mod ->
                            if (showPatientHeader && onOpenPatient != null) {
                                mod.clickable(onClick = onOpenPatient)
                            } else {
                                mod
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showPatientHeader) {
                        Text(
                            text = patient?.fullName() ?: "Patient inconnu",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            patient?.dossierNumber?.takeIf { it.isNotBlank() },
                            patient?.origine?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppointmentTypeBadge(type = type)
                        AppointmentStatusPill(status = status)
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.MeetingRoom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = appointment.machineOrRoom,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (linkedTreatment != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${linkedTreatment.localisation} • ${linkedTreatment.technique} • ${linkedTreatment.fractionsCompleted}/${linkedTreatment.fractionsPlanned} séances",
                        style = ClinicalMonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (appointment.notes.isNotBlank()) {
                Text(
                    text = appointment.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasConflict) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.agenda_conflict_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Workflow status quick actions
            if (canUpdateStatus && status in setOf(AppointmentStatus.PLANIFIE, AppointmentStatus.CONFIRME, AppointmentStatus.ARRIVE)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (status) {
                        AppointmentStatus.PLANIFIE -> {
                            OutlinedButton(
                                onClick = { onUpdateStatus(AppointmentStatus.CONFIRME) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("rdv_confirm_${appointment.id}")
                            ) {
                                Text("Confirmer", maxLines = 1)
                            }
                            Button(
                                onClick = { onUpdateStatus(AppointmentStatus.ARRIVE) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("rdv_arrived_${appointment.id}")
                            ) {
                                Text("Arrivé", maxLines = 1)
                            }
                        }

                        AppointmentStatus.CONFIRME -> {
                            Button(
                                onClick = { onUpdateStatus(AppointmentStatus.ARRIVE) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("rdv_arrived_${appointment.id}")
                            ) {
                                Text("Arrivé en salle", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onUpdateStatus(AppointmentStatus.TERMINE) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("rdv_done_${appointment.id}")
                            ) {
                                Text("Effectué", maxLines = 1)
                            }
                        }

                        AppointmentStatus.ARRIVE -> {
                            val doneLabel = if (type == AppointmentType.SEANCE && linkedTreatment != null) {
                                "Effectué (+1)"
                            } else {
                                "Effectué"
                            }
                            Button(
                                onClick = { onUpdateStatus(AppointmentStatus.TERMINE) },
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("rdv_done_${appointment.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(doneLabel, maxLines = 1)
                            }
                        }

                        else -> Unit
                    }

                    IconButton(
                        onClick = { onUpdateStatus(AppointmentStatus.ABSENT) },
                        modifier = Modifier.testTag("rdv_absent_${appointment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PersonOff,
                            contentDescription = "Marquer absent",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Secretary contact & management icons (all full 48dp IconButton touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val phone = patient?.phone.orEmpty()
                if (phone.isNotBlank()) {
                    IconButton(
                        onClick = { dialPatientPhone(context, phone) },
                        modifier = Modifier.testTag("rdv_call_${appointment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Phone,
                            contentDescription = stringResource(R.string.agenda_action_call),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        sharePlainText(
                            context = context,
                            subject = "Rappel RDV Radiothérapie",
                            text = appointment.toReminderMessage(patient, linkedTreatment),
                            chooserTitle = context.getString(R.string.agenda_action_remind)
                        )
                    },
                    modifier = Modifier.testTag("rdv_remind_${appointment.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.agenda_action_remind),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (canEdit) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("rdv_edit_${appointment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.agenda_action_edit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("rdv_delete_${appointment.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.agenda_action_delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
