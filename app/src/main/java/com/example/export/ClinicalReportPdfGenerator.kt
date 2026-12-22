package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.Appointment
import com.example.data.AppointmentStatus
import com.example.data.CareStage
import com.example.data.ClinicalDateUtils
import com.example.data.PatientWithTreatments
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object ClinicalReportPdfGenerator {

    private const val PAGE_WIDTH = 595 // A4 width in points
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2f)
    private const val FOOTER_RESERVED = 44f
    private const val MAX_Y = PAGE_HEIGHT - FOOTER_RESERVED

    private val colorNavy = Color.parseColor("#0F3D5E")
    private val colorNavyDeep = Color.parseColor("#0A2A42")
    private val colorCyan = Color.parseColor("#0B7FA8")
    private val colorCyanSoft = Color.parseColor("#E3F4FA")
    private val colorEmerald = Color.parseColor("#1B7F5C")
    private val colorEmeraldSoft = Color.parseColor("#E4F5EE")
    private val colorAmber = Color.parseColor("#B45309")
    private val colorAmberSoft = Color.parseColor("#FEF3C7")
    private val colorInk = Color.parseColor("#142230")
    private val colorMuted = Color.parseColor("#546577")
    private val colorSurface = Color.parseColor("#F5F8FB")
    private val colorBorder = Color.parseColor("#D6E0EA")
    private val colorWhite = Color.WHITE

    fun generatePatientPdfBytes(entry: PatientWithTreatments): ByteArray {
        val doc = PdfDocument()
        val writer = PdfPageWriter(doc, "Fiche clinique — ${entry.patient.fullName()}")
        val patient = entry.patient
        val treatmentMap = entry.treatments.associateBy { it.id }

        try {
            writer.drawBanner(
                eyebrow = "RADIOSUIVI • SERVICE DE RADIOTHÉRAPIE",
                title = "Synthèse Clinique Patient",
                subtitle = "Édité le ${ClinicalReportFormatter.nowTimestampLabel()}"
            )

            // Patient identity card
            val identityLines = buildList {
                add("Nom complet" to patient.fullName())
                if (patient.dossierNumber.isNotBlank()) add("N° Dossier / IP" to patient.dossierNumber)
                add("Origine / Ville" to patient.origine.ifBlank { "Non précisée" })
                if (patient.phone.isNotBlank()) add("Téléphone" to patient.phone)
                if (patient.secondaryPhone.isNotBlank()) add("Tél. secondaire" to patient.secondaryPhone)
                add("Étape parcours" to patient.resolvedCareStage().label)
            }
            val notesWrapped = if (patient.notes.isNotBlank()) {
                writer.wrapText("Notes : ${patient.notes}", CONTENT_WIDTH - 24f, 9f, false)
            } else {
                emptyList()
            }
            val cardRows = (identityLines.size + 1) / 2
            val identityHeight = 20f + (cardRows * 26f) + if (notesWrapped.isNotEmpty()) (notesWrapped.size * 12f + 10f) else 6f
            writer.ensureSpace(identityHeight + 10f)

            val idRect = RectF(MARGIN, writer.y, MARGIN + CONTENT_WIDTH, writer.y + identityHeight)
            writer.drawRoundedBox(idRect, 10f, colorSurface, colorBorder)
            var iy = writer.y + 18f
            val colW = (CONTENT_WIDTH - 32f) / 2f
            identityLines.chunked(2).forEach { pair ->
                pair.forEachIndexed { colIdx, (lbl, valText) ->
                    val x = MARGIN + 14f + (colIdx * (colW + 8f))
                    writer.drawText(lbl.uppercase(), x, iy, 7.5f, colorMuted, bold = true)
                    writer.drawText(valText, x, iy + 11.5f, 10f, colorInk, bold = true, maxWidth = colW)
                }
                iy += 26f
            }
            if (notesWrapped.isNotEmpty()) {
                writer.drawLine(MARGIN + 14f, iy - 4f, MARGIN + CONTENT_WIDTH - 14f, iy - 4f, colorBorder)
                iy += 8f
                notesWrapped.forEach { line ->
                    writer.drawText(line, MARGIN + 14f, iy, 8.8f, colorMuted, bold = false)
                    iy += 12f
                }
            }
            writer.y = idRect.bottom + 14f

            // Dosimetry KPI strip
            writer.drawKpiRow(
                listOf(
                    KpiItem("LOCALISATIONS", entry.treatments.size.toString(), colorNavy),
                    KpiItem("DOSE PRESCRITE", ClinicalDateUtils.formatGy(entry.totalDoseGy()), colorCyan),
                    KpiItem("DOSE DÉLIVRÉE", ClinicalDateUtils.formatGy(entry.deliveredDoseGy()), colorEmerald),
                    KpiItem(
                        "SÉANCES",
                        "${entry.totalFractionsCompleted()}/${entry.totalFractionsPlanned()}",
                        colorNavy
                    )
                )
            )
            writer.y += 14f

            // Treatments / Localisations section
            writer.drawSectionHeader("Localisations & traitements (${entry.treatments.size})")
            if (entry.treatments.isEmpty()) {
                writer.drawEmptyNotice("Aucune localisation de radiothérapie enregistrée pour ce patient.")
            } else {
                entry.treatments.forEachIndexed { idx, tr ->
                    val notesLines = if (tr.notes.isNotBlank()) {
                        writer.wrapText("Notes : ${tr.notes}", CONTENT_WIDTH - 24f, 8.5f, false)
                    } else {
                        emptyList()
                    }
                    val sessionsText = if (tr.sessionDates.isNotEmpty()) {
                        val joined = tr.sessionDates.joinToString(", ") { ClinicalDateUtils.formatShortDate(it) }
                        writer.wrapText("Séances (${tr.sessionDates.size}) : $joined", CONTENT_WIDTH - 24f, 8.2f, false)
                    } else {
                        emptyList()
                    }
                    val trHeight = 76f +
                        (if (sessionsText.isNotEmpty()) sessionsText.size * 11f + 4f else 0f) +
                        (if (notesLines.isNotEmpty()) notesLines.size * 11f + 4f else 0f)

                    writer.ensureSpace(trHeight + 8f)
                    val top = writer.y
                    val isDone = tr.completedStatus()
                    val cardRect = RectF(MARGIN, top, MARGIN + CONTENT_WIDTH, top + trHeight)
                    writer.drawRoundedBox(
                        cardRect,
                        8f,
                        colorWhite,
                        if (isDone) colorEmerald else colorBorder,
                        strokeWidth = if (isDone) 1.2f else 0.8f
                    )

                    // Title + status pill + technique
                    writer.drawText(
                        "${idx + 1}. ${tr.localisation}",
                        MARGIN + 12f,
                        top + 18f,
                        10.5f,
                        colorInk,
                        bold = true,
                        maxWidth = CONTENT_WIDTH - 165f
                    )
                    val badgeLabel = if (isDone) "Terminé" else "En cours"
                    val badgeBg = if (isDone) colorEmeraldSoft else colorAmberSoft
                    val badgeInk = if (isDone) colorEmerald else colorAmber
                    writer.drawPill(badgeLabel, MARGIN + CONTENT_WIDTH - 68f, top + 7f, 56f, badgeBg, badgeInk)
                    writer.drawPill(tr.technique.ifBlank { "RT" }, MARGIN + CONTENT_WIDTH - 144f, top + 7f, 70f, colorCyanSoft, colorCyan)

                    // Dosimetry line
                    val metricsText =
                        "Dose : ${ClinicalDateUtils.formatGy(tr.doseTotalGy)}  •  " +
                            "${ClinicalDateUtils.formatGyNumber(tr.dosePerFractionGy())} Gy/fr  •  " +
                            "Délivrée : ${ClinicalDateUtils.formatGy(tr.deliveredDoseGy())}  •  " +
                            "Dates : ${ClinicalDateUtils.formatDateRange(tr.startDate, tr.endDate)}"
                    writer.drawText(metricsText, MARGIN + 12f, top + 34f, 8.3f, colorMuted, bold = false, maxWidth = CONTENT_WIDTH - 24f)

                    // Progress bar
                    val barY = top + 46f
                    val barWidth = CONTENT_WIDTH - 108f
                    writer.drawProgressBar(
                        x = MARGIN + 12f,
                        y = barY,
                        width = barWidth,
                        height = 7f,
                        progress = tr.progressRatio(),
                        fillColor = if (isDone) colorEmerald else colorCyan
                    )
                    val pct = (tr.progressRatio() * 100f).toInt()
                    writer.drawText(
                        "${tr.fractionsCompleted}/${tr.fractionsPlanned} fr ($pct%)",
                        MARGIN + 20f + barWidth,
                        barY + 6.5f,
                        8.2f,
                        if (isDone) colorEmerald else colorNavy,
                        bold = true
                    )

                    var ty = top + 68f
                    sessionsText.forEach { line ->
                        writer.drawText(line, MARGIN + 12f, ty, 8.2f, colorMuted, bold = false)
                        ty += 11f
                    }
                    if (sessionsText.isNotEmpty()) ty += 4f
                    notesLines.forEach { line ->
                        writer.drawText(line, MARGIN + 12f, ty, 8.5f, colorInk, bold = false)
                        ty += 11f
                    }

                    writer.y = cardRect.bottom + 8f
                }
            }

            writer.y += 6f
            val sortedAppts = entry.appointments.sortedWith(
                compareByDescending<Appointment> { it.date }.thenByDescending { it.timeSlot }
            )
            writer.drawSectionHeader("Historique & rendez-vous (${sortedAppts.size})")
            if (sortedAppts.isEmpty()) {
                writer.drawEmptyNotice("Aucun rendez-vous enregistré pour ce patient.")
            } else {
                writer.drawAppointmentsTableHeader()
                sortedAppts.forEachIndexed { idx, appt ->
                    val linked = appt.treatmentId.takeIf { it.isNotBlank() }?.let { treatmentMap[it] }
                    val detail = buildString {
                        append(appt.resolvedType().label)
                        if (linked != null) append(" (${linked.localisation})")
                    }
                    writer.drawAppointmentsTableRow(
                        dateTime = "${ClinicalDateUtils.formatShortDate(appt.date)} ${appt.timeSlot}",
                        typeDetail = detail,
                        room = appt.machineOrRoom,
                        status = appt.resolvedStatus().label,
                        striped = idx % 2 == 1
                    )
                }
            }

            writer.finishCurrentPage()
            return doc.toByteArray()
        } finally {
            doc.close()
        }
    }

    fun generateServicePdfBytes(snapshot: ServiceReportSnapshot): ByteArray {
        val doc = PdfDocument()
        val writer = PdfPageWriter(doc, "Rapport d'activité du service")
        val todayIso = ClinicalDateUtils.todayIso()
        val patientMap = snapshot.patients.associateBy { it.id }

        val completedTreatments = snapshot.treatments.count { it.completedStatus() }
        val totalFractionsDone = snapshot.treatments.sumOf { it.fractionsCompleted }
        val totalFractionsPlanned = snapshot.treatments.sumOf { it.fractionsPlanned }
        val totalDoseDelivered = snapshot.treatments.sumOf { it.deliveredDoseGy() }

        val todayActiveAppts = snapshot.appointments.filter {
            it.date == todayIso && it.resolvedStatus() != AppointmentStatus.ANNULE
        }
        val waitingNow = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }
        val doneToday = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.TERMINE }
        val absentToday = todayActiveAppts.count { it.resolvedStatus() == AppointmentStatus.ABSENT }

        val pipelineCounts = CareStage.entries.mapNotNull { stage ->
            val count = snapshot.patients.count { it.resolvedCareStage() == stage }
            if (count > 0) stage.label to count else null
        }

        val activeAppts = snapshot.appointments.filter { it.resolvedStatus() != AppointmentStatus.ANNULE }
        val machineLoad = activeAppts
            .groupingBy { it.machineOrRoom.ifBlank { "Non précisée" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val techBreakdown = snapshot.treatments
            .groupingBy { it.technique.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val locBreakdown = snapshot.treatments
            .groupingBy { it.localisation.ifBlank { "Autre" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key to it.value }

        try {
            val subtitle = buildString {
                append("Édité le ${ClinicalReportFormatter.nowTimestampLabel()}")
                if (!snapshot.generatedBy.isNullOrBlank()) append(" • ${snapshot.generatedBy}")
            }
            writer.drawBanner(
                eyebrow = "RADIOSUIVI • PILOTAGE DU SERVICE",
                title = "Rapport d'Activité Radiothérapie",
                subtitle = subtitle
            )

            writer.drawKpiRow(
                listOf(
                    KpiItem("PATIENTS", snapshot.patients.size.toString(), colorNavy),
                    KpiItem("TRAITEMENTS", "${completedTreatments}/${snapshot.treatments.size}", colorEmerald),
                    KpiItem("DOSE DÉLIVRÉE", ClinicalDateUtils.formatGy(totalDoseDelivered), colorCyan),
                    KpiItem("SÉANCES", "$totalFractionsDone/$totalFractionsPlanned", colorNavy)
                )
            )
            writer.y += 10f
            writer.drawKpiRow(
                listOf(
                    KpiItem("RDV AUJOURD'HUI", todayActiveAppts.size.toString(), colorNavy),
                    KpiItem("SALLE D'ATTENTE", waitingNow.toString(), colorAmber),
                    KpiItem("EFFECTUÉS AUJ.", doneToday.toString(), colorEmerald),
                    KpiItem("ABSENTS AUJ.", absentToday.toString(), Color.parseColor("#B91C1C"))
                )
            )
            writer.y += 16f

            writer.drawBreakdownSection("Parcours des patients", pipelineCounts, snapshot.patients.size, colorNavy)
            writer.drawBreakdownSection("Charge par machine / salle", machineLoad, activeAppts.size, colorCyan)
            writer.drawBreakdownSection("Répartition par technique", techBreakdown, snapshot.treatments.size, colorEmerald)
            writer.drawBreakdownSection("Localisations fréquentes", locBreakdown, snapshot.treatments.size, colorCyan)

            writer.y += 4f
            writer.drawSectionHeader("Détail des traitements (${snapshot.treatments.size})")
            if (snapshot.treatments.isEmpty()) {
                writer.drawEmptyNotice("Aucun traitement enregistré dans le service.")
            } else {
                writer.drawServiceTreatmentHeader()
                snapshot.treatments.forEachIndexed { idx, tr ->
                    val patName = patientMap[tr.patientId]?.fullName() ?: "Patient"
                    writer.drawServiceTreatmentRow(
                        patientName = patName,
                        locTech = "${tr.localisation} [${tr.technique}]",
                        dose = "${ClinicalDateUtils.formatGy(tr.deliveredDoseGy())}/${ClinicalDateUtils.formatGy(tr.doseTotalGy)}",
                        fractions = "${tr.fractionsCompleted}/${tr.fractionsPlanned}",
                        completed = tr.completedStatus(),
                        striped = idx % 2 == 1
                    )
                }
            }

            writer.finishCurrentPage()
            return doc.toByteArray()
        } finally {
            doc.close()
        }
    }

    fun writePdfToCache(context: Context, fileBaseName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val canonicalDir = dir.canonicalPath + File.separator
        val safeBase = fileBaseName
            .lowercase()
            .replace(Regex("[^a-z0-9_-]"), "_")
            .trim('_', '-')
            .take(64)
            .ifBlank { "radiosuivi_rapport" }

        // Keep cache tidy by removing older exports beyond the latest 10 files
        val existing = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        existing.drop(9).forEach { runCatching { it.delete() } }

        val target = File(dir, "$safeBase.pdf").canonicalFile
        require(target.path.startsWith(canonicalDir)) {
            "Chemin de fichier non autorisé."
        }
        FileOutputStream(target).use { it.write(bytes) }
        return target
    }

    fun clearExportCache(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, "exports")
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    fun sharePdfFile(context: Context, pdfFile: File, subject: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }
    }

    fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(bytes)
            stream.flush()
        } ?: error("Impossible d'ouvrir le fichier cible.")
    }

    private fun PdfDocument.toByteArray(): ByteArray {
        val out = ByteArrayOutputStream()
        writeTo(out)
        return out.toByteArray()
    }

    private data class KpiItem(
        val label: String,
        val value: String,
        val accentColor: Int
    )

    private class PdfPageWriter(
        private val doc: PdfDocument,
        private val runningTitle: String
    ) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        lateinit var canvas: Canvas
            private set
        var y: Float = MARGIN

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val regularTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        private val boldTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        init {
            startNewPage(includeRunningHeader = false)
        }

        private fun startNewPage(includeRunningHeader: Boolean) {
            finishCurrentPage()
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = doc.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas.drawColor(colorWhite)
            y = MARGIN
            if (includeRunningHeader) {
                drawText(runningTitle, MARGIN, y + 10f, 8.5f, colorMuted, bold = true, maxWidth = CONTENT_WIDTH - 90f)
                drawText("RadioSuivi", MARGIN + CONTENT_WIDTH - 52f, y + 10f, 8.5f, colorCyan, bold = true)
                drawLine(MARGIN, y + 16f, MARGIN + CONTENT_WIDTH, y + 16f, colorBorder)
                y += 30f
            }
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            // Footer
            drawLine(MARGIN, PAGE_HEIGHT - 30f, MARGIN + CONTENT_WIDTH, PAGE_HEIGHT - 30f, colorBorder)
            drawText(
                "RadioSuivi — Document généré localement • Usage clinique & organisationnel",
                MARGIN,
                PAGE_HEIGHT - 16f,
                7.5f,
                colorMuted,
                bold = false
            )
            val pageLabel = "Page $pageNumber"
            paint.textSize = 7.5f
            paint.typeface = boldTypeface
            val pw = paint.measureText(pageLabel)
            drawText(pageLabel, MARGIN + CONTENT_WIDTH - pw, PAGE_HEIGHT - 16f, 7.5f, colorNavy, bold = true)

            doc.finishPage(page)
            currentPage = null
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > MAX_Y) {
                startNewPage(includeRunningHeader = true)
            }
        }

        fun drawBanner(eyebrow: String, title: String, subtitle: String) {
            val bannerHeight = 82f
            val rect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + bannerHeight)
            paint.style = Paint.Style.FILL
            paint.color = colorNavy
            canvas.drawRoundRect(rect, 12f, 12f, paint)

            // Subtle geometric accent strip on right
            paint.color = colorNavyDeep
            canvas.drawRoundRect(
                RectF(MARGIN + CONTENT_WIDTH - 110f, y, MARGIN + CONTENT_WIDTH, y + bannerHeight),
                12f,
                12f,
                paint
            )
            paint.color = colorCyan
            canvas.drawRect(MARGIN, y + bannerHeight - 5f, MARGIN + CONTENT_WIDTH, y + bannerHeight, paint)

            drawText(eyebrow, MARGIN + 18f, y + 24f, 8f, Color.parseColor("#B5E4F5"), bold = true)
            drawText(title, MARGIN + 18f, y + 48f, 18.5f, colorWhite, bold = true, maxWidth = CONTENT_WIDTH - 36f)
            drawText(subtitle, MARGIN + 18f, y + 66f, 8.8f, Color.parseColor("#DCEBF4"), bold = false, maxWidth = CONTENT_WIDTH - 36f)

            y += bannerHeight + 14f
        }

        fun drawSectionHeader(title: String) {
            ensureSpace(26f)
            paint.style = Paint.Style.FILL
            paint.color = colorCyan
            canvas.drawRoundRect(RectF(MARGIN, y + 1f, MARGIN + 4f, y + 15f), 2f, 2f, paint)
            drawText(title, MARGIN + 10f, y + 12.5f, 11f, colorNavy, bold = true)
            y += 22f
        }

        fun drawEmptyNotice(text: String) {
            ensureSpace(32f)
            val rect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 28f)
            drawRoundedBox(rect, 6f, colorSurface, colorBorder)
            drawText(text, MARGIN + 12f, y + 17.5f, 9f, colorMuted, bold = false)
            y += 36f
        }

        fun drawKpiRow(items: List<KpiItem>) {
            ensureSpace(54f)
            val gap = 8f
            val tileW = (CONTENT_WIDTH - gap * (items.size - 1)) / items.size
            val tileH = 48f
            items.forEachIndexed { idx, item ->
                val x = MARGIN + idx * (tileW + gap)
                val rect = RectF(x, y, x + tileW, y + tileH)
                drawRoundedBox(rect, 8f, colorSurface, colorBorder)
                paint.style = Paint.Style.FILL
                paint.color = item.accentColor
                canvas.drawRect(x + 10f, y + 8f, x + 28f, y + 10.5f, paint)
                drawText(item.value, x + 10f, y + 29f, 13.5f, item.accentColor, bold = true, maxWidth = tileW - 18f)
                drawText(item.label, x + 10f, y + 41f, 6.8f, colorMuted, bold = true, maxWidth = tileW - 18f)
            }
            y += tileH
        }

        fun drawBreakdownSection(title: String, entries: List<Pair<String, Int>>, total: Int, barColor: Int) {
            if (entries.isEmpty() || total <= 0) return
            ensureSpace(40f)
            drawSectionHeader(title)
            entries.forEach { (label, count) ->
                ensureSpace(22f)
                val ratio = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val pct = (ratio * 100f).toInt()
                drawText(label, MARGIN + 2f, y + 9f, 8.8f, colorInk, bold = false, maxWidth = CONTENT_WIDTH - 90f)
                val statStr = "$count ($pct%)"
                paint.textSize = 8.5f
                paint.typeface = boldTypeface
                val sw = paint.measureText(statStr)
                drawText(statStr, MARGIN + CONTENT_WIDTH - sw - 2f, y + 9f, 8.5f, barColor, bold = true)
                drawProgressBar(MARGIN + 2f, y + 13f, CONTENT_WIDTH - 4f, 5f, ratio, barColor)
                y += 23f
            }
            y += 8f
        }

        fun drawAppointmentsTableHeader() {
            ensureSpace(24f)
            val rect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 20f)
            paint.style = Paint.Style.FILL
            paint.color = colorNavy
            canvas.drawRoundRect(rect, 4f, 4f, paint)
            drawText("DATE / HEURE", MARGIN + 8f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("TYPE / LOCALISATION", MARGIN + 88f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("MACHINE / SALLE", MARGIN + 290f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("STATUT", MARGIN + 448f, y + 13.5f, 7.2f, colorWhite, bold = true)
            y += 21f
        }

        fun drawAppointmentsTableRow(dateTime: String, typeDetail: String, room: String, status: String, striped: Boolean) {
            ensureSpace(20f)
            if (striped) {
                paint.style = Paint.Style.FILL
                paint.color = colorSurface
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 19f, paint)
            }
            drawText(dateTime, MARGIN + 8f, y + 13f, 8.2f, colorNavy, bold = true, maxWidth = 76f)
            drawText(typeDetail, MARGIN + 88f, y + 13f, 8.2f, colorInk, bold = false, maxWidth = 196f)
            drawText(room, MARGIN + 290f, y + 13f, 8.0f, colorMuted, bold = false, maxWidth = 152f)
            drawText(status, MARGIN + 448f, y + 13f, 8.0f, colorCyan, bold = true, maxWidth = 68f)
            drawLine(MARGIN, y + 19f, MARGIN + CONTENT_WIDTH, y + 19f, colorBorder)
            y += 19f
        }

        fun drawServiceTreatmentHeader() {
            ensureSpace(24f)
            val rect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 20f)
            paint.style = Paint.Style.FILL
            paint.color = colorNavy
            canvas.drawRoundRect(rect, 4f, 4f, paint)
            drawText("PATIENT", MARGIN + 8f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("LOCALISATION [TECH]", MARGIN + 150f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("DOSE", MARGIN + 358f, y + 13.5f, 7.2f, colorWhite, bold = true)
            drawText("FRACTIONS", MARGIN + 455f, y + 13.5f, 7.2f, colorWhite, bold = true)
            y += 21f
        }

        fun drawServiceTreatmentRow(
            patientName: String,
            locTech: String,
            dose: String,
            fractions: String,
            completed: Boolean,
            striped: Boolean
        ) {
            ensureSpace(20f)
            if (striped) {
                paint.style = Paint.Style.FILL
                paint.color = colorSurface
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 19f, paint)
            }
            drawText(patientName, MARGIN + 8f, y + 13f, 8.2f, colorInk, bold = true, maxWidth = 136f)
            drawText(locTech, MARGIN + 150f, y + 13f, 8.0f, colorMuted, bold = false, maxWidth = 200f)
            drawText(dose, MARGIN + 358f, y + 13f, 8.0f, colorNavy, bold = false, maxWidth = 90f)
            drawText(
                fractions,
                MARGIN + 455f,
                y + 13f,
                8.2f,
                if (completed) colorEmerald else colorAmber,
                bold = true,
                maxWidth = 60f
            )
            drawLine(MARGIN, y + 19f, MARGIN + CONTENT_WIDTH, y + 19f, colorBorder)
            y += 19f
        }

        fun drawProgressBar(x: Float, y: Float, width: Float, height: Float, progress: Float, fillColor: Int) {
            val clamped = progress.coerceIn(0f, 1f)
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#E2EAF2")
            canvas.drawRoundRect(RectF(x, y, x + width, y + height), height / 2f, height / 2f, paint)
            if (clamped > 0.01f) {
                paint.color = fillColor
                canvas.drawRoundRect(
                    RectF(x, y, x + (width * clamped).coerceAtLeast(height), y + height),
                    height / 2f,
                    height / 2f,
                    paint
                )
            }
        }

        fun drawPill(label: String, x: Float, top: Float, width: Float, bg: Int, fg: Int) {
            val rect = RectF(x, top, x + width, top + 16f)
            paint.style = Paint.Style.FILL
            paint.color = bg
            canvas.drawRoundRect(rect, 8f, 8f, paint)
            paint.textSize = 7.2f
            paint.typeface = boldTypeface
            val clipped = clipText(label, width - 8f)
            val tw = paint.measureText(clipped)
            paint.color = fg
            canvas.drawText(clipped, x + (width - tw) / 2f, top + 10.8f, paint)
        }

        fun drawRoundedBox(rect: RectF, radius: Float, fill: Int, stroke: Int, strokeWidth: Float = 0.8f) {
            paint.style = Paint.Style.FILL
            paint.color = fill
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.color = stroke
            paint.strokeWidth = strokeWidth
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }

        fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
            paint.style = Paint.Style.STROKE
            paint.color = color
            paint.strokeWidth = 0.6f
            canvas.drawLine(x1, y1, x2, y2, paint)
            paint.style = Paint.Style.FILL
        }

        fun drawText(
            text: String,
            x: Float,
            baselineY: Float,
            sizeSp: Float,
            color: Int,
            bold: Boolean,
            maxWidth: Float? = null
        ) {
            paint.style = Paint.Style.FILL
            paint.textSize = sizeSp
            paint.color = color
            paint.typeface = if (bold) boldTypeface else regularTypeface
            val display = if (maxWidth != null) clipText(text, maxWidth) else text
            canvas.drawText(display, x, baselineY, paint)
        }

        fun wrapText(text: String, maxWidth: Float, sizeSp: Float, bold: Boolean): List<String> {
            paint.textSize = sizeSp
            paint.typeface = if (bold) boldTypeface else regularTypeface
            val lines = mutableListOf<String>()
            text.split("\n").forEach { paragraph ->
                val words = paragraph.split(" ")
                var current = ""
                words.forEach { word ->
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        current = candidate
                    } else {
                        if (current.isNotEmpty()) lines.add(current)
                        current = word
                    }
                }
                if (current.isNotEmpty()) lines.add(current)
            }
            return lines
        }

        private fun clipText(text: String, maxWidth: Float): String {
            if (paint.measureText(text) <= maxWidth) return text
            val ellipsis = "…"
            var end = text.length
            while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
                end--
            }
            return if (end > 0) text.substring(0, end) + ellipsis else ""
        }
    }
}
