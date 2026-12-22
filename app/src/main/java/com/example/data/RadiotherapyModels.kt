package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Keep
@IgnoreExtraProperties
data class Patient(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nom: String = "",
    val prenom: String = "",
    val origine: String = "",
    val dossierNumber: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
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

data class PatientWithTreatments(
    val patient: Patient,
    val treatments: List<Treatment>
) {
    fun totalDoseGy(): Double = treatments.sumOf { it.doseTotalGy }
    fun totalFractionsCompleted(): Long = treatments.sumOf { it.fractionsCompleted }
    fun totalFractionsPlanned(): Long = treatments.sumOf { it.fractionsPlanned }
    fun hasActiveTreatment(): Boolean = treatments.any { !it.completedStatus() }
    fun allCompleted(): Boolean = treatments.isNotEmpty() && treatments.all { it.completedStatus() }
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

    val dosePresetsGy = listOf(20.0, 30.0, 40.05, 50.0, 60.0, 66.0, 70.0, 74.0)

    val fractionPresets = listOf(5L, 10L, 15L, 20L, 25L, 30L, 33L, 35L)
}

object ClinicalDateUtils {
    private val isoRegex = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")

    fun todayIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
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

    fun formatDisplayDate(iso: String): String {
        if (!isValidIsoDate(iso)) return iso
        val parts = iso.split("-")
        return "${parts[2]}/${parts[1]}/${parts[0]}"
    }

    fun formatShortDate(iso: String): String {
        if (!isValidIsoDate(iso)) return iso
        val parts = iso.split("-")
        return "${parts[2]}/${parts[1]}"
    }

    fun formatGy(value: Double): String {
        val rounded = String.format(Locale.US, "%.2f", value)
        return when {
            rounded.endsWith(".00") -> "${rounded.dropLast(3)} Gy"
            rounded.endsWith("0") -> "${rounded.dropLast(1)} Gy"
            else -> "$rounded Gy"
        }
    }

    fun formatGyNumber(value: Double): String {
        val rounded = String.format(Locale.US, "%.2f", value)
        return when {
            rounded.endsWith(".00") -> rounded.dropLast(3)
            rounded.endsWith("0") -> rounded.dropLast(1)
            else -> rounded
        }
    }
}
