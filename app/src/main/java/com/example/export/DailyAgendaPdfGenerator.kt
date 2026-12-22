package com.example.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.AppointmentStatus
import com.example.data.ClinicalDateUtils
import java.io.ByteArrayOutputStream

object DailyAgendaPdfGenerator {

    private const val PAGE_WIDTH = 595 // A4 width in points
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2f)
    private const val MAX_Y = PAGE_HEIGHT - 44f

    private val colorNavy = Color.parseColor("#0F3D5E")
    private val colorNavyDeep = Color.parseColor("#0A2A42")
    private val colorCyan = Color.parseColor("#0B7FA8")
    private val colorEmerald = Color.parseColor("#1B7F5C")
    private val colorAmber = Color.parseColor("#B45309")
    private val colorError = Color.parseColor("#B91C1C")
    private val colorErrorSoft = Color.parseColor("#FEE2E2")
    private val colorInk = Color.parseColor("#142230")
    private val colorMuted = Color.parseColor("#546577")
    private val colorSurface = Color.parseColor("#F5F8FB")
    private val colorBorder = Color.parseColor("#D6E0EA")
    private val colorWhite = Color.WHITE

    fun generateDailyAgendaPdfBytes(snapshot: DailyAgendaSnapshot): ByteArray {
        val doc = PdfDocument()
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
        val waitingCount = activeAppts.count { it.resolvedStatus() == AppointmentStatus.ARRIVE }
        val doneCount = activeAppts.count { it.resolvedStatus() == AppointmentStatus.TERMINE }
        val conflictIds = activeAppts
            .groupBy { Pair(it.timeSlot.trim(), it.machineOrRoom.trim().lowercase()) }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.id }
            .toSet()

        val displayDate = ClinicalDateUtils.formatDisplayDate(snapshot.dateIso)
        val writer = AgendaPdfWriter(doc, "Feuille de route — $displayDate")

        try {
            val subtitle = buildString {
                append(snapshot.workspaceName.ifBlank { "Service de Radiothérapie" })
                append(" • Édité le ${ClinicalReportFormatter.nowTimestampLabel()}")
                if (!snapshot.generatedBy.isNullOrBlank()) append(" • ${snapshot.generatedBy}")
            }
            val filterNote = if (snapshot.machineFilter != null) " (${snapshot.machineFilter})" else ""
            writer.drawBanner(
                eyebrow = "RADIOSUIVI • FEUILLE DE ROUTE JOURNALIÈRE",
                title = "Planning du $displayDate$filterNote",
                subtitle = subtitle
            )

            writer.drawKpiRow(
                listOf(
                    Triple("RDV ACTIFS", activeAppts.size.toString(), colorNavy),
                    Triple("EN SALLE", waitingCount.toString(), colorAmber),
                    Triple("EFFECTUÉS", doneCount.toString(), colorEmerald),
                    Triple("CONFLITS", conflictIds.size.toString(), if (conflictIds.isNotEmpty()) colorError else colorCyan)
                )
            )
            writer.y += 14f

            if (dayAppointments.isEmpty()) {
                writer.drawEmptyNotice("Aucun rendez-vous programmé pour cette journée.")
            } else {
                val grouped = dayAppointments.groupBy { it.machineOrRoom.ifBlank { "Non précisée" } }
                    .toSortedMap(String.CASE_INSENSITIVE_ORDER)

                grouped.forEach { (machine, list) ->
                    writer.ensureSpace(58f)
                    val activeInRoom = list.count { it.resolvedStatus() != AppointmentStatus.ANNULE }
                    writer.drawSectionHeader("$machine — $activeInRoom RDV actif(s)")
                    writer.drawTableHeader()

                    list.forEachIndexed { idx, appt ->
                        val pat = patientMap[appt.patientId]
                        val linked = appt.treatmentId.takeIf { it.isNotBlank() }?.let { treatmentMap[it] }
                        val patientLine = buildString {
                            append(pat?.fullName() ?: "Patient inconnu")
                            if (!pat?.dossierNumber.isNullOrBlank()) append(" (${pat?.dossierNumber})")
                        }
                        val phoneLine = listOfNotNull(
                            pat?.phone?.takeIf { it.isNotBlank() },
                            pat?.secondaryPhone?.takeIf { it.isNotBlank() }
                        ).joinToString(" / ")

                        val actLine = buildString {
                            append(appt.resolvedType().label)
                            if (linked != null) {
                                append(" — ${linked.localisation} (${linked.fractionsCompleted}/${linked.fractionsPlanned})")
                            }
                        }
                        val notesLine = appt.notes.trim()
                        val hasConflict = appt.id in conflictIds

                        writer.drawTableRow(
                            time = appt.timeSlot,
                            patientLine = patientLine,
                            phoneLine = phoneLine,
                            actLine = actLine,
                            statusLabel = appt.resolvedStatus().label,
                            statusColor = when (appt.resolvedStatus()) {
                                AppointmentStatus.TERMINE -> colorEmerald
                                AppointmentStatus.ARRIVE -> colorAmber
                                AppointmentStatus.ABSENT, AppointmentStatus.ANNULE -> colorError
                                else -> colorCyan
                            },
                            notesLine = notesLine,
                            hasConflict = hasConflict,
                            striped = idx % 2 == 1
                        )
                    }
                    writer.y += 12f
                }
            }

            writer.finishCurrentPage()
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    private class AgendaPdfWriter(
        private val doc: PdfDocument,
        private val runningTitle: String
    ) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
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
                y += 28f
            }
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            drawLine(MARGIN, PAGE_HEIGHT - 30f, MARGIN + CONTENT_WIDTH, PAGE_HEIGHT - 30f, colorBorder)
            drawText(
                "RadioSuivi — Feuille de route générée localement • Usage clinique & organisationnel",
                MARGIN,
                PAGE_HEIGHT - 16f,
                7.5f,
                colorMuted,
                bold = false
            )
            val label = "Page $pageNumber"
            paint.textSize = 7.5f
            paint.typeface = boldTypeface
            val pw = paint.measureText(label)
            drawText(label, MARGIN + CONTENT_WIDTH - pw, PAGE_HEIGHT - 16f, 7.5f, colorNavy, bold = true)
            doc.finishPage(page)
            currentPage = null
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > MAX_Y) {
                startNewPage(includeRunningHeader = true)
            }
        }

        fun drawBanner(eyebrow: String, title: String, subtitle: String) {
            val h = 80f
            paint.style = Paint.Style.FILL
            paint.color = colorNavy
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + h), 12f, 12f, paint)
            paint.color = colorNavyDeep
            canvas.drawRoundRect(RectF(MARGIN + CONTENT_WIDTH - 104f, y, MARGIN + CONTENT_WIDTH, y + h), 12f, 12f, paint)
            paint.color = colorCyan
            canvas.drawRect(MARGIN, y + h - 5f, MARGIN + CONTENT_WIDTH, y + h, paint)

            drawText(eyebrow, MARGIN + 18f, y + 23f, 8f, Color.parseColor("#B5E4F5"), bold = true)
            drawText(title, MARGIN + 18f, y + 47f, 17f, colorWhite, bold = true, maxWidth = CONTENT_WIDTH - 36f)
            drawText(subtitle, MARGIN + 18f, y + 64f, 8.3f, Color.parseColor("#DCEBF4"), bold = false, maxWidth = CONTENT_WIDTH - 36f)
            y += h + 14f
        }

        fun drawKpiRow(items: List<Triple<String, String, Int>>) {
            ensureSpace(52f)
            val gap = 8f
            val tileW = (CONTENT_WIDTH - gap * (items.size - 1)) / items.size
            val tileH = 46f
            items.forEachIndexed { idx, (label, value, color) ->
                val x = MARGIN + idx * (tileW + gap)
                drawRoundedBox(RectF(x, y, x + tileW, y + tileH), 8f, colorSurface, colorBorder)
                paint.style = Paint.Style.FILL
                paint.color = color
                canvas.drawRect(x + 10f, y + 8f, x + 28f, y + 10.5f, paint)
                drawText(value, x + 10f, y + 28f, 13.5f, color, bold = true, maxWidth = tileW - 18f)
                drawText(label, x + 10f, y + 40f, 6.8f, colorMuted, bold = true, maxWidth = tileW - 18f)
            }
            y += tileH
        }

        fun drawSectionHeader(title: String) {
            ensureSpace(26f)
            paint.style = Paint.Style.FILL
            paint.color = colorCyan
            canvas.drawRoundRect(RectF(MARGIN, y + 1f, MARGIN + 4f, y + 15f), 2f, 2f, paint)
            drawText(title, MARGIN + 10f, y + 12.5f, 10.5f, colorNavy, bold = true, maxWidth = CONTENT_WIDTH - 16f)
            y += 20f
        }

        fun drawEmptyNotice(text: String) {
            ensureSpace(32f)
            drawRoundedBox(RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 28f), 6f, colorSurface, colorBorder)
            drawText(text, MARGIN + 12f, y + 17.5f, 9f, colorMuted, bold = false)
            y += 36f
        }

        fun drawTableHeader() {
            ensureSpace(24f)
            paint.style = Paint.Style.FILL
            paint.color = colorNavy
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 19f), 4f, 4f, paint)
            drawText("HEURE", MARGIN + 8f, y + 13f, 7.1f, colorWhite, bold = true)
            drawText("PATIENT / IP / TÉL.", MARGIN + 56f, y + 13f, 7.1f, colorWhite, bold = true)
            drawText("ACTE / LOCALISATION", MARGIN + 226f, y + 13f, 7.1f, colorWhite, bold = true)
            drawText("STATUT / NOTES", MARGIN + 392f, y + 13f, 7.1f, colorWhite, bold = true)
            y += 20f
        }

        fun drawTableRow(
            time: String,
            patientLine: String,
            phoneLine: String,
            actLine: String,
            statusLabel: String,
            statusColor: Int,
            notesLine: String,
            hasConflict: Boolean,
            striped: Boolean
        ) {
            val rowHeight = if (phoneLine.isNotBlank() || notesLine.isNotBlank() || hasConflict) 30f else 22f
            ensureSpace(rowHeight + 2f)
            if (hasConflict) {
                paint.style = Paint.Style.FILL
                paint.color = colorErrorSoft
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowHeight, paint)
            } else if (striped) {
                paint.style = Paint.Style.FILL
                paint.color = colorSurface
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowHeight, paint)
            }

            drawText(time, MARGIN + 8f, y + 13f, 8.6f, if (hasConflict) colorError else colorNavy, bold = true, maxWidth = 44f)
            drawText(patientLine, MARGIN + 56f, y + 12.5f, 8.2f, colorInk, bold = true, maxWidth = 164f)
            if (phoneLine.isNotBlank()) {
                drawText(phoneLine, MARGIN + 56f, y + 23.5f, 7.2f, colorMuted, bold = false, maxWidth = 164f)
            }

            drawText(actLine, MARGIN + 226f, y + 12.5f, 8.0f, colorInk, bold = false, maxWidth = 160f)
            if (hasConflict) {
                drawText("⚠ Conflit de créneau", MARGIN + 226f, y + 23.5f, 7.0f, colorError, bold = true, maxWidth = 160f)
            }

            drawText(statusLabel, MARGIN + 392f, y + 12.5f, 7.8f, statusColor, bold = true, maxWidth = 124f)
            if (notesLine.isNotBlank()) {
                drawText(notesLine, MARGIN + 392f, y + 23.5f, 7.0f, colorMuted, bold = false, maxWidth = 124f)
            }

            drawLine(MARGIN, y + rowHeight, MARGIN + CONTENT_WIDTH, y + rowHeight, colorBorder)
            y += rowHeight
        }

        private fun drawRoundedBox(rect: RectF, radius: Float, fill: Int, stroke: Int) {
            paint.style = Paint.Style.FILL
            paint.color = fill
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.color = stroke
            paint.strokeWidth = 0.8f
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }

        private fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
            paint.style = Paint.Style.STROKE
            paint.color = color
            paint.strokeWidth = 0.6f
            canvas.drawLine(x1, y1, x2, y2, paint)
            paint.style = Paint.Style.FILL
        }

        private fun drawText(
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
