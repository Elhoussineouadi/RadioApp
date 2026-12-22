package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CalendarDayCell
import com.example.data.ClinicalDateUtils
import com.example.ui.theme.ClinicalMonoSmall
import com.example.ui.theme.StatusAmber

enum class CalendarDisplayMode {
    MONTH,
    WEEK
}

data class CalendarDayMarker(
    val activeCount: Int,
    val hasWaiting: Boolean,
    val allCompleted: Boolean,
    val hasConflict: Boolean
)

@Composable
fun ClinicalCalendarCard(
    selectedDateIso: String,
    todayIso: String,
    mode: CalendarDisplayMode,
    dayMarkers: Map<String, CalendarDayMarker>,
    onSelectDate: (String) -> Unit,
    onShiftWeek: (Int) -> Unit,
    onModeChange: (CalendarDisplayMode) -> Unit,
    onOpenDatePicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialYearMonth = remember(selectedDateIso) {
        ClinicalDateUtils.parseIsoYearMonth(selectedDateIso)
    }
    var visibleYear by remember { mutableIntStateOf(initialYearMonth.first) }
    var visibleMonth by remember { mutableIntStateOf(initialYearMonth.second) }

    LaunchedEffect(selectedDateIso) {
        val (y, m) = ClinicalDateUtils.parseIsoYearMonth(selectedDateIso)
        visibleYear = y
        visibleMonth = m
    }

    val monthCells = remember(visibleYear, visibleMonth) {
        ClinicalDateUtils.buildMonthGridDays(visibleYear, visibleMonth)
    }
    val weekCells = remember(selectedDateIso) {
        ClinicalDateUtils.buildWeekStripDays(selectedDateIso)
    }
    val (todayYear, todayMonth) = remember(todayIso) {
        ClinicalDateUtils.parseIsoYearMonth(todayIso)
    }
    val showTodayJump = selectedDateIso != todayIso ||
        (mode == CalendarDisplayMode.MONTH && (visibleYear != todayYear || visibleMonth != todayMonth))

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("clinical_calendar_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar: Navigation arrows + Month/Year + Mode toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = {
                            if (mode == CalendarDisplayMode.MONTH) {
                                val (ny, nm) = ClinicalDateUtils.shiftYearMonth(visibleYear, visibleMonth, -1)
                                visibleYear = ny
                                visibleMonth = nm
                            } else {
                                onShiftWeek(-7)
                            }
                        },
                        modifier = Modifier.testTag("calendar_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(
                                if (mode == CalendarDisplayMode.MONTH) R.string.agenda_prev_month
                                else R.string.agenda_prev_week
                            ),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClick = onOpenDatePicker)
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp)
                            .testTag("calendar_month_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = stringResource(R.string.agenda_pick_date),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = ClinicalDateUtils.monthYearLabel(visibleYear, visibleMonth),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            if (mode == CalendarDisplayMode.MONTH) {
                                val (ny, nm) = ClinicalDateUtils.shiftYearMonth(visibleYear, visibleMonth, 1)
                                visibleYear = ny
                                visibleMonth = nm
                            } else {
                                onShiftWeek(7)
                            }
                        },
                        modifier = Modifier.testTag("calendar_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(
                                if (mode == CalendarDisplayMode.MONTH) R.string.agenda_next_month
                                else R.string.agenda_next_week
                            ),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Secondary row: Mode Switcher (Mois / Semaine) + Aujourd'hui jump button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        CalendarModeTab(
                            label = stringResource(R.string.agenda_calendar_mode_month),
                            selected = mode == CalendarDisplayMode.MONTH,
                            onClick = { onModeChange(CalendarDisplayMode.MONTH) },
                            tag = "calendar_mode_month"
                        )
                        CalendarModeTab(
                            label = stringResource(R.string.agenda_calendar_mode_week),
                            selected = mode == CalendarDisplayMode.WEEK,
                            onClick = { onModeChange(CalendarDisplayMode.WEEK) },
                            tag = "calendar_mode_week"
                        )
                    }
                }

                if (showTodayJump) {
                    TextButton(
                        onClick = {
                            visibleYear = todayYear
                            visibleMonth = todayMonth
                            onSelectDate(todayIso)
                        },
                        modifier = Modifier.testTag("calendar_today_button")
                    ) {
                        Text(
                            text = stringResource(R.string.agenda_calendar_today),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Calendar Grid / Strip with smooth transition
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                },
                label = "calendar_mode_transition"
            ) { activeMode ->
                when (activeMode) {
                    CalendarDisplayMode.MONTH -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                ClinicalDateUtils.frenchWeekdayInitials.forEach { dayInitial ->
                                    Text(
                                        text = dayInitial,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            }
                            monthCells.chunked(7).forEach { weekRow ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    weekRow.forEach { cell ->
                                        MonthDayCellView(
                                            cell = cell,
                                            isSelected = cell.isoDate == selectedDateIso,
                                            isToday = cell.isoDate == todayIso,
                                            marker = dayMarkers[cell.isoDate],
                                            onClick = { onSelectDate(cell.isoDate) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    CalendarDisplayMode.WEEK -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            weekCells.forEach { cell ->
                                WeekDayCellView(
                                    cell = cell,
                                    weekdayLabel = ClinicalDateUtils.frenchWeekdayShort
                                        .getOrElse(cell.weekdayIndex) { "" },
                                    isSelected = cell.isoDate == selectedDateIso,
                                    isToday = cell.isoDate == todayIso,
                                    marker = dayMarkers[cell.isoDate],
                                    onClick = { onSelectDate(cell.isoDate) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Compact Legend Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CalendarLegendItem(
                    color = MaterialTheme.colorScheme.secondary,
                    label = stringResource(R.string.agenda_legend_planned)
                )
                CalendarLegendItem(
                    color = StatusAmber,
                    label = stringResource(R.string.agenda_legend_waiting)
                )
                CalendarLegendItem(
                    color = MaterialTheme.colorScheme.tertiary,
                    label = stringResource(R.string.agenda_legend_done)
                )
                CalendarLegendItem(
                    color = MaterialTheme.colorScheme.error,
                    label = stringResource(R.string.agenda_legend_conflict)
                )
            }
        }
    }
}

@Composable
private fun CalendarModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val bgColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp)
            .testTag(tag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun MonthDayCellView(
    cell: CalendarDayCell,
    isSelected: Boolean,
    isToday: Boolean,
    marker: CalendarDayMarker?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderMod = if (isToday && !isSelected) {
        Modifier.border(
            width = 1.5.dp,
            color = MaterialTheme.colorScheme.secondary,
            shape = RoundedCornerShape(12.dp)
        )
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .then(borderMod)
            .clickable(onClick = onClick)
            .testTag("calendar_day_${cell.isoDate}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = cell.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(3.dp))
            if (marker != null && marker.activeCount > 0) {
                DayMarkerDots(marker = marker, onPrimarySurface = isSelected)
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun WeekDayCellView(
    cell: CalendarDayCell,
    weekdayLabel: String,
    isSelected: Boolean,
    isToday: Boolean,
    marker: CalendarDayMarker?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val primaryTextColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subTextColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("calendar_week_day_${cell.isoDate}")
    ) {
        Text(
            text = weekdayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = subTextColor,
            maxLines = 1
        )
        Text(
            text = cell.dayOfMonth.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = primaryTextColor,
            fontWeight = FontWeight.Bold
        )
        if (marker != null && marker.activeCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                DayMarkerDots(marker = marker, onPrimarySurface = isSelected, maxDots = 1)
                Text(
                    text = marker.activeCount.toString(),
                    style = ClinicalMonoSmall,
                    color = primaryTextColor
                )
            }
        } else {
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun DayMarkerDots(
    marker: CalendarDayMarker,
    onPrimarySurface: Boolean,
    maxDots: Int = 3
) {
    val dotColor = when {
        marker.hasConflict -> MaterialTheme.colorScheme.error
        marker.hasWaiting -> StatusAmber
        marker.allCompleted -> MaterialTheme.colorScheme.tertiary
        onPrimarySurface -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.secondary
    }
    val dotCount = marker.activeCount.coerceIn(1, maxDots)
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(dotCount) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun CalendarLegendItem(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
