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

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Utilisateur non connecté.")
        check(uid == expectedUserId) { "Session utilisateur modifiée." }
        return uid
    }

    private fun patientsCollection(uid: String): CollectionReference =
        db.collection("users").document(uid).collection("patients")

    private fun treatmentsCollection(uid: String): CollectionReference =
        db.collection("users").document(uid).collection("treatments")

    private fun <T : Any> observeUserCollection(
        userId: String,
        collectionName: String,
        clazz: Class<T>,
        timestampSelector: (T) -> Timestamp?
    ): Flow<List<T>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/$collectionName"
        emitAll(
            db.collection("users").document(uid).collection(collectionName)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { timestampSelector(it) ?: Timestamp(0, 0) }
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
        val cleanNom = input.nom.trim()
        val cleanPrenom = input.prenom.trim()
        val cleanOrigine = input.origine.trim()
        val cleanDossier = input.dossierNumber.trim()
        val cleanNotes = input.notes.trim()

        require(cleanNom.length in 1..80) { "Nom invalide (1 à 80 caractères)." }
        require(cleanPrenom.length in 1..80) { "Prénom invalide (1 à 80 caractères)." }
        require(cleanOrigine.length <= 100) { "Origine trop longue (max 100 caractères)." }
        require(cleanDossier.length <= 40) { "N° de dossier trop long (max 40 caractères)." }
        require(cleanNotes.length <= 500) { "Remarques trop longues (max 500 caractères)." }

        return mapOf(
            "nom" to cleanNom,
            "prenom" to cleanPrenom,
            "origine" to cleanOrigine,
            "dossierNumber" to cleanDossier,
            "notes" to cleanNotes
        )
    }

    private fun validateAndBuildTreatmentFields(input: TreatmentInput): Map<String, Any> {
        val cleanLoc = input.localisation.trim()
        val cleanTech = input.technique.trim()
        val cleanStart = input.startDate.trim()
        val cleanEnd = input.endDate.trim()
        val cleanNotes = input.notes.trim()
        val cleanSessions = input.sessionDates
            .map { it.trim() }
            .filter { ClinicalDateUtils.isValidIsoDate(it) }
            .sorted()
            .take(100)

        require(cleanLoc.length in 1..120) { "Localisation invalide (1 à 120 caractères)." }
        require(cleanTech.length in 1..60) { "Technique invalide (1 à 60 caractères)." }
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
        require(cleanNotes.length <= 500) { "Notes trop longues (max 500 caractères)." }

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

    fun observePatients(userId: String): Flow<List<Patient>> =
        observeUserCollection(
            userId = userId,
            collectionName = "patients",
            clazz = Patient::class.java,
            timestampSelector = { it.updatedAt ?: it.createdAt }
        )

    fun observeTreatments(userId: String): Flow<List<Treatment>> =
        observeUserCollection(
            userId = userId,
            collectionName = "treatments",
            clazz = Treatment::class.java,
            timestampSelector = { it.updatedAt ?: it.createdAt }
        )

    suspend fun createPatient(userId: String, input: PatientInput): Result<String> =
        runWrite(OperationType.CREATE, "users/$userId/patients") { setPath ->
            val uid = requireUserId(userId)
            val fields = validateAndBuildPatientFields(input)
            val docRef = patientsCollection(uid).document()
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
        userId: String,
        patientId: String,
        input: PatientInput
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "users/$userId/patients/$patientId") { setPath ->
            val uid = requireUserId(userId)
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val fields = validateAndBuildPatientFields(input)
            val docRef = patientsCollection(uid).document(patientId)
            setPath(docRef.path)
            docRef.update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }

    suspend fun deletePatientWithTreatments(
        userId: String,
        patientId: String,
        treatmentIds: List<String>
    ): Result<Unit> =
        runWrite(OperationType.DELETE, "users/$userId/patients/$patientId") {
            val uid = requireUserId(userId)
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val batch = db.batch()
            treatmentIds.filter { it.isNotBlank() }.forEach { trId ->
                batch.delete(treatmentsCollection(uid).document(trId))
            }
            batch.delete(patientsCollection(uid).document(patientId))
            batch.commit().await()
        }

    suspend fun createTreatment(
        userId: String,
        patientId: String,
        input: TreatmentInput
    ): Result<String> =
        runWrite(OperationType.CREATE, "users/$userId/treatments") { setPath ->
            val uid = requireUserId(userId)
            require(patientId.isNotBlank()) { "Patient requis." }
            val fields = validateAndBuildTreatmentFields(input)
            val docRef = treatmentsCollection(uid).document()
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
        userId: String,
        treatmentId: String,
        input: TreatmentInput
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "users/$userId/treatments/$treatmentId") { setPath ->
            val uid = requireUserId(userId)
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val fields = validateAndBuildTreatmentFields(input)
            val docRef = treatmentsCollection(uid).document(treatmentId)
            setPath(docRef.path)
            docRef.update(fields + ("updatedAt" to FieldValue.serverTimestamp())).await()
        }

    suspend fun updateTreatmentProgress(
        userId: String,
        treatment: Treatment,
        newFractionsCompleted: Long,
        newSessionDates: List<String>,
        newEndDate: String
    ): Result<Unit> =
        runWrite(OperationType.UPDATE, "users/$userId/treatments/${treatment.id}") { setPath ->
            val uid = requireUserId(userId)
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

            val docRef = treatmentsCollection(uid).document(treatment.id)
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

    suspend fun deleteTreatment(userId: String, treatmentId: String): Result<Unit> =
        runWrite(OperationType.DELETE, "users/$userId/treatments/$treatmentId") { setPath ->
            val uid = requireUserId(userId)
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val docRef = treatmentsCollection(uid).document(treatmentId)
            setPath(docRef.path)
            docRef.delete().await()
        }
}
