package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Appointment
import com.example.data.AppointmentInput
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.PatientInput
import com.example.data.PatientWithTreatments
import com.example.data.RadiotherapyRepository
import com.example.data.Treatment
import com.example.data.TreatmentInput
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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

class RadiotherapyViewModel(
    private val repository: RadiotherapyRepository,
    private val currentUserId: String
) : ViewModel() {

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

    val uiState: StateFlow<ClinicalUiState> = combine(
        repository.observePatients(currentUserId),
        repository.observeTreatments(currentUserId),
        repository.observeAppointments(currentUserId)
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
    }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing radiotherapy records", rootError)
            emit(
                ClinicalUiState.Error(
                    rootError.message ?: "Impossible de charger les données du service."
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = ClinicalUiState.Loading
        )

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setPatientFilter(filter: PatientFilter) {
        _patientFilter.value = filter
    }

    fun cyclePatientSort() {
        val entries = PatientSort.entries
        val nextIndex = (entries.indexOf(_patientSort.value) + 1) % entries.size
        _patientSort.value = entries[nextIndex]
    }

    fun setTechniqueFilter(technique: String?) {
        _techniqueFilter.value = technique
    }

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

    fun setAgendaScope(scope: AgendaScope) {
        _agendaScope.value = scope
    }

    fun setAgendaTypeFilter(type: AppointmentType?) {
        _agendaTypeFilter.value = type
    }

    fun setAgendaMachineFilter(machine: String?) {
        _agendaMachineFilter.value = machine
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
    }

    fun openPatient(patientId: String) {
        _selectedPatientId.value = patientId
    }

    fun closePatientDetail() {
        _selectedPatientId.value = null
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun savePatient(
        existingPatientId: String?,
        input: PatientInput,
        onComplete: (String?) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingPatientId == null) {
                repository.createPatient(currentUserId, input)
            } else {
                repository.updatePatient(currentUserId, existingPatientId, input)
                    .map { existingPatientId }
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
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deletePatientWithRelated(
                currentUserId,
                patientId,
                treatmentIds,
                appointmentIds
            )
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
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingTreatmentId == null) {
                repository.createTreatment(currentUserId, patientId, input).map { Unit }
            } else {
                repository.updateTreatment(currentUserId, existingTreatmentId, input)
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
        if (treatment.fractionsCompleted >= treatment.fractionsPlanned) {
            _snackbarMessage.value = "Toutes les fractions prévues sont déjà effectuées."
            return
        }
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
            val result = repository.updateTreatmentProgress(
                userId = currentUserId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = updatedEndDate
            )
            result.onSuccess {
                _snackbarMessage.value =
                    "Séance $nextFractions/${treatment.fractionsPlanned} enregistrée (${ClinicalDateUtils.formatDisplayDate(dateIso)})."
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible d'enregistrer la séance."
            }
        }
    }

    fun decrementSession(treatment: Treatment) {
        if (treatment.fractionsCompleted <= 0L) return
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
                userId = currentUserId,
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
        if (indexToRemove !in treatment.sessionDates.indices) return
        viewModelScope.launch {
            val updatedDates = treatment.sessionDates.filterIndexed { idx, _ -> idx != indexToRemove }
            val nextFractions = (treatment.fractionsCompleted - 1L).coerceAtLeast(0L)
            repository.updateTreatmentProgress(
                userId = currentUserId,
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
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteTreatment(currentUserId, treatmentId)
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
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingAppointmentId == null) {
                repository.createAppointment(currentUserId, input).map { Unit }
            } else {
                repository.updateAppointment(currentUserId, existingAppointmentId, input)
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

    fun updateAppointmentStatus(
        appointment: Appointment,
        newStatus: AppointmentStatus,
        linkedTreatment: Treatment? = null
    ) {
        viewModelScope.launch {
            val result = repository.updateAppointmentStatus(currentUserId, appointment.id, newStatus)
            result.onSuccess {
                val shouldLogFraction = newStatus == AppointmentStatus.TERMINE &&
                    appointment.resolvedStatus() != AppointmentStatus.TERMINE &&
                    appointment.resolvedType() == AppointmentType.SEANCE &&
                    linkedTreatment != null &&
                    linkedTreatment.fractionsCompleted < linkedTreatment.fractionsPlanned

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
                        userId = currentUserId,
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
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteAppointment(currentUserId, appointmentId)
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
