package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.PatientWithTreatments
import com.example.data.RadiotherapyRepository
import com.example.data.Treatment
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
        val patientsWithTreatments: List<PatientWithTreatments>
    ) : ClinicalUiState

    data class Error(val message: String) : ClinicalUiState
}

enum class PatientFilter {
    ALL,
    IN_PROGRESS,
    COMPLETED
}

enum class MainTab {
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

    private val _techniqueFilter = MutableStateFlow<String?>(null)
    val techniqueFilter: StateFlow<String?> = _techniqueFilter.asStateFlow()

    private val _selectedPatientId = MutableStateFlow<String?>(null)
    val selectedPatientId: StateFlow<String?> = _selectedPatientId.asStateFlow()

    private val _activeTab = MutableStateFlow(MainTab.PATIENTS)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    val uiState: StateFlow<ClinicalUiState> = combine(
        repository.observePatients(currentUserId),
        repository.observeTreatments(currentUserId)
    ) { patients, treatments ->
        val treatmentsByPatient = treatments.groupBy { it.patientId }
        val combined = patients.map { patient ->
            PatientWithTreatments(
                patient = patient,
                treatments = treatmentsByPatient[patient.id].orEmpty()
            )
        }
        ClinicalUiState.Success(
            patients = patients,
            treatments = treatments,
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
                    rootError.message ?: "Impossible de charger les dossiers cliniques."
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

    fun setTechniqueFilter(technique: String?) {
        _techniqueFilter.value = technique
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
        nom: String,
        prenom: String,
        origine: String,
        dossierNumber: String,
        notes: String,
        onComplete: (String?) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingPatientId == null) {
                repository.createPatient(
                    userId = currentUserId,
                    nom = nom,
                    prenom = prenom,
                    origine = origine,
                    dossierNumber = dossierNumber,
                    notes = notes
                )
            } else {
                repository.updatePatient(
                    userId = currentUserId,
                    patientId = existingPatientId,
                    nom = nom,
                    prenom = prenom,
                    origine = origine,
                    dossierNumber = dossierNumber,
                    notes = notes
                ).map { existingPatientId }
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

    fun deletePatient(patientId: String, treatmentIds: List<String>, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deletePatientWithTreatments(
                userId = currentUserId,
                patientId = patientId,
                treatmentIds = treatmentIds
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
        localisation: String,
        technique: String,
        doseTotalGy: Double,
        fractionsCompleted: Long,
        fractionsPlanned: Long,
        startDate: String,
        endDate: String,
        sessionDates: List<String>,
        notes: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingTreatmentId == null) {
                repository.createTreatment(
                    userId = currentUserId,
                    patientId = patientId,
                    localisation = localisation,
                    technique = technique,
                    doseTotalGy = doseTotalGy,
                    fractionsCompleted = fractionsCompleted,
                    fractionsPlanned = fractionsPlanned,
                    startDate = startDate,
                    endDate = endDate,
                    sessionDates = sessionDates,
                    notes = notes
                ).map { Unit }
            } else {
                repository.updateTreatment(
                    userId = currentUserId,
                    treatmentId = existingTreatmentId,
                    localisation = localisation,
                    technique = technique,
                    doseTotalGy = doseTotalGy,
                    fractionsCompleted = fractionsCompleted,
                    fractionsPlanned = fractionsPlanned,
                    startDate = startDate,
                    endDate = endDate,
                    sessionDates = sessionDates,
                    notes = notes
                )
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
            val result = repository.updateTreatmentProgress(
                userId = currentUserId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = treatment.endDate
            )
            result.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Impossible de modifier les fractions."
            }
        }
    }

    fun removeSessionDate(treatment: Treatment, indexToRemove: Int) {
        if (indexToRemove !in treatment.sessionDates.indices) return
        viewModelScope.launch {
            val updatedDates = treatment.sessionDates.filterIndexed { idx, _ -> idx != indexToRemove }
            val nextFractions = if (treatment.fractionsCompleted > 0L) {
                (treatment.fractionsCompleted - 1L).coerceAtLeast(0L)
            } else {
                0L
            }
            val result = repository.updateTreatmentProgress(
                userId = currentUserId,
                treatment = treatment,
                newFractionsCompleted = nextFractions,
                newSessionDates = updatedDates,
                newEndDate = updatedDates.lastOrNull() ?: treatment.endDate
            )
            result.onFailure { err ->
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

    private companion object {
        const val TAG = "RadiotherapyVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
