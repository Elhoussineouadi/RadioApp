package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class CareStage(val code: String, val label: String) {
    EN_ATTENTE("EN_ATTENTE", "En attente"),
    SIMULATION("SIMULATION", "Scanner Sim"),
    PLANIFICATION("PLANIFICATION", "Dosimétrie"),
    EN_TRAITEMENT("EN_TRAITEMENT", "En traitement"),
    SUIVI("SUIVI", "Terminé / Suivi");

    companion object {
        fun fromCode(raw: String?): CareStage =
            entries.firstOrNull { it.code == raw } ?: EN_ATTENTE
    }
}

enum class AppointmentType(val code: String, val label: String, val defaultRoom: String) {
    SEANCE("SEANCE", "Séance RT", "Accélérateur 1 (LINAC 1)"),
    SIMULATION("SIMULATION", "Scanner Sim", "Scanner Simulation"),
    CONSULTATION("CONSULTATION", "Consultation", "Salle Consultation"),
    CONTROLE("CONTROLE", "Contrôle / Fin", "Salle Consultation"),
    DOSIMETRIE("DOSIMETRIE", "Dosimétrie", "Unité Dosimétrie");

    companion object {
        fun fromCode(raw: String?): AppointmentType =
            entries.firstOrNull { it.code == raw } ?: SEANCE
    }
}

enum class AppointmentStatus(val code: String, val label: String) {
    PLANIFIE("PLANIFIE", "Prévu"),
    CONFIRME("CONFIRME", "Confirmé"),
    ARRIVE("ARRIVE", "Arrivé"),
    TERMINE("TERMINE", "Effectué"),
    ABSENT("ABSENT", "Absent"),
    ANNULE("ANNULE", "Annulé");

    companion object {
        fun fromCode(raw: String?): AppointmentStatus =
            entries.firstOrNull { it.code == raw } ?: PLANIFIE
    }
}

@Keep
@IgnoreExtraProperties
data class Patient(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nom: String = "",
    val prenom: String = "",
    val origine: String = "",
    val dossierNumber: String = "",
    val phone: String = "",
    val secondaryPhone: String = "",
    val careStage: String = CareStage.EN_TRAITEMENT.code,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedCareStage(): CareStage = CareStage.fromCode(careStage)

    fun fullName(): String {
        val last = nom.trim().uppercase(Locale.FRENCH)
        val first = prenom.trim()
        return listOf(last, first).filter { it.isNotBlank() }.joinToString(" ")
    }

    fun initials(): String {
        val a = nom.trim().firstOrNull()?.uppercaseChar()
        val b = prenom.trim().firstOrNull()?.uppercaseChar()
        return when {
            a != null && b != null -> "$a$b"
            a != null -> "$a"
            b != null -> "$b"
            else -> "PT"
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Treatment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val patientId: String = "",
    val localisation: String = "",
    val technique: String = "",
    val doseTotalGy: Double = 0.0,
    val fractionsCompleted: Long = 0L,
    val fractionsPlanned: Long = 1L,
    val startDate: String = "",
    val endDate: String = "",
    val sessionDates: List<String> = emptyList(),
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun dosePerFractionGy(): Double =
        if (fractionsPlanned > 0L) doseTotalGy / fractionsPlanned.toDouble() else 0.0

    fun deliveredDoseGy(): Double =
        if (fractionsPlanned > 0L) {
            (doseTotalGy * fractionsCompleted.toDouble() / fractionsPlanned.toDouble())
                .coerceAtMost(doseTotalGy)
        } else {
            0.0
        }

    fun progressRatio(): Float =
        if (fractionsPlanned > 0L) {
            (fractionsCompleted.toFloat() / fractionsPlanned.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    fun completedStatus(): Boolean =
        fractionsPlanned > 0L && fractionsCompleted >= fractionsPlanned
}

@Keep
@IgnoreExtraProperties
data class Appointment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val patientId: String = "",
    val treatmentId: String = "",
    val date: String = "",
    val timeSlot: String = "09:00",
    val type: String = AppointmentType.SEANCE.code,
    val machineOrRoom: String = "Accélérateur 1 (LINAC 1)",
    val status: String = AppointmentStatus.PLANIFIE.code,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): AppointmentType = AppointmentType.fromCode(type)
    fun resolvedStatus(): AppointmentStatus = AppointmentStatus.fromCode(status)

    fun toReminderMessage(patient: Patient?, treatment: Treatment?): String = buildString {
        val name = patient?.fullName()?.ifBlank { "Madame/Monsieur" } ?: "Madame/Monsieur"
        append("Bonjour $name, rappel de votre rendez-vous au service de radiothérapie ")
        append("le ${ClinicalDateUtils.formatDisplayDate(date)} à $timeSlot ")
        append("(${resolvedType().label}")
        if (treatment != null && treatment.localisation.isNotBlank()) {
            append(" — ${treatment.localisation}")
        }
        append(", $machineOrRoom).")
        if (notes.isNotBlank()) {
            append(" Consigne : $notes.")
        }
        append(" Merci de vous présenter 15 minutes avant l'heure prévue.")
    }
}

data class PatientInput(
    val nom: String,
    val prenom: String,
    val origine: String,
    val dossierNumber: String,
    val phone: String,
    val secondaryPhone: String = "",
    val careStage: CareStage,
    val notes: String
)

data class TreatmentInput(
    val localisation: String,
    val technique: String,
    val doseTotalGy: Double,
    val fractionsCompleted: Long,
    val fractionsPlanned: Long,
    val startDate: String,
    val endDate: String,
    val sessionDates: List<String>,
    val notes: String
)

data class AppointmentInput(
    val patientId: String,
    val treatmentId: String,
    val date: String,
    val timeSlot: String,
    val type: AppointmentType,
    val machineOrRoom: String,
    val status: AppointmentStatus,
    val notes: String
)

data class PatientWithTreatments(
    val patient: Patient,
    val treatments: List<Treatment>,
    val appointments: List<Appointment> = emptyList()
) {
    fun totalDoseGy(): Double = treatments.sumOf { it.doseTotalGy }
    fun deliveredDoseGy(): Double = treatments.sumOf { it.deliveredDoseGy() }
    fun totalFractionsCompleted(): Long = treatments.sumOf { it.fractionsCompleted }
    fun totalFractionsPlanned(): Long = treatments.sumOf { it.fractionsPlanned }
    fun overallProgress(): Float {
        val planned = totalFractionsPlanned()
        return if (planned > 0L) (totalFractionsCompleted().toFloat() / planned.toFloat()).coerceIn(0f, 1f) else 0f
    }
    fun hasActiveTreatment(): Boolean = treatments.any { !it.completedStatus() }
    fun allCompleted(): Boolean = treatments.isNotEmpty() && treatments.all { it.completedStatus() }

    fun nextAppointment(todayIso: String = ClinicalDateUtils.todayIso()): Appointment? =
        appointments
            .filter {
                it.date >= todayIso &&
                    it.resolvedStatus() !in setOf(AppointmentStatus.TERMINE, AppointmentStatus.ANNULE)
            }
            .sortedWith(compareBy<Appointment> { it.date }.thenBy { it.timeSlot })
            .firstOrNull()

    fun toClinicalSummaryText(): String = buildString {
        appendLine("FICHE RADIOTHÉRAPIE — RadioSuivi")
        appendLine("────────────────────────────")
        appendLine("Patient : ${patient.fullName()}")
        if (patient.origine.isNotBlank()) appendLine("Origine : ${patient.origine}")
        if (patient.phone.isNotBlank()) appendLine("Tél : ${patient.phone}")
        if (patient.secondaryPhone.isNotBlank()) appendLine("Tél. secondaire : ${patient.secondaryPhone}")
        if (patient.dossierNumber.isNotBlank()) appendLine("N° Dossier : ${patient.dossierNumber}")
        appendLine("Étape parcours : ${patient.resolvedCareStage().label}")
        if (patient.notes.isNotBlank()) appendLine("Notes : ${patient.notes}")
        appendLine()
        if (treatments.isEmpty()) {
            appendLine("Aucune localisation enregistrée.")
        } else {
            appendLine("Localisations traitées (${treatments.size}) :")
            treatments.forEachIndexed { idx, tr ->
                appendLine()
                appendLine("${idx + 1}. ${tr.localisation} [${tr.technique}]")
                appendLine(
                    "   • Dose totale : ${ClinicalDateUtils.formatGy(tr.doseTotalGy)} " +
                        "(${ClinicalDateUtils.formatGyNumber(tr.dosePerFractionGy())} Gy/fr)"
                )
                appendLine(
                    "   • Fractions : ${tr.fractionsCompleted}/${tr.fractionsPlanned} séances " +
                        "(${ClinicalDateUtils.formatGy(tr.deliveredDoseGy())} délivrés)"
                )
                appendLine("   • Dates : ${ClinicalDateUtils.formatDateRange(tr.startDate, tr.endDate)}")
                if (tr.sessionDates.isNotEmpty()) {
                    val formatted = tr.sessionDates.joinToString(", ") { ClinicalDateUtils.formatShortDate(it) }
                    appendLine("   • Séances enregistrées : $formatted")
                }
                if (tr.notes.isNotBlank()) appendLine("   • Notes : ${tr.notes}")
            }
        }
        val upcoming = nextAppointment()
        if (upcoming != null) {
            appendLine()
            appendLine(
                "Prochain RDV : ${ClinicalDateUtils.formatDisplayDate(upcoming.date)} à ${upcoming.timeSlot} " +
                    "(${upcoming.resolvedType().label} — ${upcoming.machineOrRoom})"
            )
        }
    }.trimEnd()
}

object ClinicalPresets {
    val techniques = listOf(
        "VMAT",
        "IMRT",
        "3D-CRT",
        "SBRT",
        "SRS",
        "Curiethérapie",
        "Tomothérapie",
        "Électrons"
    )

    val localisations = listOf(
        "Sein gauche",
        "Sein droit",
        "Prostate",
        "ORL / Cavum",
        "Poumon",
        "Col utérin",
        "Rectum",
        "Encéphale",
        "Rachis / Os"
    )

    val roomsAndMachines = listOf(
        "Accélérateur 1 (LINAC 1)",
        "Accélérateur 2 (LINAC 2)",
        "Scanner Simulation",
        "Salle Consultation",
        "Unité Dosimétrie",
        "Salle Curiethérapie"
    )

    val timeSlots = listOf(
        "08:00", "08:30", "09:00", "09:30", "10:00", "10:30",
        "11:00", "11:30", "12:00", "13:30", "14:00", "14:30",
        "15:00", "15:30", "16:00", "16:30"
    )

    val dosePresetsGy = listOf(20.0, 30.0, 40.05, 50.0, 60.0, 66.0, 70.0, 74.0)

    val fractionPresets = listOf(5L, 10L, 15L, 20L, 25L, 30L, 33L, 35L)
}

object ClinicalDateUtils {
    private val isoRegex = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
    private val timeSlotRegex = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

    fun todayIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }

    fun shiftIsoDate(iso: String, daysDelta: Int): String {
        val millis = isoToMillisUtc(iso) ?: isoToMillisUtc(todayIso()) ?: System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = millis
            add(Calendar.DAY_OF_MONTH, daysDelta)
        }
        return millisToIsoUtc(cal.timeInMillis)
    }

    fun millisToIsoUtc(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(millis))
    }

    fun isoToMillisUtc(iso: String): Long? {
        if (!isValidIsoDate(iso)) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            sdf.parse(iso)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun isValidIsoDate(value: String): Boolean = isoRegex.matches(value)

    fun isValidTimeSlot(value: String): Boolean = timeSlotRegex.matches(value)

    fun formatDisplayDate(iso: String): String {
        if (!isValidIsoDate(iso)) return iso
        val parts = iso.split("-")
        return "${parts[2]}/${parts[1]}/${parts[0]}"
    }

    fun formatDayHeader(iso: String): String {
        val today = todayIso()
        val tomorrow = shiftIsoDate(today, 1)
        val yesterday = shiftIsoDate(today, -1)
        val display = formatDisplayDate(iso)
        return when (iso) {
            today -> "Aujourd'hui • $display"
            tomorrow -> "Demain • $display"
            yesterday -> "Hier • $display"
            else -> display
        }
    }

    fun formatShortDate(iso: String): String {
        if (!isValidIsoDate(iso)) return iso
        val parts = iso.split("-")
        return "${parts[2]}/${parts[1]}"
    }

    fun formatDateRange(startIso: String, endIso: String): String = buildString {
        append(formatDisplayDate(startIso))
        if (endIso.isNotBlank()) {
            append(" → ")
            append(formatDisplayDate(endIso))
        }
    }

    fun formatGy(value: Double): String = "${formatGyNumber(value)} Gy"

    fun formatGyNumber(value: Double): String {
        val rounded = String.format(Locale.US, "%.2f", value)
        return when {
            rounded.endsWith(".00") -> rounded.dropLast(3)
            rounded.endsWith("0") -> rounded.dropLast(1)
            else -> rounded
        }
    }

    private val frenchMonths = listOf(
        "Janvier", "Février", "Mars", "Avril", "Mai", "Juin",
        "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre"
    )

    val frenchWeekdayInitials = listOf("L", "M", "M", "J", "V", "S", "D")
    val frenchWeekdayShort = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")

    fun parseIsoYearMonth(iso: String): Pair<Int, Int> {
        val millis = isoToMillisUtc(iso) ?: isoToMillisUtc(todayIso()) ?: System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun shiftYearMonth(year: Int, monthZeroBased: Int, deltaMonths: Int): Pair<Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun monthYearLabel(year: Int, monthZeroBased: Int): String {
        val monthName = frenchMonths.getOrElse(monthZeroBased.coerceIn(0, 11)) { "" }
        return "$monthName $year"
    }

    fun buildMonthGridDays(year: Int, monthZeroBased: Int): List<CalendarDayCell> {
        val firstOfMonth = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        // Calendar.MONDAY == 2 .. Calendar.SUNDAY == 1 -> map to 0..6 (Mon..Sun)
        val mondayBasedOffset = (firstOfMonth.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = ((mondayBasedOffset + daysInMonth + 6) / 7) * 7

        val cursor = (firstOfMonth.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -mondayBasedOffset)
        }
        return List(totalCells) {
            val iso = millisToIsoUtc(cursor.timeInMillis)
            val day = cursor.get(Calendar.DAY_OF_MONTH)
            val weekdayIndex = (cursor.get(Calendar.DAY_OF_WEEK) + 5) % 7
            val inMonth = cursor.get(Calendar.MONTH) == monthZeroBased &&
                cursor.get(Calendar.YEAR) == year
            cursor.add(Calendar.DAY_OF_MONTH, 1)
            CalendarDayCell(
                isoDate = iso,
                dayOfMonth = day,
                weekdayIndex = weekdayIndex,
                inCurrentMonth = inMonth
            )
        }
    }

    fun buildWeekStripDays(anchorIso: String): List<CalendarDayCell> {
        val millis = isoToMillisUtc(anchorIso) ?: isoToMillisUtc(todayIso()) ?: System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        val mondayOffset = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        cal.add(Calendar.DAY_OF_MONTH, -mondayOffset)
        return List(7) { idx ->
            val iso = millisToIsoUtc(cal.timeInMillis)
            val day = cal.get(Calendar.DAY_OF_MONTH)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            CalendarDayCell(
                isoDate = iso,
                dayOfMonth = day,
                weekdayIndex = idx,
                inCurrentMonth = true
            )
        }
    }

    /**
     * Generates up to [count] ISO treatment dates starting at [startIso], skipping Sundays
     * (and Saturdays when [includeSaturday] is false). When [skipDates] is provided, dates in
     * that set are skipped so sessions automatically land on open slots.
     */
    fun buildSeriesDates(
        startIso: String,
        count: Int,
        includeSaturday: Boolean = false,
        skipDates: Set<String> = emptySet()
    ): List<String> {
        val targetCount = count.coerceIn(1, 50)
        val startMillis = isoToMillisUtc(startIso) ?: isoToMillisUtc(todayIso()) ?: System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = startMillis
        }
        val result = mutableListOf<String>()
        var guardDays = 0
        while (result.size < targetCount && guardDays < 365) {
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val isWorkingDay = dow != Calendar.SUNDAY && (includeSaturday || dow != Calendar.SATURDAY)
            val iso = millisToIsoUtc(cal.timeInMillis)
            if (isWorkingDay && iso !in skipDates) {
                result.add(iso)
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
            guardDays++
        }
        return result
    }
}

data class CalendarDayCell(
    val isoDate: String,
    val dayOfMonth: Int,
    val weekdayIndex: Int,
    val inCurrentMonth: Boolean
)
