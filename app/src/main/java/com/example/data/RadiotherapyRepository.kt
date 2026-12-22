package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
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

    private fun patientsCollection(uid: String) =
        db.collection("users").document(uid).collection("patients")

    private fun treatmentsCollection(uid: String) =
        db.collection("users").document(uid).collection("treatments")

    fun observePatients(userId: String): Flow<List<Patient>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/patients"
        emitAll(
            patientsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Patient::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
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

    fun observeTreatments(userId: String): Flow<List<Treatment>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/treatments"
        emitAll(
            treatmentsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Treatment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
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

    suspend fun createPatient(
        userId: String,
        nom: String,
        prenom: String,
        origine: String,
        dossierNumber: String,
        notes: String
    ): Result<String> {
        var docPath = "users/$userId/patients"
        return try {
            val uid = requireUserId(userId)
            val cleanNom = nom.trim()
            val cleanPrenom = prenom.trim()
            val cleanOrigine = origine.trim()
            val cleanDossier = dossierNumber.trim()
            val cleanNotes = notes.trim()

            require(cleanNom.length in 1..80) { "Nom invalide (1 à 80 caractères)." }
            require(cleanPrenom.length in 1..80) { "Prénom invalide (1 à 80 caractères)." }
            require(cleanOrigine.length <= 100) { "Origine trop longue (max 100 caractères)." }
            require(cleanDossier.length <= 40) { "N° de dossier trop long (max 40 caractères)." }
            require(cleanNotes.length <= 500) { "Remarques trop longues (max 500 caractères)." }

            val docRef = patientsCollection(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "nom" to cleanNom,
                "prenom" to cleanPrenom,
                "origine" to cleanOrigine,
                "dossierNumber" to cleanDossier,
                "notes" to cleanNotes,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePatient(
        userId: String,
        patientId: String,
        nom: String,
        prenom: String,
        origine: String,
        dossierNumber: String,
        notes: String
    ): Result<Unit> {
        var docPath = "users/$userId/patients/$patientId"
        return try {
            val uid = requireUserId(userId)
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val cleanNom = nom.trim()
            val cleanPrenom = prenom.trim()
            val cleanOrigine = origine.trim()
            val cleanDossier = dossierNumber.trim()
            val cleanNotes = notes.trim()

            require(cleanNom.length in 1..80) { "Nom invalide (1 à 80 caractères)." }
            require(cleanPrenom.length in 1..80) { "Prénom invalide (1 à 80 caractères)." }
            require(cleanOrigine.length <= 100) { "Origine trop longue (max 100 caractères)." }
            require(cleanDossier.length <= 40) { "N° de dossier trop long (max 40 caractères)." }
            require(cleanNotes.length <= 500) { "Remarques trop longues (max 500 caractères)." }

            val docRef = patientsCollection(uid).document(patientId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "nom" to cleanNom,
                    "prenom" to cleanPrenom,
                    "origine" to cleanOrigine,
                    "dossierNumber" to cleanDossier,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePatientWithTreatments(
        userId: String,
        patientId: String,
        treatmentIds: List<String>
    ): Result<Unit> {
        val docPath = "users/$userId/patients/$patientId"
        return try {
            val uid = requireUserId(userId)
            require(patientId.isNotBlank()) { "Identifiant patient manquant." }
            val batch = db.batch()
            treatmentIds.filter { it.isNotBlank() }.forEach { trId ->
                batch.delete(treatmentsCollection(uid).document(trId))
            }
            batch.delete(patientsCollection(uid).document(patientId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createTreatment(
        userId: String,
        patientId: String,
        localisation: String,
        technique: String,
        doseTotalGy: Double,
        fractionsCompleted: Long,
        fractionsPlanned: Long,
        startDate: String,
        endDate: String,
        sessionDates: List<String>,
        notes: String
    ): Result<String> {
        var docPath = "users/$userId/treatments"
        return try {
            val uid = requireUserId(userId)
            val cleanLoc = localisation.trim()
            val cleanTech = technique.trim()
            val cleanStart = startDate.trim()
            val cleanEnd = endDate.trim()
            val cleanNotes = notes.trim()
            val cleanSessions = sessionDates
                .map { it.trim() }
                .filter { ClinicalDateUtils.isValidIsoDate(it) }
                .take(100)

            require(patientId.isNotBlank()) { "Patient requis." }
            require(cleanLoc.length in 1..120) { "Localisation invalide (1 à 120 caractères)." }
            require(cleanTech.length in 1..60) { "Technique invalide (1 à 60 caractères)." }
            require(doseTotalGy > 0.0 && doseTotalGy <= 200.0) { "Dose totale invalide (0.1 à 200 Gy)." }
            require(fractionsPlanned in 1L..100L) { "Fractions prévues invalides (1 à 100)." }
            require(fractionsCompleted in 0L..fractionsPlanned) { "Fractions effectuées invalides." }
            require(ClinicalDateUtils.isValidIsoDate(cleanStart)) { "Date de début invalide." }
            require(cleanEnd.isEmpty() || ClinicalDateUtils.isValidIsoDate(cleanEnd)) { "Date de fin invalide." }
            require(cleanNotes.length <= 500) { "Notes trop longues (max 500 caractères)." }

            val docRef = treatmentsCollection(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "patientId" to patientId,
                "localisation" to cleanLoc,
                "technique" to cleanTech,
                "doseTotalGy" to doseTotalGy,
                "fractionsCompleted" to fractionsCompleted,
                "fractionsPlanned" to fractionsPlanned,
                "startDate" to cleanStart,
                "endDate" to cleanEnd,
                "sessionDates" to cleanSessions,
                "notes" to cleanNotes,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTreatment(
        userId: String,
        treatmentId: String,
        localisation: String,
        technique: String,
        doseTotalGy: Double,
        fractionsCompleted: Long,
        fractionsPlanned: Long,
        startDate: String,
        endDate: String,
        sessionDates: List<String>,
        notes: String
    ): Result<Unit> {
        var docPath = "users/$userId/treatments/$treatmentId"
        return try {
            val uid = requireUserId(userId)
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val cleanLoc = localisation.trim()
            val cleanTech = technique.trim()
            val cleanStart = startDate.trim()
            val cleanEnd = endDate.trim()
            val cleanNotes = notes.trim()
            val cleanSessions = sessionDates
                .map { it.trim() }
                .filter { ClinicalDateUtils.isValidIsoDate(it) }
                .take(100)

            require(cleanLoc.length in 1..120) { "Localisation invalide (1 à 120 caractères)." }
            require(cleanTech.length in 1..60) { "Technique invalide (1 à 60 caractères)." }
            require(doseTotalGy > 0.0 && doseTotalGy <= 200.0) { "Dose totale invalide (0.1 à 200 Gy)." }
            require(fractionsPlanned in 1L..100L) { "Fractions prévues invalides (1 à 100)." }
            require(fractionsCompleted in 0L..fractionsPlanned) { "Fractions effectuées invalides." }
            require(ClinicalDateUtils.isValidIsoDate(cleanStart)) { "Date de début invalide." }
            require(cleanEnd.isEmpty() || ClinicalDateUtils.isValidIsoDate(cleanEnd)) { "Date de fin invalide." }
            require(cleanNotes.length <= 500) { "Notes trop longues (max 500 caractères)." }

            val docRef = treatmentsCollection(uid).document(treatmentId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "localisation" to cleanLoc,
                    "technique" to cleanTech,
                    "doseTotalGy" to doseTotalGy,
                    "fractionsCompleted" to fractionsCompleted,
                    "fractionsPlanned" to fractionsPlanned,
                    "startDate" to cleanStart,
                    "endDate" to cleanEnd,
                    "sessionDates" to cleanSessions,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTreatmentProgress(
        userId: String,
        treatment: Treatment,
        newFractionsCompleted: Long,
        newSessionDates: List<String>,
        newEndDate: String
    ): Result<Unit> {
        var docPath = "users/$userId/treatments/${treatment.id}"
        return try {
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
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "fractionsCompleted" to clampedFractions,
                    "sessionDates" to cleanSessions,
                    "endDate" to cleanEnd,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTreatment(userId: String, treatmentId: String): Result<Unit> {
        var docPath = "users/$userId/treatments/$treatmentId"
        return try {
            val uid = requireUserId(userId)
            require(treatmentId.isNotBlank()) { "Identifiant traitement manquant." }
            val docRef = treatmentsCollection(uid).document(treatmentId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
