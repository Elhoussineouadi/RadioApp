package com.example

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.data.Appointment
import com.example.data.ClinicalPresets
import com.example.data.Patient
import com.example.data.RadiotherapyRepository
import com.example.data.TeamRepository
import com.example.data.Treatment
import com.example.ui.ClinicalUiState
import com.example.ui.MainTab
import com.example.ui.RadiotherapyViewModel
import com.example.ui.components.AppointmentFormDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IncomingInvitesBanner
import com.example.ui.components.PatientFormDialog
import com.example.ui.components.TeamRoleBadge
import com.example.ui.components.TreatmentFormDialog
import com.example.ui.screens.AgendaScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ClinicalSummaryScreen
import com.example.ui.screens.PatientDetailScreen
import com.example.ui.screens.PatientsScreen
import com.example.ui.screens.TreatmentsOverviewScreen
import com.example.security.AppSecurityGuard
import com.example.security.RuntimeSecurityStatus
import com.example.ui.theme.RadioSuiviTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        enableEdgeToEdge()
        val securityStatus = AppSecurityGuard.evaluate(applicationContext)
        setContent {
            RadioSuiviTheme {
                RadioSuiviRoot(securityStatus = securityStatus)
            }
        }
        // Defend against overlay / tapjacking attacks on clinical actions
        window.decorView.findViewById<View>(android.R.id.content)?.filterTouchesWhenObscured = true
    }
}

@Composable
private fun RadioSuiviRoot(securityStatus: RuntimeSecurityStatus) {
    if (securityStatus.isDebuggableTampered) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            EmptyStateCard(
                icon = Icons.Filled.MedicalServices,
                title = "Intégrité de l'application compromise",
                subtitle = "Cette copie de RadioSuivi a été modifiée. Réinstallez la version officielle pour protéger les données patients."
            )
        }
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (securityStatus.hasRiskIndicator) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = securityStatus.summaryMessage(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
        val user = currentUser
        Box(modifier = Modifier.weight(1f)) {
            if (user == null) {
                AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
            } else {
                val uid = user.uid
                key(uid) {
                    AuthenticatedClinicalApp(
                        currentUserId = uid,
                        userName = user.displayName,
                        userEmail = user.email
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedClinicalApp(
    currentUserId: String,
    userName: String?,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: RadiotherapyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                RadiotherapyViewModel(
                    repository = RadiotherapyRepository(db),
                    teamRepository = TeamRepository(db),
                    currentUserId = currentUserId,
                    currentUserEmail = userEmail,
                    currentUserDisplayName = userName
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val teamMembers by viewModel.teamMembers.collectAsStateWithLifecycle()
    val currentRole by viewModel.currentRole.collectAsStateWithLifecycle()
    val incomingInvites by viewModel.incomingInvites.collectAsStateWithLifecycle()
    val sentInvites by viewModel.sentInvites.collectAsStateWithLifecycle()
    val hasLegacyData by viewModel.hasLegacyData.collectAsStateWithLifecycle()
    val isMigrating by viewModel.isMigrating.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val patientFilter by viewModel.patientFilter.collectAsStateWithLifecycle()
    val patientSort by viewModel.patientSort.collectAsStateWithLifecycle()
    val techniqueFilter by viewModel.techniqueFilter.collectAsStateWithLifecycle()
    val agendaDate by viewModel.agendaDate.collectAsStateWithLifecycle()
    val agendaScope by viewModel.agendaScope.collectAsStateWithLifecycle()
    val agendaTypeFilter by viewModel.agendaTypeFilter.collectAsStateWithLifecycle()
    val agendaMachineFilter by viewModel.agendaMachineFilter.collectAsStateWithLifecycle()
    val selectedPatientId by viewModel.selectedPatientId.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    var showPatientDialog by remember { mutableStateOf(false) }
    var editingPatient by remember { mutableStateOf<Patient?>(null) }

    var treatmentDialogPatientId by remember { mutableStateOf<String?>(null) }
    var editingTreatment by remember { mutableStateOf<Treatment?>(null) }

    var showAppointmentDialog by remember { mutableStateOf(false) }
    var editingAppointment by remember { mutableStateOf<Appointment?>(null) }
    var appointmentPreselectedPatientId by remember { mutableStateOf<String?>(null) }

    val openNewPatientForm = {
        editingPatient = null
        showPatientDialog = true
    }

    val openNewAppointmentForm: (String?) -> Unit = { prePatientId ->
        editingAppointment = null
        appointmentPreselectedPatientId = prePatientId
        showAppointmentDialog = true
    }

    val successState = uiState as? ClinicalUiState.Success
    val configuredMachines = remember(activeWorkspace) {
        activeWorkspace?.resolvedMachines() ?: ClinicalPresets.roomsAndMachines
    }
    val configuredTimeSlots = remember(activeWorkspace) {
        activeWorkspace?.resolvedTimeSlots() ?: ClinicalPresets.timeSlots
    }

    if (showPatientDialog) {
        PatientFormDialog(
            initialPatient = editingPatient,
            existingPatients = successState?.patients.orEmpty(),
            isSaving = isSaving,
            onDismiss = {
                showPatientDialog = false
                editingPatient = null
            },
            onSave = { input ->
                val editId = editingPatient?.id
                viewModel.savePatient(existingPatientId = editId, input = input) { savedId ->
                    if (savedId != null) {
                        showPatientDialog = false
                        editingPatient = null
                        if (editId == null) {
                            viewModel.openPatient(savedId)
                        }
                    }
                }
            }
        )
    }

    val activeTrPatientId = treatmentDialogPatientId
    if (activeTrPatientId != null) {
        TreatmentFormDialog(
            initialTreatment = editingTreatment,
            isSaving = isSaving,
            onDismiss = {
                treatmentDialogPatientId = null
                editingTreatment = null
            },
            onSave = { input ->
                viewModel.saveTreatment(
                    existingTreatmentId = editingTreatment?.id,
                    patientId = activeTrPatientId,
                    input = input
                ) { success ->
                    if (success) {
                        treatmentDialogPatientId = null
                        editingTreatment = null
                    }
                }
            }
        )
    }

    if (showAppointmentDialog && successState != null) {
        AppointmentFormDialog(
            patients = successState.patients,
            treatments = successState.treatments,
            existingAppointments = successState.appointments,
            configuredMachines = configuredMachines,
            configuredTimeSlots = configuredTimeSlots,
            initialAppointment = editingAppointment,
            preselectedPatientId = appointmentPreselectedPatientId,
            initialDateIso = agendaDate,
            initialMachineOrRoom = agendaMachineFilter,
            isSaving = isSaving,
            onDismiss = {
                showAppointmentDialog = false
                editingAppointment = null
                appointmentPreselectedPatientId = null
            },
            onSave = { input ->
                viewModel.saveAppointment(
                    existingAppointmentId = editingAppointment?.id,
                    input = input
                ) { success ->
                    if (success) {
                        showAppointmentDialog = false
                        editingAppointment = null
                        appointmentPreselectedPatientId = null
                    }
                }
            },
            onSaveSeries = { inputs ->
                viewModel.saveAppointmentSeries(inputs) { success ->
                    if (success) {
                        showAppointmentDialog = false
                        editingAppointment = null
                        appointmentPreselectedPatientId = null
                    }
                }
            }
        )
    }

    val selectedPatientEntry = remember(successState, selectedPatientId) {
        if (selectedPatientId == null) null
        else successState?.patientsWithTreatments?.firstOrNull { it.patient.id == selectedPatientId }
    }

    if (selectedPatientEntry != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            PatientDetailScreen(
                entry = selectedPatientEntry,
                onBack = viewModel::closePatientDetail,
                onEditPatient = { pat ->
                    editingPatient = pat
                    showPatientDialog = true
                },
                onDeletePatient = { pat, trIds, apptIds ->
                    viewModel.deletePatient(pat.id, trIds, apptIds) {}
                },
                onAddTreatment = {
                    editingTreatment = null
                    treatmentDialogPatientId = selectedPatientEntry.patient.id
                },
                onEditTreatment = { tr ->
                    editingTreatment = tr
                    treatmentDialogPatientId = selectedPatientEntry.patient.id
                },
                onDeleteTreatment = { tr -> viewModel.deleteTreatment(tr.id) },
                onLogSessionToday = viewModel::logSession,
                onLogSessionWithDate = viewModel::logSession,
                onDecrementSession = viewModel::decrementSession,
                onRemoveSessionDate = viewModel::removeSessionDate,
                onScheduleAppointment = {
                    openNewAppointmentForm(selectedPatientEntry.patient.id)
                },
                onEditAppointment = { appt ->
                    editingAppointment = appt
                    appointmentPreselectedPatientId = selectedPatientEntry.patient.id
                    showAppointmentDialog = true
                },
                onUpdateAppointmentStatus = viewModel::updateAppointmentStatus,
                onDeleteAppointment = { appt -> viewModel.deleteAppointment(appt.id) },
                currentRole = currentRole
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 84.dp)
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        val topTitle = when (activeTab) {
            MainTab.AGENDA -> stringResource(R.string.agenda_header_title)
            MainTab.PATIENTS -> stringResource(R.string.patients_header_title)
            MainTab.TREATMENTS -> stringResource(R.string.treatments_header_title)
            MainTab.SUMMARY -> stringResource(R.string.summary_header_title)
        }

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = topTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeWorkspace?.name?.ifBlank { stringResource(R.string.app_name) }
                                    ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    },
                    actions = {
                        TeamRoleBadge(
                            role = currentRole,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        MainTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                when (activeTab) {
                    MainTab.AGENDA -> {
                        val hasPatients = successState?.patients?.isNotEmpty() == true
                        val canShowFab = (hasPatients && currentRole.canManageAppointments) ||
                            (!hasPatients && currentRole.canCreatePatient)
                        if (canShowFab) {
                            ExtendedFloatingActionButton(
                                onClick = {
                                    if (hasPatients) openNewAppointmentForm(null)
                                    else openNewPatientForm()
                                },
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = {
                                    Text(
                                        stringResource(
                                            if (hasPatients) R.string.agenda_add_fab
                                            else R.string.patients_add_fab
                                        )
                                    )
                                },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("add_appointment_fab")
                            )
                        }
                    }

                    MainTab.PATIENTS -> {
                        if (currentRole.canCreatePatient) {
                            ExtendedFloatingActionButton(
                                onClick = openNewPatientForm,
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.patients_add_fab)) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("add_patient_fab")
                            )
                        }
                    }

                    else -> Unit
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        MainTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val state = uiState) {
                        ClinicalUiState.Loading -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(36.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.loading_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is ClinicalUiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyStateCard(
                                    icon = Icons.Filled.MedicalServices,
                                    title = "Erreur de synchronisation",
                                    subtitle = state.message
                                )
                            }
                        }

                        is ClinicalUiState.Success -> {
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(200)) togetherWith
                                        fadeOut(animationSpec = tween(160))
                                },
                                label = "main_tab_transition"
                            ) { tab ->
                                when (tab) {
                                    MainTab.AGENDA -> {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            if (incomingInvites.isNotEmpty()) {
                                                IncomingInvitesBanner(
                                                    invites = incomingInvites,
                                                    isBusy = isSaving,
                                                    onAcceptInvite = viewModel::acceptInvite,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                                )
                                            }
                                            AgendaScreen(
                                                patients = state.patients,
                                                treatments = state.treatments,
                                                appointments = state.appointments,
                                                agendaDate = agendaDate,
                                                agendaScope = agendaScope,
                                                typeFilter = agendaTypeFilter,
                                                machineFilter = agendaMachineFilter,
                                                onSelectDate = viewModel::setAgendaDate,
                                                onShiftDate = viewModel::shiftAgendaDate,
                                                onSelectScope = viewModel::setAgendaScope,
                                                onSelectTypeFilter = viewModel::setAgendaTypeFilter,
                                                onSelectMachineFilter = viewModel::setAgendaMachineFilter,
                                                onOpenPatient = viewModel::openPatient,
                                                onAddAppointment = { openNewAppointmentForm(null) },
                                                onEditAppointment = { appt ->
                                                    editingAppointment = appt
                                                    appointmentPreselectedPatientId = null
                                                    showAppointmentDialog = true
                                                },
                                                onUpdateStatus = viewModel::updateAppointmentStatus,
                                                onDeleteAppointment = { appt ->
                                                    viewModel.deleteAppointment(appt.id)
                                                },
                                                canCreateAppointment = currentRole.canManageAppointments,
                                                canEditAppointment = currentRole.canManageAppointments,
                                                canDeleteAppointment = currentRole.canDeleteAppointment,
                                                canUpdateStatus = currentRole.canUpdateAppointmentStatus,
                                                configuredMachines = configuredMachines,
                                                workspaceName = activeWorkspace?.name.orEmpty()
                                                    .ifBlank { "Service de Radiothérapie" },
                                                generatedBy = userName,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    MainTab.PATIENTS -> {
                                        PatientsScreen(
                                            items = state.patientsWithTreatments,
                                            searchQuery = searchQuery,
                                            activeFilter = patientFilter,
                                            activeSort = patientSort,
                                            onSearchQueryChange = viewModel::setSearchQuery,
                                            onFilterChange = viewModel::setPatientFilter,
                                            onCycleSort = viewModel::cyclePatientSort,
                                            onPatientClick = viewModel::openPatient,
                                            onAddPatientClick = openNewPatientForm,
                                            canCreatePatient = currentRole.canCreatePatient
                                        )
                                    }

                                    MainTab.TREATMENTS -> {
                                        TreatmentsOverviewScreen(
                                            patients = state.patients,
                                            treatments = state.treatments,
                                            selectedTechnique = techniqueFilter,
                                            onSelectTechnique = viewModel::setTechniqueFilter,
                                            onOpenPatient = viewModel::openPatient,
                                            onLogSessionToday = viewModel::logSession,
                                            canLogSession = currentRole.canEditTreatmentManualProgress
                                        )
                                    }

                                    MainTab.SUMMARY -> {
                                        ClinicalSummaryScreen(
                                            patients = state.patients,
                                            treatments = state.treatments,
                                            appointments = state.appointments,
                                            userName = userName,
                                            userEmail = userEmail,
                                            currentUserId = currentUserId,
                                            workspace = activeWorkspace,
                                            currentRole = currentRole,
                                            members = teamMembers,
                                            incomingInvites = incomingInvites,
                                            sentInvites = sentInvites,
                                            hasLegacyData = hasLegacyData,
                                            isSaving = isSaving,
                                            isMigrating = isMigrating,
                                            onRenameWorkspace = viewModel::renameWorkspace,
                                            onUpdateScheduleConfig = viewModel::updateScheduleConfig,
                                            onInviteMember = viewModel::inviteTeamMember,
                                            onRevokeInvite = viewModel::revokeInvite,
                                            onAcceptInvite = viewModel::acceptInvite,
                                            onUpdateMemberRole = viewModel::updateMemberRole,
                                            onRemoveMember = viewModel::removeMember,
                                            onMigrateLegacyData = viewModel::migrateLegacyPersonalData,
                                            onSignOut = {
                                                signOutUser(
                                                    credentialManager = credentialManager,
                                                    scope = scope,
                                                    context = context
                                                )
                                            }
                                        )
                                    }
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
private fun tabLabel(tab: MainTab): String = when (tab) {
    MainTab.AGENDA -> stringResource(R.string.nav_agenda)
    MainTab.PATIENTS -> stringResource(R.string.nav_patients)
    MainTab.TREATMENTS -> stringResource(R.string.nav_treatments)
    MainTab.SUMMARY -> stringResource(R.string.nav_summary)
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.AGENDA -> if (selected) Icons.Filled.EventNote else Icons.Outlined.EventNote
    MainTab.PATIENTS -> if (selected) Icons.Filled.People else Icons.Outlined.People
    MainTab.TREATMENTS -> if (selected) Icons.Filled.MedicalServices else Icons.Outlined.MedicalServices
    MainTab.SUMMARY -> if (selected) Icons.Filled.BarChart else Icons.Outlined.BarChart
}
