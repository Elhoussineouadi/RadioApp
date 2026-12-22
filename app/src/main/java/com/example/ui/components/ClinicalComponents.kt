package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppointmentStatus
import com.example.data.AppointmentType
import com.example.data.CareStage
import com.example.data.ClinicalDateUtils
import com.example.ui.theme.ClinicalMonoLarge
import com.example.ui.theme.ClinicalMonoMedium
import com.example.ui.theme.ClinicalMonoSmall
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberBg
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bespoke precision radiotherapy radial arc gauge with calibrated tick marks.
 */
@Composable
fun DoseArcGauge(
    progress: Float,
    centerValue: String,
    centerSubtitle: String,
    modifier: Modifier = Modifier,
    gaugeSize: Dp = 112.dp,
    activeColor: Color = MaterialTheme.colorScheme.secondary,
    trackColor: Color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
    valueColor: Color = MaterialTheme.colorScheme.onPrimary,
    subtitleColor: Color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
) {
    val animatedSweep by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
        label = "dose_arc_sweep"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(gaugeSize)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = size.minDimension * 0.085f
            val inset = strokePx + 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val startAngle = 150f
            val totalSweep = 240f

            // Calibrated radiotherapy gantry ticks around the outer perimeter
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension / 2f - 2.dp.toPx()
            val tickCount = 12
            for (i in 0..tickCount) {
                val angleDeg = startAngle + (totalSweep * i / tickCount)
                val rad = Math.toRadians(angleDeg.toDouble())
                val tickLen = if (i % 3 == 0) 5.dp.toPx() else 2.5.dp.toPx()
                val start = Offset(
                    x = center.x + (outerR - tickLen) * cos(rad).toFloat(),
                    y = center.y + (outerR - tickLen) * sin(rad).toFloat()
                )
                val end = Offset(
                    x = center.x + outerR * cos(rad).toFloat(),
                    y = center.y + outerR * sin(rad).toFloat()
                )
                drawLine(
                    color = trackColor.copy(alpha = (trackColor.alpha * 1.4f).coerceAtMost(0.55f)),
                    start = start,
                    end = end,
                    strokeWidth = if (i % 3 == 0) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track arc
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active progress arc
            if (animatedSweep > 0.005f) {
                drawArc(
                    color = activeColor,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            Text(
                text = centerValue,
                style = ClinicalMonoLarge,
                color = valueColor,
                maxLines = 1
            )
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subtitleColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Atmospheric dark clinical surface with subtle concentric radiotherapy reticle arcs.
 */
@Composable
fun ClinicalHeroSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val startColor = MaterialTheme.colorScheme.primary
    val endColor = Color(
        red = (startColor.red * 0.72f).coerceIn(0f, 1f),
        green = (startColor.green * 0.85f).coerceIn(0f, 1f),
        blue = (startColor.blue * 1.05f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val arcTint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.08f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    colors = listOf(startColor, endColor)
                )
            )
            .drawBehind {
                val reticleCenter = Offset(size.width * 0.9f, size.height * 0.18f)
                val baseRadius = size.minDimension * 0.45f
                listOf(1f, 1.45f, 1.9f).forEach { factor ->
                    drawCircle(
                        color = arcTint,
                        radius = baseRadius * factor,
                        center = reticleCenter,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                drawLine(
                    color = arcTint,
                    start = Offset(reticleCenter.x - baseRadius * 2f, reticleCenter.y),
                    end = Offset(reticleCenter.x + baseRadius * 0.4f, reticleCenter.y),
                    strokeWidth = 1.dp.toPx()
                )
            },
        content = content
    )
}

@Composable
fun PatientMonogramAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    inverted: Boolean = false
) {
    val containerColor = if (inverted) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (inverted) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
    ) {
        Text(
            text = initials,
            style = if (size >= 52.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            color = contentColor,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun TechniqueBadge(
    technique: String,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor) = techniqueColors(technique)
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = technique,
            style = ClinicalMonoSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun techniqueColors(technique: String): Pair<Color, Color> {
    val normalized = technique.uppercase(Locale.US)
    return when {
        normalized.contains("VMAT") -> Pair(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        normalized.contains("IMRT") -> Pair(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        normalized.contains("SBRT") || normalized.contains("SRS") -> Pair(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        else -> Pair(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun StatusPill(
    isCompleted: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isCompleted) MaterialTheme.colorScheme.tertiaryContainer else StatusAmberBg
    val contentColor = if (isCompleted) MaterialTheme.colorScheme.onTertiaryContainer else StatusAmber
    val label = if (isCompleted) {
        stringResource(R.string.treatment_status_completed)
    } else {
        stringResource(R.string.treatment_status_in_progress)
    }

    Surface(
        color = bgColor,
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(contentColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun CareStageBadge(
    stage: CareStage,
    modifier: Modifier = Modifier
) {
    val (bgColor, contentColor) = when (stage) {
        CareStage.EN_ATTENTE -> StatusAmberBg to StatusAmber
        CareStage.SIMULATION -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        CareStage.PLANIFICATION -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        CareStage.EN_TRAITEMENT -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        CareStage.SUIVI -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = stage.label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun AppointmentTypeBadge(
    type: AppointmentType,
    modifier: Modifier = Modifier
) {
    val (bgColor, contentColor) = when (type) {
        AppointmentType.SEANCE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        AppointmentType.SIMULATION -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        AppointmentType.CONSULTATION -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        AppointmentType.CONTROLE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        AppointmentType.DOSIMETRIE -> StatusAmberBg to StatusAmber
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = type.label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun AppointmentStatusPill(
    status: AppointmentStatus,
    modifier: Modifier = Modifier
) {
    val (bgColor, contentColor) = when (status) {
        AppointmentStatus.PLANIFIE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        AppointmentStatus.CONFIRME -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        AppointmentStatus.ARRIVE -> StatusAmberBg to StatusAmber
        AppointmentStatus.TERMINE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        AppointmentStatus.ABSENT -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        AppointmentStatus.ANNULE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.outline
    }
    Surface(
        color = bgColor,
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(contentColor)
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

fun dialPatientPhone(context: Context, rawPhone: String) {
    val sanitized = rawPhone.replace(Regex("[^0-9+*#\\-]"), "").take(24)
    if (sanitized.isEmpty()) return
    val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", sanitized, null))
    runCatching { context.startActivity(intent) }
}

fun sharePlainText(context: Context, subject: String, text: String, chooserTitle: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, chooserTitle)) }
}

@Composable
fun FractionProgressBar(
    completed: Long,
    planned: Long,
    isCompleted: Boolean,
    modifier: Modifier = Modifier
) {
    val targetRatio = if (planned > 0L) {
        (completed.toFloat() / planned.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
        label = "fraction_progress"
    )
    val percentage = (targetRatio * 100f).toInt()
    val barColor = if (isCompleted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "$completed / $planned",
                    style = ClinicalMonoMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (planned > 1L) "séances" else "séance",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "$percentage%",
                style = ClinicalMonoSmall,
                color = barColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
fun CompactKpiTile(
    label: String,
    value: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = ClinicalMonoLarge,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ClinicalErrorBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
fun DestructiveConfirmDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 34.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onAction,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.height(48.dp)
                ) {
                    if (actionIcon != null) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(text = actionLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicalDatePickerDialog(
    initialIsoDate: String,
    onDateSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val initialMillis = ClinicalDateUtils.isoToMillisUtc(initialIsoDate)
        ?: ClinicalDateUtils.isoToMillisUtc(ClinicalDateUtils.todayIso())
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        onDateSelected(ClinicalDateUtils.millisToIsoUtc(millis))
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}
