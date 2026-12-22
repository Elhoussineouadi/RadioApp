package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.Appointment
import com.example.data.AppointmentInput
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.PatientInput
import com.example.data.PatientWithTreatments
import com.example.data.RadiotherapyRepository
import com.example.data.TeamRepository
import com.example.data.TeamRole
import com.example.data.Treatment
import com.example.data.TreatmentInput
import com.example.data.Workspace
import com.example.data.WorkspaceInvite
import com.example.data.WorkspaceMember
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ClinicalUiState {
    data object Loading : ClinicalUiState
    data class Success(
        val patients: List<Patient>,
        val treatments: List<Treatment>,
        val appointments: List<Appointment>,
        val patientsWithTreatments: List<PatientWithTreatments>
    ) : ClinicalUiState

    data class Error(val message: String) : ClinicalUiState
}

enum class PatientFilter {
    ALL,
    IN_PROGRESS,
    COMPLETED
}

enum class PatientSort {
    RECENT,
    NAME_ASC,
    ACTIVE_FIRST
}

enum class AgendaScope {
    DAY,
    UPCOMING,
    ALL
}

enum class MainTab {
    AGENDA,
    PATIENTS,
    TREATMENTS,
    SUMMARY
}

@OptIn(ExperimentalCoroutinesApi::class)
class RadiotherapyViewModel(
    private val repository: RadiotherapyRepository,
    private val teamRepository: TeamRepository,
    val currentUserId: String,
    private val currentUserEmail: String?,
    private val currentUserDisplayName: String?
) : ViewModel() {

    private val _activeWorkspaceId = MutableStateFlow<String?>(null)
    private val _bootstrapError = MutableStateFlow<String?>(null)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _patientFilter = MutableStateFlow(PatientFilter.ALL)
    val patientFilter: StateFlow<PatientFilter> = _patientFilter.asStateFlow()

    private val _patientSort = MutableStateFlow(PatientSort.RECENT)
    val patientSort: StateFlow<PatientSort> = _patientSort.asStateFlow()

    private val _techniqueFilter = MutableStateFlow<String?>(null)
    val techniqueFilter: StateFlow<String?> = _techniqueFilter.asStateFlow()

    private val _agendaDate = MutableStateFlow(ClinicalDateUtils.todayIso())
    val agendaDate: StateFlow<String> = _agendaDate.asStateFlow()

    private val _agendaScope = MutableStateFlow(AgendaScope.DAY)
    val agendaScope: StateFlow<AgendaScope> = _agendaScope.asStateFlow()

    private val _agendaTypeFilter = MutableStateFlow<AppointmentType?>(null)
    val agendaTypeFilter: StateFlow<AppointmentType?> = _agendaTypeFilter.asStateFlow()

    private val _agendaMachineFilter = MutableStateFlow<String?>(null)
    val agendaMachineFilter: StateFlow<String?> = _agendaMachineFilter.asStateFlow()

    private val _selectedPatientId = MutableStateFlow<String?>(null)
    val selectedPatientId: StateFlow<String?> = _selectedPatientId.asStateFlow()

    private val _activeTab = MutableStateFlow(MainTab.AGENDA)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _hasLegacyData = MutableStateFlow(false)
    val hasLegacyData: StateFlow<Boolean> = _hasLegacyData.asStateFlow()

    private val _isMigrating = MutableStateFlow(false)
    val isMigrating: StateFlow<Boolean> = _isMigrating.asStateFlow()

    init {
        bootstrapWorkspace()
    }

    fun bootstrapWorkspace() {
        viewModelScope.launch {
            _bootstrapError.value = null
            val result = teamRepository.resolveOrBootstrapWorkspace(
                userId = currentUserId,
                userEmail = currentUserEmail,
                userDisplayName = currentUserDisplayName
            )
            result.onSuccess { wsId ->
                _activeWorkspaceId.value = wsId
                _hasLegacyData.value = teamRepository.hasLegacyPersonalData(currentUserId)
            }.onFailure { err ->
                if (BuildConfig.DEBUG) Log.w(TAG, "Failed to bootstrap workspace: ${err.javaClass.simpleName}")
                _bootstrapError.value = err.message ?: "Impossible d'initialiser l'espace d'équipe."
            }
        }
    }

    val activeWorkspace: StateFlow<Workspace?> = _activeWorkspaceId
        .flatMapLatest { wsId ->
            if (wsId.isNullOrBlank()) flowOf(null) else teamRepository.observeWorkspace(wsId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    val teamMembers: StateFlow<List<WorkspaceMember>> = _activeWorkspaceId
        .flatMapLatest { wsId ->
            if (wsId.isNullOrBlank()) flowOf(emptyList())
            else teamRepository.observeMembers(wsId).catch { emit(emptyList()) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    // Fail-closed: default to VIEWER until verified member role is loaded from Firestore
    val currentRole: StateFlow<TeamRole> = teamMembers
        .map { members ->
            members.firstOrNull { it.uid == currentUserId }?.resolvedRole() ?: TeamRole.VIEWER
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = TeamRole.VIEWER
        )

    val incomingInvites: StateFlow<List<WorkspaceInvite>> =
        teamRepository.observePendingInvitesForEmail(currentUserEmail)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList()
            )

    val sentInvites: StateFlow<List<WorkspaceInvite>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null || ws.id.isBlank()) flowOf(emptyList())
            else teamRepository.observeSentInvites(ws.id, currentUserId, ws.ownerUid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val uiState: StateFlow<ClinicalUiState> = combine(
        _activeWorkspaceId,
        _bootstrapError
    ) { wsId, error -> wsId to error }
        .flatMapLatest { (wsId, bootstrapErr) ->
            when {
                bootstrapErr != null -> flowOf(ClinicalUiState.Error(bootstrapErr))
                wsId.isNullOrBlank() -> flowOf(ClinicalUiState.Loading)
                else -> combine(
                    repository.observePatients(wsId),
                    repository.observeTreatments(wsId),
                    repository.observeAppointments(wsId)
                ) { patients, treatments, appointments ->
                    val treatmentsByPatient = treatments.groupBy { it.patientId }
                    val appointmentsByPatient = appointments.groupBy { it.patientId }
                    val combined = patients.map { patient ->
                        PatientWithTreatments(
                            patient = patient,
                            treatments = treatmentsByPatient[patient.id].orEmpty(),
                            appointments = appointmentsByPatient[patient.id].orEmpty()
                        )
                    }
                    ClinicalUiState.Success(
                        patients = patients,
                        treatments = treatments,
                        appointments = appointments,
                        patientsWithTreatments = combined
                    ) as ClinicalUiState
                }.catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    if (BuildConfig.DEBUG) Log.w(TAG, "Error observing workspace radiotherapy records: ${rootError.javaClass.simpleName}")
                    emit(
                        ClinicalUiState.Error(
                            rootError.message ?: "Impossible de charger les données de l'équipe."
                        )
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = ClinicalUiState.Loading
        )

    private fun requireActiveWorkspaceId(): String? {
        val wsId = _activeWorkspaceId.value
        if (wsId.isNullOrBlank()) {
            _snackbarMessage.value = "Espace d'équipe en cours de chargement."
            return null
        }
        return wsId
    }

    private fun denyPermission(actionLabel: String) {
        _snackbarMessage.value = "Permission refusée (${currentRole.value.shortLabel}) : $actionLabel."
    }

    // ─── Filters & Navigation ─────────────────────────────────────────────────
    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setPatientFilter(filter: PatientFilter) { _patientFilter.value = filter }

    fun cyclePatientSort() {
        val entries = PatientSort.entries
        val nextIndex = (entries.indexOf(_patientSort.value) + 1) % entries.size
        _patientSort.value = entries[nextIndex]
    }

    fun setTechniqueFilter(technique: String?) { _techniqueFilter.value = technique }

    fun setAgendaDate(dateIso: String) {
        if (ClinicalDateUtils.isValidIsoDate(dateIso)) {
            _agendaDate.value = dateIso
            _agendaScope.value = AgendaScope.DAY
        }
    }

    fun shiftAgendaDate(daysDelta: Int) {
        _agendaDate.value = ClinicalDateUtils.shiftIsoDate(_agendaDate.value, daysDelta)
        _agendaScope.value = AgendaScope.DAY
    }

    fun setAgendaScope(scope: AgendaScope) { _agendaScope.value = scope }
    fun setAgendaTypeFilter(type: AppointmentType?) { _agendaTypeFilter.value = type }
    fun setAgendaMachineFilter(machine: String?) { _agendaMachineFilter.value = machine }
    fun selectTab(tab: MainTab) { _activeTab.value = tab }
    fun openPatient(patientId: String) { _selectedPatientId.value = patientId }
    fun closePatientDetail() { _selectedPatientId.value = null }
    fun clearSnackbar() { _snackbarMessage.value = null }

    // ─── Team & Workspace Actions ─────────────────────────────────────────────
    fun renameWorkspace(newName: String) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("renommer le service")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            _isSaving.value = true
            val result = teamRepository.renameWorkspace(wsId, newName)
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = "Nom du service mis à jour."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de renommer le service."
            }
        }
    }

    fun updateScheduleConfig(
        machines: List<String>,
        timeSlots: List<String>,
        onComplete: (Boolean) -> Unit
    ) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("configurer les machines et créneaux")
            onComplete(false)
            return
        }
        val wsId = requireActiveWorkspaceId() ?: run { onComplete(false); return }
        viewModelScope.launch {
            _isSaving.value = true
            val result = teamRepository.updateWorkspaceScheduleConfig(wsId, machines, timeSlots)
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = "Machines et créneaux horaires mis à jour."
                onComplete(true)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible d'enregistrer la configuration."
                onComplete(false)
            }
        }
    }

    fun inviteTeamMember(email: String, role: TeamRole, onComplete: (Boolean) -> Unit) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("inviter un membre")
            onComplete(false)
            return
        }
        val ws = activeWorkspace.value
        if (ws == null) {
            _snackbarMessage.value = "Espace d'équipe introuvable."
            onComplete(false)
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = teamRepository.inviteMember(
                workspace = ws,
                inviterUid = currentUserId,
                inviterName = currentUserDisplayName.orEmpty(),
                rawEmail = email,
                role = role
            )
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = "Invitation envoyée à ${email.trim()} (${role.shortLabel})."
                onComplete(true)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible d'envoyer l'invitation."
                onComplete(false)
            }
        }
    }

    fun revokeInvite(inviteId: String) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("révoquer une invitation")
            return
        }
        viewModelScope.launch {
            teamRepository.revokeInvite(inviteId).onSuccess {
                _snackbarMessage.value = "Invitation révoquée."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de révoquer l'invitation."
            }
        }
    }

    fun acceptInvite(invite: WorkspaceInvite) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = teamRepository.acceptInvite(
                invite = invite,
                userId = currentUserId,
                userEmail = currentUserEmail,
                userDisplayName = currentUserDisplayName
            )
            _isSaving.value = false
            result.onSuccess { newWsId ->
                _selectedPatientId.value = null
                _activeWorkspaceId.value = newWsId
                _snackbarMessage.value =
                    "Vous avez rejoint « ${invite.workspaceName} » (${invite.resolvedRole().shortLabel})."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible d'accepter l'invitation."
            }
        }
    }

    fun updateMemberRole(member: WorkspaceMember, newRole: TeamRole) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("modifier les permissions")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            teamRepository.updateMemberRole(wsId, member, newRole).onSuccess {
                _snackbarMessage.value = "${member.displayName} → ${newRole.shortLabel}."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de modifier le rôle."
            }
        }
    }

    fun removeMember(member: WorkspaceMember) {
        if (!currentRole.value.canManageTeam) {
            denyPermission("retirer un membre")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            teamRepository.removeMember(wsId, member.uid).onSuccess {
                _snackbarMessage.value = "${member.displayName} retiré de l'équipe."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de retirer ce membre."
            }
        }
    }

    fun migrateLegacyPersonalData() {
        if (!currentRole.value.canManageTeam) {
            denyPermission("importer des dossiers")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            _isMigrating.value = true
            val result = teamRepository.migrateLegacyPersonalData(currentUserId, wsId)
            _isMigrating.value = false
            result.onSuccess { count ->
                _hasLegacyData.value = false
                _snackbarMessage.value = if (count > 0) {
                    "$count élément(s) importé(s) dans l'espace d'équipe."
                } else {
                    "Tous vos anciens dossiers sont déjà présents."
                }
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de l'importation."
            }
        }
    }

    // ─── Clinical CRUD (Role-Gated + Enforced by Firestore Rules) ─────────────
    fun savePatient(
        existingPatientId: String?,
        input: PatientInput,
        onComplete: (String?) -> Unit
    ) {
        val allowed = if (existingPatientId == null) currentRole.value.canCreatePatient else currentRole.value.canEditPatient
        if (!allowed) {
            denyPermission("modifier les dossiers patients")
            onComplete(null)
            return
        }
        val wsId = requireActiveWorkspaceId() ?: run { onComplete(null); return }
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingPatientId == null) {
                repository.createPatient(wsId, input)
            } else {
                repository.updatePatient(wsId, existingPatientId, input).map { existingPatientId }
            }
            _isSaving.value = false
            result.onSuccess { savedId ->
                _snackbarMessage.value = if (existingPatientId == null) {
                    "Patient ajouté avec succès."
                } else {
                    "Dossier patient mis à jour."
                }
                onComplete(savedId)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de l'enregistrement du patient."
                onComplete(null)
            }
        }
    }

    fun deletePatient(
        patientId: String,
        treatmentIds: List<String>,
        appointmentIds: List<String>,
        onDeleted: () -> Unit
    ) {
        if (!currentRole.value.canDeletePatient) {
            denyPermission("supprimer un dossier patient")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deletePatientWithRelated(wsId, patientId, treatmentIds, appointmentIds)
            _isSaving.value = false
            result.onSuccess {
                _selectedPatientId.value = null
                _snackbarMessage.value = "Dossier patient supprimé."
                onDeleted()
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de la suppression."
            }
        }
    }

    fun saveTreatment(
        existingTreatmentId: String?,
        patientId: String,
        input: TreatmentInput,
        onComplete: (Boolean) -> Unit
    ) {
        val allowed = if (existingTreatmentId == null) {
            currentRole.value.canCreateTreatment
        } else {
            currentRole.value.canEditTreatmentProtocol
        }
        if (!allowed) {
            denyPermission("modifier une prescription")
            onComplete(false)
            return
        }
        val wsId = requireActiveWorkspaceId() ?: run { onComplete(false); return }
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingTreatmentId == null) {
                repository.createTreatment(wsId, patientId, input).map { Unit }
            } else {
                repository.updateTreatment(wsId, existingTreatmentId, input)
            }
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = if (existingTreatmentId == null) {
                    "Localisation ajoutée."
                } else {
                    "Localisation mise à jour."
                }
                onComplete(true)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de l'enregistrement du traitement."
                onComplete(false)
            }
        }
    }

    fun logSession(treatment: Treatment, dateIso: String = ClinicalDateUtils.todayIso()) {
        if (!currentRole.value.canLogSession) {
            denyPermission("valider une séance")
            return
        }
        if (treatment.fractionsCompleted >= treatment.fractionsPlanned) {
            _snackbarMessage.value = "Toutes les fractions prévues sont déjà effectuées."
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            val nextFractions = (treatment.fractionsCompleted + 1L)
                .coerceAtMost(treatment.fractionsPlanned)
            val updatedDates = (treatment.sessionDates + dateIso)
                .filter { ClinicalDateUtils.isValidIsoDate(it) }
                .sorted()
                .take(100)
            val updatedEndDate = if (treatment.endDate.isBlank() || dateIso > treatment.endDate) {
                dateIso
            } else {
                treatment.endDate
            }
            repository.updateTreatmentProgress(
                workspaceId = wsId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = updatedEndDate
            ).onSuccess {
                _snackbarMessage.value =
                    "Séance $nextFractions/${treatment.fractionsPlanned} enregistrée (${ClinicalDateUtils.formatDisplayDate(dateIso)})."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible d'enregistrer la séance."
            }
        }
    }

    fun decrementSession(treatment: Treatment) {
        if (!currentRole.value.canEditTreatmentManualProgress) {
            denyPermission("corriger les séances")
            return
        }
        if (treatment.fractionsCompleted <= 0L) return
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            val nextFractions = (treatment.fractionsCompleted - 1L).coerceAtLeast(0L)
            val updatedDates = if (treatment.sessionDates.isNotEmpty() &&
                treatment.sessionDates.size.toLong() > nextFractions
            ) {
                treatment.sessionDates.dropLast(1)
            } else {
                treatment.sessionDates
            }
            repository.updateTreatmentProgress(
                workspaceId = wsId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = treatment.endDate
            ).onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de modifier les fractions."
            }
        }
    }

    fun removeSessionDate(treatment: Treatment, indexToRemove: Int) {
        if (!currentRole.value.canEditTreatmentManualProgress) {
            denyPermission("retirer une date de séance")
            return
        }
        if (indexToRemove !in treatment.sessionDates.indices) return
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            val updatedDates = treatment.sessionDates.filterIndexed { idx, _ -> idx != indexToRemove }
            val nextFractions = (treatment.fractionsCompleted - 1L).coerceAtLeast(0L)
            repository.updateTreatmentProgress(
                workspaceId = wsId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = updatedDates.lastOrNull() ?: treatment.endDate
            ).onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de supprimer la date."
            }
        }
    }

    fun deleteTreatment(treatmentId: String) {
        if (!currentRole.value.canDeleteTreatment) {
            denyPermission("supprimer une localisation")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteTreatment(wsId, treatmentId)
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = "Localisation supprimée."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de supprimer la localisation."
            }
        }
    }

    fun saveAppointment(
        existingAppointmentId: String?,
        input: AppointmentInput,
        onComplete: (Boolean) -> Unit
    ) {
        if (!currentRole.value.canManageAppointments) {
            denyPermission("planifier ou modifier un RDV")
            onComplete(false)
            return
        }
        val wsId = requireActiveWorkspaceId() ?: run { onComplete(false); return }
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingAppointmentId == null) {
                repository.createAppointment(wsId, input).map { Unit }
            } else {
                repository.updateAppointment(wsId, existingAppointmentId, input)
            }
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = if (existingAppointmentId == null) {
                    "Rendez-vous planifié (${ClinicalDateUtils.formatDisplayDate(input.date)} à ${input.timeSlot})."
                } else {
                    "Rendez-vous mis à jour."
                }
                onComplete(true)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de l'enregistrement du rendez-vous."
                onComplete(false)
            }
        }
    }

    fun saveAppointmentSeries(
        inputs: List<AppointmentInput>,
        onComplete: (Boolean) -> Unit
    ) {
        if (!currentRole.value.canManageAppointments) {
            denyPermission("planifier une série de séances")
            onComplete(false)
            return
        }
        val wsId = requireActiveWorkspaceId() ?: run { onComplete(false); return }
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createAppointmentSeries(wsId, inputs)
            _isSaving.value = false
            result.onSuccess { count ->
                val first = inputs.firstOrNull()
                val last = inputs.lastOrNull()
                val range = if (first != null && last != null && first.date != last.date) {
                    " (${ClinicalDateUtils.formatShortDate(first.date)} → ${ClinicalDateUtils.formatShortDate(last.date)})"
                } else {
                    ""
                }
                _snackbarMessage.value = "$count séances planifiées$range."
                onComplete(true)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Erreur lors de la planification de la série."
                onComplete(false)
            }
        }
    }

    fun updateAppointmentStatus(
        appointment: Appointment,
        newStatus: AppointmentStatus,
        linkedTreatment: Treatment? = null
    ) {
        if (!currentRole.value.canUpdateAppointmentStatus) {
            denyPermission("changer le statut d'un RDV")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            val result = repository.updateAppointmentStatus(wsId, appointment.id, newStatus)
            result.onSuccess {
                val shouldLogFraction = newStatus == AppointmentStatus.TERMINE &&
                    appointment.resolvedStatus() != AppointmentStatus.TERMINE &&
                    appointment.resolvedType() == AppointmentType.SEANCE &&
                    linkedTreatment != null &&
                    linkedTreatment.fractionsCompleted < linkedTreatment.fractionsPlanned &&
                    currentRole.value.canLogSession

                if (shouldLogFraction && linkedTreatment != null) {
                    val nextFractions = (linkedTreatment.fractionsCompleted + 1L)
                        .coerceAtMost(linkedTreatment.fractionsPlanned)
                    val updatedDates = (linkedTreatment.sessionDates + appointment.date)
                        .filter { ClinicalDateUtils.isValidIsoDate(it) }
                        .sorted()
                        .take(100)
                    val updatedEnd = if (linkedTreatment.endDate.isBlank() || appointment.date > linkedTreatment.endDate) {
                        appointment.date
                    } else {
                        linkedTreatment.endDate
                    }
                    repository.updateTreatmentProgress(
                        workspaceId = wsId,
                        treatment = linkedTreatment,
                        newFractionsCompleted = nextFractions,
                        newSessionDates = updatedDates,
                        newEndDate = updatedEnd
                    )
                    _snackbarMessage.value =
                        "RDV effectué — Séance $nextFractions/${linkedTreatment.fractionsPlanned} comptabilisée."
                } else {
                    _snackbarMessage.value = "Statut mis à jour : ${newStatus.label}."
                }
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de modifier le statut du rendez-vous."
            }
        }
    }

    fun deleteAppointment(appointmentId: String) {
        if (!currentRole.value.canDeleteAppointment) {
            denyPermission("supprimer un RDV")
            return
        }
        val wsId = requireActiveWorkspaceId() ?: return
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteAppointment(wsId, appointmentId)
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = "Rendez-vous supprimé."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de supprimer le rendez-vous."
            }
        }
    }

    private companion object {
        const val TAG = "RadiotherapyVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
