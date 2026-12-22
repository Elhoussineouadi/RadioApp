package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TeamRole(
    val code: String,
    val label: String,
    val shortLabel: String,
    val summary: String
) {
    ADMIN(
        code = "ADMIN",
        label = "Administrateur / Chef",
        shortLabel = "Admin",
        summary = "Accès complet : dossiers, protocoles, agenda, suppressions et gestion de l\u2019équipe."
    ),
    DOCTOR(
        code = "DOCTOR",
        label = "Médecin radiothérapeute",
        shortLabel = "Médecin",
        summary = "Crée et modifie les dossiers, localisations, doses, fractions et rendez-vous. Ne peut pas supprimer de dossiers ni gérer l\u2019équipe."
    ),
    SECRETARY(
        code = "SECRETARY",
        label = "Secrétaire médicale",
        shortLabel = "Secrétaire",
        summary = "Gère les dossiers patients (accueil, téléphone, parcours) et tout l\u2019agenda des RDV. Ne peut pas modifier les doses prescrites."
    ),
    TECHNICIAN(
        code = "TECHNICIAN",
        label = "Manipulateur RT",
        shortLabel = "Manipulateur",
        summary = "Enregistre les séances réalisées (+1 séance) et met à jour la présence/statut des RDV. Lecture seule sur les prescriptions."
    ),
    VIEWER(
        code = "VIEWER",
        label = "Lecture seule",
        shortLabel = "Lecteur",
        summary = "Consultation uniquement (patients, traitements, agenda) et export des rapports PDF/Texte."
    );

    val canCreatePatient: Boolean get() = this in setOf(ADMIN, DOCTOR, SECRETARY)
    val canEditPatient: Boolean get() = this in setOf(ADMIN, DOCTOR, SECRETARY)
    val canDeletePatient: Boolean get() = this == ADMIN

    val canCreateTreatment: Boolean get() = this in setOf(ADMIN, DOCTOR)
    val canEditTreatmentProtocol: Boolean get() = this in setOf(ADMIN, DOCTOR)
    val canLogSession: Boolean get() = this in setOf(ADMIN, DOCTOR, TECHNICIAN, SECRETARY)
    val canEditTreatmentManualProgress: Boolean get() = this in setOf(ADMIN, DOCTOR, TECHNICIAN)
    val canDeleteTreatment: Boolean get() = this == ADMIN

    val canManageAppointments: Boolean get() = this in setOf(ADMIN, DOCTOR, SECRETARY)
    val canUpdateAppointmentStatus: Boolean get() = this in setOf(ADMIN, DOCTOR, SECRETARY, TECHNICIAN)
    val canDeleteAppointment: Boolean get() = this in setOf(ADMIN, DOCTOR, SECRETARY)

    val canManageTeam: Boolean get() = this == ADMIN
    val canExportReports: Boolean get() = true

    companion object {
        fun fromCode(raw: String?): TeamRole =
            entries.firstOrNull { it.code == raw } ?: VIEWER
    }
}

enum class InviteStatus(val code: String, val label: String) {
    PENDING("PENDING", "En attente"),
    ACCEPTED("ACCEPTED", "Acceptée"),
    REVOKED("REVOKED", "Révoquée");

    companion object {
        fun fromCode(raw: String?): InviteStatus =
            entries.firstOrNull { it.code == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val activeWorkspaceId: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Workspace(
    @DocumentId val id: String = "",
    val name: String = "Service de Radiothérapie",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val machines: List<String> = emptyList(),
    val timeSlots: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedMachines(): List<String> =
        machines.map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { ClinicalPresets.roomsAndMachines }

    fun resolvedTimeSlots(): List<String> =
        timeSlots.map { it.trim() }.filter { ClinicalDateUtils.isValidTimeSlot(it) }.sorted()
            .ifEmpty { ClinicalPresets.timeSlots }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceMember(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = TeamRole.VIEWER.code,
    val inviteId: String = "",
    @ServerTimestamp val joinedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): TeamRole = TeamRole.fromCode(role)

    fun initials(): String {
        val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(2).uppercase()
            email.isNotBlank() -> email.take(2).uppercase()
            else -> "RT"
        }
    }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceInvite(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val workspaceName: String = "",
    val workspaceOwnerUid: String = "",
    val email: String = "",
    val role: String = TeamRole.VIEWER.code,
    val status: String = InviteStatus.PENDING.code,
    val invitedByUid: String = "",
    val invitedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): TeamRole = TeamRole.fromCode(role)
    fun resolvedStatus(): InviteStatus = InviteStatus.fromCode(status)
}
