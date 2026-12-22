package com.example.data

import com.google.firebase.Firebase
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class TeamRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    private fun requireSignedInUid(expectedUid: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Utilisateur non connecté.")
        check(uid == expectedUid) { "Session utilisateur modifiée." }
        return uid
    }

    private fun normalizeEmail(raw: String): String = raw.trim().lowercase(Locale.US)

    private fun cleanDisplayName(raw: String?, fallbackEmail: String): String {
        val trimmed = raw?.trim().orEmpty()
        return when {
            trimmed.isNotBlank() -> trimmed.take(100)
            fallbackEmail.isNotBlank() -> fallbackEmail.substringBefore("@").take(100)
            else -> "Membre"
        }
    }

    suspend fun resolveOrBootstrapWorkspace(
        userId: String,
        userEmail: String?,
        userDisplayName: String?
    ): Result<String> = try {
        val uid = requireSignedInUid(userId)
        val cleanEmail = normalizeEmail(userEmail.orEmpty())
        val cleanName = cleanDisplayName(userDisplayName, cleanEmail)

        val profileRef = db.collection("userProfiles").document(uid)
        val profileSnap = profileRef.get().await()
        val storedWorkspaceId = profileSnap.getString("activeWorkspaceId").orEmpty()

        if (storedWorkspaceId.isNotBlank()) {
            val memberSnap = db.collection("workspaces")
                .document(storedWorkspaceId)
                .collection("members")
                .document(uid)
                .get()
                .await()
            if (memberSnap.exists()) {
                Result.success(storedWorkspaceId)
            } else {
                createOrRecoverOwnedWorkspace(uid, cleanEmail, cleanName, profileRef)
            }
        } else {
            createOrRecoverOwnedWorkspace(uid, cleanEmail, cleanName, profileRef)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "userProfiles/$userId")
        Result.failure(e)
    }

    private suspend fun createOrRecoverOwnedWorkspace(
        uid: String,
        cleanEmail: String,
        cleanName: String,
        profileRef: com.google.firebase.firestore.DocumentReference
    ): Result<String> {
        val ownedSnap = db.collection("workspaces")
            .whereEqualTo("ownerUid", uid)
            .limit(1)
            .get()
            .await()

        val workspaceId = if (!ownedSnap.isEmpty) {
            val existingId = ownedSnap.documents.first().id
            val memberRef = db.collection("workspaces")
                .document(existingId)
                .collection("members")
                .document(uid)
            val memberSnap = memberRef.get().await()
            if (!memberSnap.exists()) {
                memberRef.set(
                    mapOf(
                        "uid" to uid,
                        "email" to cleanEmail,
                        "displayName" to cleanName,
                        "role" to TeamRole.ADMIN.code,
                        "inviteId" to "",
                        "joinedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            existingId
        } else {
            val wsRef = db.collection("workspaces").document()
            wsRef.set(
                mapOf(
                    "name" to DEFAULT_WORKSPACE_NAME,
                    "ownerUid" to uid,
                    "ownerEmail" to cleanEmail,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Committed workspace must exist before member create so rules' isWorkspaceOwner() succeeds.
            wsRef.collection("members").document(uid).set(
                mapOf(
                    "uid" to uid,
                    "email" to cleanEmail,
                    "displayName" to cleanName,
                    "role" to TeamRole.ADMIN.code,
                    "inviteId" to "",
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            wsRef.id
        }

        profileRef.set(
            mapOf(
                "uid" to uid,
                "email" to cleanEmail,
                "displayName" to cleanName,
                "activeWorkspaceId" to workspaceId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        return Result.success(workspaceId)
    }

    fun observeWorkspace(workspaceId: String): Flow<Workspace?> = flow {
        val path = "workspaces/$workspaceId"
        emitAll(
            db.collection("workspaces").document(workspaceId)
                .snapshots()
                .map { snap ->
                    snap.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = error.findFirestoreError()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null) handleFirestoreError(fsErr, OperationType.GET, path)
                    emit(null)
                }
        )
    }

    fun observeMembers(workspaceId: String): Flow<List<WorkspaceMember>> = flow {
        val path = "workspaces/$workspaceId/members"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("members")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<WorkspaceMember> { it.resolvedRole().ordinal }
                                .thenBy { it.displayName.lowercase(Locale.FRENCH) }
                        )
                }
                .catch { error ->
                    val fsErr = error.findFirestoreError()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null) handleFirestoreError(fsErr, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observePendingInvitesForEmail(email: String?): Flow<List<WorkspaceInvite>> {
        val cleanEmail = normalizeEmail(email.orEmpty())
        if (cleanEmail.isBlank()) return flowOf(emptyList())
        return db.collection("workspaceInvites")
            .whereEqualTo("email", cleanEmail)
            .snapshots()
            .map { snap ->
                snap.toObjects(WorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.resolvedStatus() == InviteStatus.PENDING }
            }
            .catch { error ->
                val fsErr = error.findFirestoreError()
                if (fsErr == null && error is CancellationException) throw error
                if (fsErr != null) handleFirestoreError(fsErr, OperationType.LIST, "workspaceInvites")
                emit(emptyList())
            }
    }

    fun observeSentInvites(
        workspaceId: String,
        currentUid: String,
        workspaceOwnerUid: String
    ): Flow<List<WorkspaceInvite>> {
        val bySender = db.collection("workspaceInvites")
            .whereEqualTo("invitedByUid", currentUid)
            .snapshots()
            .map { snap ->
                snap.toObjects(WorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { emit(emptyList()) }

        val byOwner = if (workspaceOwnerUid == currentUid) {
            db.collection("workspaceInvites")
                .whereEqualTo("workspaceOwnerUid", currentUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        } else {
            flowOf(emptyList())
        }

        return combine(bySender, byOwner) { senderList, ownerList ->
            (senderList + ownerList)
                .distinctBy { it.id }
                .filter { it.workspaceId == workspaceId && it.resolvedStatus() == InviteStatus.PENDING }
                .sortedBy { it.email }
        }
    }

    suspend fun renameWorkspace(workspaceId: String, newName: String): Result<Unit> = try {
        val cleanName = ClinicalInputValidators.collapseSpaces(newName)
        require(ClinicalInputValidators.isValidWorkspaceName(cleanName)) {
            "Nom du service invalide (1 à 80 caractères autorisés)."
        }
        db.collection("workspaces").document(workspaceId)
            .update(
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId")
        Result.failure(e)
    }

    suspend fun updateWorkspaceScheduleConfig(
        workspaceId: String,
        machines: List<String>,
        timeSlots: List<String>
    ): Result<Unit> = try {
        val cleanMachines = machines
            .map { ClinicalInputValidators.collapseSpaces(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.FRENCH) }
        val cleanSlots = timeSlots
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

        require(cleanMachines.size in 1..20) {
            "Veuillez conserver entre 1 et 20 machines/salles."
        }
        require(cleanMachines.all { ClinicalInputValidators.isValidRoomName(it) }) {
            "Nom de machine/salle invalide (lettres, chiffres et parenthèses uniquement)."
        }
        require(cleanSlots.size in 1..40) {
            "Veuillez conserver entre 1 et 40 créneaux horaires."
        }
        require(cleanSlots.all { ClinicalDateUtils.isValidTimeSlot(it) }) {
            "Créneau horaire invalide (format HH:mm)."
        }

        db.collection("workspaces").document(workspaceId)
            .update(
                mapOf(
                    "machines" to cleanMachines,
                    "timeSlots" to cleanSlots,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId")
        Result.failure(e)
    }

    suspend fun inviteMember(
        workspace: Workspace,
        inviterUid: String,
        inviterName: String,
        rawEmail: String,
        role: TeamRole
    ): Result<String> = try {
        val uid = requireSignedInUid(inviterUid)
        val cleanEmail = normalizeEmail(rawEmail)
        require(cleanEmail.length in 5..120 && emailRegex.matches(cleanEmail)) {
            "Adresse e-mail invalide."
        }
        val cleanInviter = cleanDisplayName(inviterName, "")
        val inviteRef = db.collection("workspaceInvites").document()
        inviteRef.set(
            mapOf(
                "workspaceId" to workspace.id,
                "workspaceName" to workspace.name.ifBlank { DEFAULT_WORKSPACE_NAME }.take(80),
                "workspaceOwnerUid" to workspace.ownerUid,
                "email" to cleanEmail,
                "role" to role.code,
                "status" to InviteStatus.PENDING.code,
                "invitedByUid" to uid,
                "invitedByName" to cleanInviter,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(inviteRef.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "workspaceInvites")
        Result.failure(e)
    }

    suspend fun revokeInvite(inviteId: String): Result<Unit> = try {
        require(inviteId.isNotBlank()) { "Invitation invalide." }
        db.collection("workspaceInvites").document(inviteId)
            .update(
                mapOf(
                    "status" to InviteStatus.REVOKED.code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaceInvites/$inviteId")
        Result.failure(e)
    }

    suspend fun acceptInvite(
        invite: WorkspaceInvite,
        userId: String,
        userEmail: String?,
        userDisplayName: String?
    ): Result<String> = try {
        val uid = requireSignedInUid(userId)
        val cleanEmail = normalizeEmail(userEmail.orEmpty())
        val cleanName = cleanDisplayName(userDisplayName, cleanEmail)

        // Create member doc first while invite status is still PENDING (verified by Firestore rules).
        db.collection("workspaces")
            .document(invite.workspaceId)
            .collection("members")
            .document(uid)
            .set(
                mapOf(
                    "uid" to uid,
                    "email" to cleanEmail,
                    "displayName" to cleanName,
                    "role" to invite.resolvedRole().code,
                    "inviteId" to invite.id,
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

        db.collection("workspaceInvites")
            .document(invite.id)
            .update(
                mapOf(
                    "status" to InviteStatus.ACCEPTED.code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

        db.collection("userProfiles")
            .document(uid)
            .set(
                mapOf(
                    "uid" to uid,
                    "email" to cleanEmail,
                    "displayName" to cleanName,
                    "activeWorkspaceId" to invite.workspaceId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

        Result.success(invite.workspaceId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "workspaces/${invite.workspaceId}/members/$userId")
        Result.failure(e)
    }

    suspend fun updateMemberRole(
        workspaceId: String,
        member: WorkspaceMember,
        newRole: TeamRole
    ): Result<Unit> = try {
        require(member.uid.isNotBlank()) { "Membre invalide." }
        db.collection("workspaces")
            .document(workspaceId)
            .collection("members")
            .document(member.uid)
            .update(
                mapOf(
                    "role" to newRole.code,
                    "displayName" to member.displayName.take(100),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId/members/${member.uid}")
        Result.failure(e)
    }

    suspend fun removeMember(workspaceId: String, targetUid: String): Result<Unit> = try {
        require(targetUid.isNotBlank()) { "Membre invalide." }
        db.collection("workspaces")
            .document(workspaceId)
            .collection("members")
            .document(targetUid)
            .delete()
            .await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "workspaces/$workspaceId/members/$targetUid")
        Result.failure(e)
    }

    suspend fun hasLegacyPersonalData(userId: String): Boolean = try {
        val uid = requireSignedInUid(userId)
        val snap = db.collection("users").document(uid).collection("patients").limit(1).get().await()
        !snap.isEmpty
    } catch (_: Exception) {
        false
    }

    suspend fun migrateLegacyPersonalData(userId: String, workspaceId: String): Result<Int> = try {
        val uid = requireSignedInUid(userId)
        val userRef = db.collection("users").document(uid)
        val wsRef = db.collection("workspaces").document(workspaceId)

        val patients = userRef.collection("patients").get().await().documents
        val treatments = userRef.collection("treatments").get().await().documents
        val appointments = userRef.collection("appointments").get().await().documents

        var imported = 0
        patients.forEach { doc ->
            val data = doc.data ?: return@forEach
            val dest = wsRef.collection("patients").document(doc.id)
            if (!dest.get().await().exists()) {
                val payload = data.toMutableMap().apply {
                    this["userId"] = uid
                    this["updatedAt"] = FieldValue.serverTimestamp()
                }
                dest.set(payload).await()
                imported++
            }
        }
        treatments.forEach { doc ->
            val data = doc.data ?: return@forEach
            val dest = wsRef.collection("treatments").document(doc.id)
            if (!dest.get().await().exists()) {
                val payload = data.toMutableMap().apply {
                    this["userId"] = uid
                    this["updatedAt"] = FieldValue.serverTimestamp()
                }
                dest.set(payload).await()
                imported++
            }
        }
        appointments.forEach { doc ->
            val data = doc.data ?: return@forEach
            val dest = wsRef.collection("appointments").document(doc.id)
            if (!dest.get().await().exists()) {
                val payload = data.toMutableMap().apply {
                    this["userId"] = uid
                    this["updatedAt"] = FieldValue.serverTimestamp()
                }
                dest.set(payload).await()
                imported++
            }
        }
        Result.success(imported)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "workspaces/$workspaceId/migration")
        Result.failure(e)
    }

    private fun Throwable.findFirestoreError(): FirebaseFirestoreException? =
        generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    companion object {
        const val DEFAULT_WORKSPACE_NAME = "Service de Radiothérapie"
    }
}
