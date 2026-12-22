package com.example.export

import com.example.data.Appointment
import com.example.data.AppointmentStatus
import com.example.data.CareStage
import com.example.data.ClinicalDateUtils
import com.example.data.Patient
import com.example.data.PatientWithTreatments
import com.example.data.Treatment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ServiceReportSnapshot(
    val patients: List<Patient>,
    val treatments: List<Treatment>,
    val appointments: List<Appointment>,
    val generatedBy: String?
)

data class DailyAgendaSnapshot(
    val dateIso: String,
    val machineFilter: String?,
    val workspaceName: String,
    val patients: List<Patient>,
    val treatments: List<Treatment>,
    val appointments: List<Appointment>,
    val generatedBy: String?
)

object ClinicalReportFormatter {

    fun nowTimestampLabel(): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE)
        return sdf.format(Date())
    }

    fun sanitizeFileSlug(raw: String, fallback: String = "rapport"): String {
        val normalized = raw
            .lowercase(Locale.FRANCE)
            .replace(Regex("[àâä]"), "a")
            .replace(Regex("[éèêë]"), "e")
            .replace(Regex("[îï]"), "i")
            .replace(Regex("[ôö]"), "o")
            .replace(Regex("[ùûü]"), "u")
            .replace('ç', 'c')
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
        return normalized.ifBlank { fallback }
    }

    fun patientFileBaseName(patient: Patient): String {
        val slug = sanitizeFileSlug(
            listOf(patient.nom, patient.prenom).filter { it.isNotBlank() }.joinToString("_"),
            fallback = "patient"
        )
        return "radiosuivi_fiche_${slug}_${ClinicalDateUtils.todayIso()}"
    }

    fun serviceFileBaseName(): String =
        "radiosuivi_rapport_service_${ClinicalDateUtils.todayIso()}"

    fun dailyAgendaFileBaseName(dateIso: String, machineFilter: String?): String {
        val roomPart = if (!machineFilter.isNullOrBlank()) {
            "_${sanitizeFileSlug(machineFilter, fallback = "salle")}"
        } else {
            ""
        }
        return "radiosuivi_planning_${dateIso}$roomPart"
    }

    fun formatPatientText(entry: PatientWithTreatments): String {
        val patient = entry.patient
        val treatments = entry.treatments
        val treatmentMap = treatments.associateBy { it.id }
        val sortedAppointments = entry.appointments.sortedWith(
            compareByDescending<Appointment> { it.date }.thenByDescending { it.timeSlot }
        )

        return buildString {
            appendLine("════════════════════════════════════")
            appendLine("RADIOSUIVI — SYNTHÈSE CLINIQUE PATIENT")
            appendLine("Édité le ${nowTimestampLabel()}")
            appendLine("════════════════════════════════════")
            appendLine()
            appendLine("IDENTITÉ & COORDONNÉES")
            appendLine("────────────────────────────")
            appendLine("Patient        : ${patient.fullName()}")
            if (patient.dossierNumber.isNotBlank()) {
                appendLine("N° Dossier / IP: ${patient.dossierNumber}")
            }
            appendLine("Origine / Ville: ${patient.origine.ifBlank { "Non précisée" }}")
            if (patient.phone.isNotBlank()) {
                appendLine("Téléphone      : ${patient.phone}")
            }
            if (patient.secondaryPhone.isNotBlank()) {
                appendLine("Tél. secondaire: ${patient.secondaryPhone}")
            }
            appendLine("Étape parcours : ${patient.resolvedCareStage().label}")
            if (patient.notes.isNotBlank()) {
                appendLine("Notes accueil  : ${patient.notes}")
            }

            appendLine()
            appendLine("SYNTHÈSE DOSIMÉTRIQUE")
            appendLine("────────────────────────────")
            val planned = entry.totalFractionsPlanned()
            val done = entry.totalFractionsCompleted()
            val pct = (entry.overallProgress() * 100f).toInt()
            appendLine("Localisations  : ${treatments.size}")
            appendLine("Dose prescrite : ${ClinicalDateUtils.formatGy(entry.totalDoseGy())}")
            appendLine("Dose délivrée  : ${ClinicalDateUtils.formatGy(entry.deliveredDoseGy())}")
            appendLine("Fractions      : $done / $planned séances ($pct%)")

            appendLine()
            appendLine("LOCALISATIONS & TRAITEMENTS (${treatments.size})")
            appendLine("────────────────────────────")
            if (treatments.isEmpty()) {
                appendLine("Aucune localisation enregistrée.")
            } else {
                treatments.forEachIndexed { index, tr ->
                    val statusLabel = if (tr.completedStatus()) "Terminé" else "En cours"
                    appendLine()
                    appendLine("${index + 1}. ${tr.localisation} [${tr.technique}] — $statusLabel")
                    appendLine(
                        "   • Dose totale   : ${ClinicalDateUtils.formatGy(tr.doseTotalGy)} " +
                            "(${ClinicalDateUtils.formatGyNumber(tr.dosePerFractionGy())} Gy/fr)"
                    )
                    appendLine(
                        "   • Dose délivrée : ${ClinicalDateUtils.formatGy(tr.deliveredDoseGy())} " +
                            "(${tr.fractionsCompleted}/${tr.fractionsPlanned} séances)"
                    )
                    appendLine("   • Période       : ${ClinicalDateUtils.formatDateRange(tr.startDate, tr.endDate)}")
                    if (tr.sessionDates.isNotEmpty()) {
                        val formattedDates = tr.sessionDates.joinToString(", ") {
                            ClinicalDateUtils.formatShortDate(it)
                        }
                        appendLine("   • Séances (${tr.sessionDates.size})  : $formattedDates")
                    }
                    if (tr.notes.isNotBlank()) {
                        appendLine("   • Notes         : ${tr.notes}")
                    }
                }
            }

            appendLine()
            appendLine("RENDEZ-VOUS & PLANNING (${sortedAppointments.size})")
            appendLine("────────────────────────────")
            if (sortedAppointments.isEmpty()) {
                appendLine("Aucun rendez-vous enregistré.")
            } else {
                sortedAppointments.forEach { appt ->
                    val linked = appt.treatmentId.takeIf { it.isNotBlank() }?.let { treatmentMap[it] }
                    val dateStr = ClinicalDateUtils.formatDisplayDate(appt.date)
                    append("• $dateStr à ${appt.timeSlot} — ${appt.resolvedType().label}")
                    if (linked != null) append(" (${linked.localisation})")
                    appendLine(" | ${appt.machineOrRoom} | ${appt.resolvedStatus().label}")
                    if (appt.notes.isNotBlank()) {
                        appendLine("  Consigne : ${appt.notes}")
                    }
                }
            }

            appendLine()
            appendLine("Document généré par RadioSuivi — Service de Radiothérapie.")
        }.trimEnd()
    }

    fun formatServiceReportText(snapshot: ServiceReportSnapshot): String {
        val todayIso = ClinicalDateUtils.todayIso()
        val patients = snapshot.patients
        val treatments = snapshot.treatments
        val appointments = snapshot.appointments
        val patientMap = patients.associateBy { it.id }

        val completedTreatments = treatments.count { it.completedStatus() }
        val totalFractionsDone = treatments.sumOf { it.fractionsCompleted }
        val totalFractionsPlanned = treatments.sumOf { it.fractionsPlanned }
        val totalDoseDelivered = treatments.sumOf { it.deliveredDoseGy() }
        val globalPct = if (totalFractionsPlanned > 0L) {
            ((totalFractionsDone.toFloat() / totalFractionsPlanned.toFloat()) * 100f).toInt()
        } else {
            0
        }

        val todayActiveAppts = appointments.filter {
            it.date == todayIso && it.resolvedStatus() != AppointmentStatus.ANNULE
        }
        val waitingNow = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }
        val doneToday = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.TERMINE }
        val absentToday = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.ABSENT }

        val pipelineCounts = CareStage.entries.mapNotNull { stage ->
            val count = patients.count { it.resolvedCareStage() == stage }
            if (count > 0) stage.label to count else null
        }

        val activeAppts = appointments.filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
        val machineLoad = activeAppts
            .groupingBy { it.machineOrRoom.ifBlank { "Non précisée" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }

        val techBreakdown = treatments
            .groupingBy { it.technique.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }

        val locBreakdown = treatments
            .groupingBy { it.localisation.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(8)

        return buildString {
            appendLine("════════════════════════════════════")
            appendLine("RADIOSUIVI — RAPPORT D'ACTIVITÉ DU SERVICE")
            appendLine("Édité le ${nowTimestampLabel()}")
            if (!snapshot.generatedBy.isNullOrBlank()) {
                appendLine("Responsable : ${snapshot.generatedBy}")
            }
            appendLine("════════════════════════════════════")

            appendLine()
            appendLine("INDICATEURS GLOBAUX")
            appendLine("────────────────────────────")
            appendLine("Patients suivis        : ${patients.size}")
            appendLine("Localisations totales  : ${treatments.size} ($completedTreatments terminées)")
            appendLine("Dose cumulée délivrée  : ${ClinicalDateUtils.formatGy(totalDoseDelivered)}")
            appendLine("Séances réalisées      : $totalFractionsDone / $totalFractionsPlanned ($globalPct%)")

            appendLine()
            appendLine("ACTIVITÉ DU JOUR (${ClinicalDateUtils.formatDisplayDate(todayIso)})")
            appendLine("────────────────────────────")
            appendLine("RDV planifiés (actifs) : ${todayActiveAppts.size}")
            appendLine("En salle d'attente     : $waitingNow")
            appendLine("Effectués              : $doneToday")
            appendLine("Absents                : $absentToday")

            if (pipelineCounts.isNotEmpty()) {
                appendLine()
                appendLine("PARCOURS PATIENTS")
                appendLine("────────────────────────────")
                pipelineCounts.forEach { (label, count) ->
                    appendLine("• $label : $count patient(s)")
                }
            }

            if (machineLoad.isNotEmpty()) {
                appendLine()
                appendLine("CHARGE PAR MACHINE / SALLE")
                appendLine("────────────────────────────")
                machineLoad.forEach { (machine, count) ->
                    appendLine("• $machine : $count RDV")
                }
            }

            if (techBreakdown.isNotEmpty()) {
                appendLine()
                appendLine("RÉPARTITION PAR TECHNIQUE")
                appendLine("────────────────────────────")
                techBreakdown.forEach { (tech, count) ->
                    val pct = if (treatments.isNotEmpty()) (count * 100 / treatments.size) else 0
                    appendLine("• $tech : $count ($pct%)")
                }
            }

            if (locBreakdown.isNotEmpty()) {
                appendLine()
                appendLine("LOCALISATIONS FRÉQUENTES")
                appendLine("────────────────────────────")
                locBreakdown.forEach { (loc, count) ->
                    appendLine("• $loc : $count")
                }
            }

            appendLine()
            appendLine("ÉTAT DES TRAITEMENTS (${treatments.size})")
            appendLine("────────────────────────────")
            if (treatments.isEmpty()) {
                appendLine("Aucun traitement enregistré.")
            } else {
                treatments.forEach { tr ->
                    val patName = patientMap[tr.patientId]?.fullName() ?: "Patient"
                    val state = if (tr.completedStatus()) "Terminé" else "En cours"
                    appendLine(
                        "• $patName — ${tr.localisation} [${tr.technique}] : " +
                            "${tr.fractionsCompleted}/${tr.fractionsPlanned} fr, " +
                            "${ClinicalDateUtils.formatGy(tr.deliveredDoseGy())}/${ClinicalDateUtils.formatGy(tr.doseTotalGy)} ($state)"
                    )
                }
            }

            appendLine()
            appendLine("Document généré par RadioSuivi — Service de Radiothérapie.")
        }.trimEnd()
    }

    fun formatDailyAgendaText(snapshot: DailyAgendaSnapshot): String {
        val patientMap = snapshot.patients.associateBy { it.id }
        val treatmentMap = snapshot.treatments.associateBy { it.id }
        val dayAppointments = snapshot.appointments
            .filter { appt ->
                appt.date == snapshot.dateIso &&
                    (snapshot.machineFilter == null ||
                        appt.machineOrRoom.equals(snapshot.machineFilter, ignoreCase = true))
            }
            .sortedWith(compareBy({ it.machineOrRoom.lowercase() }, { it.timeSlot }))

        val activeAppts = dayAppointments.filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
        val conflictIds = activeAppts
            .groupBy { Pair(it.timeSlot.trim(), it.machineOrRoom.trim().lowercase()) }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.id }
            .toSet()

        val displayDate = ClinicalDateUtils.formatDisplayDate(snapshot.dateIso)
        return buildString {
            appendLine("════════════════════════════════════")
            appendLine("RADIOSUIVI — FEUILLE DE ROUTE DU JOUR")
            appendLine("Date : $displayDate")
            if (!snapshot.machineFilter.isNullOrBlank()) {
                appendLine("Filtre salle : ${snapshot.machineFilter}")
            }
            appendLine("Service : ${snapshot.workspaceName.ifBlank { "Service de Radiothérapie" }}")
            appendLine("Édité le ${nowTimestampLabel()}")
            if (!snapshot.generatedBy.isNullOrBlank()) {
                appendLine("Responsable : ${snapshot.generatedBy}")
            }
            appendLine("════════════════════════════════════")
            appendLine()
            appendLine(
                "Résumé : ${activeAppts.size} RDV actif(s) • " +
                    "${activeAppts.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }} en salle • " +
                    "${activeAppts.count { it.resolvedStatus() == AppointmentStatus.TERMINE }} effectué(s)" +
                    if (conflictIds.isNotEmpty()) " • ${conflictIds.size} conflit(s)" else ""
            )

            if (dayAppointments.isEmpty()) {
                appendLine()
                appendLine("Aucun rendez-vous programmé pour cette journée.")
            } else {
                val grouped = dayAppointments.groupBy { it.machineOrRoom.ifBlank { "Non précisée" } }
                    .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                grouped.forEach { (machine, list) ->
                    appendLine()
                    appendLine("■ $machine (${list.count { it.resolvedStatus() != AppointmentStatus.ANNULE }} actif(s))")
                    appendLine("────────────────────────────")
                    list.forEach { appt ->
                        val pat = patientMap[appt.patientId]
                        val linked = appt.treatmentId.takeIf { it.isNotBlank() }?.let { treatmentMap[it] }
                        val phones = listOfNotNull(
                            pat?.phone?.takeIf { it.isNotBlank() },
                            pat?.secondaryPhone?.takeIf { it.isNotBlank() }
                        ).joinToString(" / ")
                        val patHeader = buildString {
                            append(pat?.fullName() ?: "Patient inconnu")
                            if (!pat?.dossierNumber.isNullOrBlank()) append(" [${pat?.dossierNumber}]")
                        }
                        append("• ${appt.timeSlot} — $patHeader | ${appt.resolvedType().label}")
                        if (linked != null) {
                            append(" (${linked.localisation} ${linked.fractionsCompleted}/${linked.fractionsPlanned})")
                        }
                        appendLine(" | ${appt.resolvedStatus().label}")
                        if (phones.isNotBlank()) {
                            appendLine("  Tél. : $phones")
                        }
                        if (appt.notes.isNotBlank()) {
                            appendLine("  Consigne : ${appt.notes}")
                        }
                        if (appt.id in conflictIds) {
                            appendLine("  ⚠ CONFLIT DE CRÉNEAU SUR CETTE MACHINE")
                        }
                    }
                }
            }

            appendLine()
            appendLine("Document généré par RadioSuivi — Service de Radiothérapie.")
        }.trimEnd()
    }
}
