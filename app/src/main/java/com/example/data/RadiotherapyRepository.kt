package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RadiotherapyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSignedInUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Utilisateur non connecté.")

    private fun patientsCollection(workspaceId: String): CollectionReference =
        db.collection("workspaces").document(workspaceId).collection("patients")

    private fun treatmentsCollection(workspaceId: String): CollectionReference =
        db.collection("workspaces").document(workspaceId).collection("treatments")

    private fun appointmentsCollection(workspaceId: String): CollectionReference =
        db.collection("workspaces").document(workspaceId).collection("appointments")

    private fun <T : Any> observeWorkspaceCollection(
        workspaceId: String,
        collectionName: String,
        clazz: Class<T>,
        sorter: (List<T>) -> List<T>
    ): Flow<List<T>> = flow {
        val uid = requireSignedInUid()
        val path = "workspaces/$workspaceId/$collectionName"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection(collectionName)
                .snapshots()
                .map { snapshot ->
                    sorter(snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    private suspend inline fun <T> runWrite(
        operationType: OperationType,
        initialPath: String,
        block: (onPathResolved: (String) -> Unit) -> T
    ): Result<T> {
        var resolvedPath = initialPath
        return try {
            Result.success(block { resolvedPath = it })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, operationType, resolvedPath)
            Result.failure(e)
        }
    }

    private fun validateAndBuildPatientFields(input: PatientInput): Map<String, Any> {
        val cleanNom = ClinicalInputValidators.collapseSpaces(input.nom)
        val cleanPrenom = ClinicalInputValidators.collapseSpaces(input.prenom)
        val cleanOrigine = ClinicalInputValidators.collapseSpaces(input.origine)
        val cleanDossier = input.dossierNumber.trim().uppercase()
        val cleanPhone = input.phone.trim()
        val cleanSecondaryPhone = input.secondaryPhone.trim()
        val cleanNotes = ClinicalInputValidators.stripControlChars(input.notes).trim()

        require(ClinicalInputValidators.isValidPersonName(cleanNom)) {
            "Nom invalide : lettres uniquement (1 à 80 caractères)."
        }
        require(ClinicalInputValidators.isValidPersonName(cleanPrenom)) {
            "Prénom invalide : lettres uniquement (1 à 80 caractères)."
        }
        require(ClinicalInputValidators.isValidOptionalOrigin(cleanOrigine)) {
            "Origine invalide : lettres uniquement (max 100 caractères)."
        }
        require(ClinicalInputValidators.isValidOptionalDossier(cleanDossier)) {
            "N° de dossier invalide (lettres, chiffres, - ou / uniquement, max 40)."
        }
        require(ClinicalInputValidators.isValidOptionalPhone(cleanPhone)) {
            "Téléphone invalide : 8 à 15 chiffres uniquement."
        }
        require(ClinicalInputValidators.isValidOptionalPhone(cleanSecondaryPhone)) {
            "Téléphone secondaire invalide : 8 à 15 chiffres uniquement."
        }
        require(cleanNotes.length <= ClinicalInputValidators.MAX_NOTES_LENGTH) {
            "Remarques trop longues (max 500 caractères)."
        }

        return mapOf(
            "nom" to cleanNom,
            "prenom" to cleanPrenom,
            "origine" to cleanOrigine,
            "dossierNumber" to cleanDossier,
            "phone" to cleanPhone,
            "secondaryPhone" to cleanSecondaryPhone,
            "careStage" to input.careStage.code,
            "notes" to cleanNotes
        )
    }

    private fun validateAndBuildTreatmentFields(input: TreatmentInput): Map<String, Any> {
        val cleanLoc = ClinicalInputValidators.collapseSpaces(input.localisation)
        val cleanTech = ClinicalInputValidators.collapseSpaces(input.technique)
        val cleanStart = input.startDate.trim()
        val cleanEnd = input.endDate.trim()
        val cleanNotes = ClinicalInputValidators.stripControlChars(input.notes).trim()
        val cleanSessions = input.sessionDates
            .map { it.trim() }
            .filter { ClinicalDateUtils.isValidIsoDate(it) }
            .sorted()
            .take(100)

        require(ClinicalInputValidators.isValidLocalisation(cleanLoc)) {
            "Localisation invalide (lettres, chiffres et / uniquement)."
        }
        require(ClinicalInputValidators.isValidTechnique(cleanTech)) {
            "Technique invalide (lettres, chiffres et - uniquement)."
        }
        require(input.doseTotalGy > 0.0 && input.doseTotalGy <= 200.0) {
            "Dose totale invalide (0.1 à 200 Gy)."
        }
        require(input.fractionsPlanned in 1L..100L) {
            "Fractions prévues invalides (1 à 100)."
        }
        require(input.fractionsCompleted in 0L..input.fractionsPlanned) {
            "Fractions effectuées invalides."
        }
        require(ClinicalDateUtils.isValidIsoDate(cleanStart)) { "Date de début invalide." }
        require(cleanEnd.isEmpty() || ClinicalDateUtils.isValidIsoDate(cleanEnd)) {
            "Date de fin invalide."
        }
        require(cleanNotes.length <= ClinicalInputValidators.MAX_NOTES_LENGTH) {
            "Notes trop longues (max 500 caractères)."
        }

        return mapOf(
            "localisation" to cleanLoc,
            "technique" to cleanTech,
            "doseTotalGy" to input.doseTotalGy,
            "fractionsCompleted" to input.fractionsCompleted,
            "fractionsPlanned" to input.fractionsPlanned,
            "startDate" to cleanStart,
            "endDate" to cleanEnd,
            "sessionDates" to cleanSessions,
            "notes" to cleanNotes
        )
    }

    private fun validateAndBuildAppointmentFields(input: AppointmentInput): Map<String, Any> {
        val cleanDate = input.date.trim()
        val cleanTime = input.timeSlot.trim()
        val cleanRoom = ClinicalInputValidators.collapseSpaces(input.machineOrRoom)
        val cleanTreatmentId = input.treatmentId.trim()
        val cleanNotes = ClinicalInputValidators.stripControlChars(input.notes).trim()

        require(ClinicalDateUtils.isValidIsoDate(cleanDate)) { "Date du rendez-vous invalide." }
        require(ClinicalDateUtils.isValidTimeSlot(cleanTime)) { "Heure invalide (format HH:mm)." }
        require(ClinicalInputValidators.isValidRoomName(cleanRoom)) {
            "Salle ou accélérateur invalide (lettres, chiffres et parenthèses uniquement)."
        }
        require(cleanNotes.length <= ClinicalInputValidators.MAX_NOTES_LENGTH) {
            "Consignes trop longues (max 500 caractères)."
        }

        return mapOf(
            "treatmentId" to cleanTreatmentId,
            "date" to cleanDate,
            "timeSlot" to cleanTime,
            "type" to input.type.code,
            "machineOrRoom" to cleanRoom,
            "status" to input.status.code,
            "notes" to cleanNotes
        )
    }

    fun observePatients(workspaceId: String): Flow<List<Patient>> =
        observeWorkspaceCollection(
            workspaceId = workspaceId,
            collectionName = "patients",
            clazz = Patient::class.java
        ) { list ->
            list.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeTreatments(workspaceId: String): Flow<List<Treatment>> =
        observeWorkspaceCollection(
            workspaceId = workspaceId,
            collectionName = "treatments",
            clazz = Treatment::class.java
        ) { list ->
            list.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAppointments(workspaceId: String): Flow<List<Appointment>> =
        observeWorkspaceCollection(
            workspaceId = workspaceId,
            collectionName = "appointments",
            clazz = Appointment::class.java
        ) { list ->
            list.sortedWith(compareBy<Appointment> { it.date }.thenBy { it.timeSlot })
        }

    suspend fun createPatient(workspaceId: String, input: PatientInput): Result<String> =
        runWrite(OperationType.CREATE, "workspaces/$workspaceId/patients") { setPath ->
            val uid = requireSignedInUid()
            val fields = validateAndBuildPatientFields(input)
            val docRef = patientsCollection(workspaceId).document()
            setPath(docRef.path)
            val payload = fields + mapOf(
                "userId" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            docRef.id
        }

    suspend fun updatePatient(
        workspaceId: String,
        patientId: String,
        input: PatientInput
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "workspaces/$workspaceId/patients/$patientId") { setPath ->
            requireSignedInUid()
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val fields = validateAndBuildPatientFields(input)
            val docRef = patientsCollection(workspaceId).document(patientId)
            setPath(docRef.path)
            docRef.update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }

    suspend fun deletePatientWithRelated(
        workspaceId: String,
        patientId: String,
        treatmentIds: List<String>,
        appointmentIds: List<String>
    ): Result<Unit> =
        runWrite(OperationType.DELETE, "workspaces/$workspaceId/patients/$patientId") {
            requireSignedInUid()
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val batch = db.batch()
            treatmentIds.filter { it.isNotBlank() }.forEach { trId ->
                batch.delete(treatmentsCollection(workspaceId).document(trId))
            }
            appointmentIds.filter { it.isNotBlank() }.forEach { rdvId ->
                batch.delete(appointmentsCollection(workspaceId).document(rdvId))
            }
            batch.delete(patientsCollection(workspaceId).document(patientId))
            batch.commit().await()
        }

    suspend fun createTreatment(
        workspaceId: String,
        patientId: String,
        input: TreatmentInput
    ): Result<String> =
        runWrite(OperationType.CREATE, "workspaces/$workspaceId/treatments") { setPath ->
            val uid = requireSignedInUid()
            require(patientId.isNotBlank()) { "Patient requis." }
            val fields = validateAndBuildTreatmentFields(input)
            val docRef = treatmentsCollection(workspaceId).document()
            setPath(docRef.path)
            val payload = fields + mapOf(
                "userId" to uid,
                "patientId" to patientId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            docRef.id
        }

    suspend fun updateTreatment(
        workspaceId: String,
        treatmentId: String,
        input: TreatmentInput
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "workspaces/$workspaceId/treatments/$treatmentId") { setPath ->
            requireSignedInUid()
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val fields = validateAndBuildTreatmentFields(input)
            val docRef = treatmentsCollection(workspaceId).document(treatmentId)
            setPath(docRef.path)
            docRef.update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }

    suspend fun updateTreatmentProgress(
        workspaceId: String,
        treatment: Treatment,
        newFractionsCompleted: Long,
        newSessionDates: List<String>,
        newEndDate: String
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "workspaces/$workspaceId/treatments/${treatment.id}") { setPath ->
            requireSignedInUid()
            require(treatment.id.isNotBlank()) { "Identifiant traitement manquant." }
            val clampedFractions = newFractionsCompleted.coerceIn(0L, treatment.fractionsPlanned)
            val cleanSessions = newSessionDates
                .map { it.trim() }
                .filter { ClinicalDateUtils.isValidIsoDate(it) }
                .sorted()
                .take(100)
            val cleanEnd = newEndDate.trim()
            require(cleanEnd.isEmpty() || ClinicalDateUtils.isValidIsoDate(cleanEnd)) {
                "Date de fin invalide."
            }

            val docRef = treatmentsCollection(workspaceId).document(treatment.id)
            setPath(docRef.path)
            docRef.update(
                mapOf(
                    "fractionsCompleted" to clampedFractions,
                    "sessionDates" to cleanSessions,
                    "endDate" to cleanEnd,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun deleteTreatment(workspaceId: String, treatmentId: String): Result<Unit> =
        runWrite(OperationType.DELETE, "workspaces/$workspaceId/treatments/$treatmentId") { setPath ->
            requireSignedInUid()
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val docRef = treatmentsCollection(workspaceId).document(treatmentId)
            setPath(docRef.path)
            docRef.delete().await()
        }

    suspend fun createAppointment(workspaceId: String, input: AppointmentInput): Result<String> =
        runWrite(OperationType.CREATE, "workspaces/$workspaceId/appointments") { setPath ->
            val uid = requireSignedInUid()
            require(input.patientId.isNotBlank()) { "Veuillez sélectionner un patient." }
            val fields = validateAndBuildAppointmentFields(input)
            val docRef = appointmentsCollection(workspaceId).document()
            setPath(docRef.path)
            val payload = fields + mapOf(
                "userId" to uid,
                "patientId" to input.patientId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            docRef.id
        }

    suspend fun createAppointmentSeries(
        workspaceId: String,
        inputs: List<AppointmentInput>
    ): Result<Int> =
        runWrite(OperationType.CREATE, "workspaces/$workspaceId/appointments") {
            val uid = requireSignedInUid()
            require(inputs.size in 1..50) { "La série doit contenir entre 1 et 50 rendez-vous." }
            val batch = db.batch()
            val col = appointmentsCollection(workspaceId)
            inputs.forEach { input ->
                require(input.patientId.isNotBlank()) { "Veuillez sélectionner un patient." }
                val fields = validateAndBuildAppointmentFields(input)
                val docRef = col.document()
                val payload = fields + mapOf(
                    "userId" to uid,
                    "patientId" to input.patientId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(docRef, payload)
            }
            batch.commit().await()
            inputs.size
        }

    suspend fun updateAppointment(
        workspaceId: String,
        appointmentId: String,
        input: AppointmentInput
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "workspaces/$workspaceId/appointments/$appointmentId") { setPath ->
            requireSignedInUid()
            require(appointmentId.isNotBlank()) { "Identifiant rendez-vous manquant." }
            val fields = validateAndBuildAppointmentFields(input)
            val docRef = appointmentsCollection(workspaceId).document(appointmentId)
            setPath(docRef.path)
            docRef.update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }

    suspend fun updateAppointmentStatus(
        workspaceId: String,
        appointmentId: String,
        status: AppointmentStatus
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "workspaces/$workspaceId/appointments/$appointmentId") { setPath ->
            requireSignedInUid()
            require(appointmentId.isNotBlank()) { "Identifiant rendez-vous manquant." }
            val docRef = appointmentsCollection(workspaceId).document(appointmentId)
            setPath(docRef.path)
            docRef.update(
                mapOf(
                    "status" to status.code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun deleteAppointment(workspaceId: String, appointmentId: String): Result<Unit> =
        runWrite(OperationType.DELETE, "workspaces/$workspaceId/appointments/$appointmentId") { setPath ->
            requireSignedInUid()
            require(appointmentId.isNotBlank()) { "Identifiant rendez-vous manquant." }
            val docRef = appointmentsCollection(workspaceId).document(appointmentId)
            setPath(docRef.path)
            docRef.delete().await()
        }
}
