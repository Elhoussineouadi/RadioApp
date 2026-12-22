package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ClinicalDateUtils
import com.example.data.PatientWithTreatments
import com.example.ui.PatientFilter
import com.example.ui.components.CompactKpiTile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FractionProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.components.TechniqueBadge
import com.example.ui.theme.ClinicalMonoSmall

@Composable
fun PatientsScreen(
    items: List<PatientWithTreatments>,
    searchQuery: String,
    activeFilter: PatientFilter,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (PatientFilter) -> Unit,
    onPatientClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalPatients = items.size
    val activeTreatmentsCount = remember(items) {
        items.sumOf { p -> p.treatments.count { !it.completedStatus() } }
    }
    val totalSessionsDone = remember(items) {
        items.sumOf { it.totalFractionsCompleted() }
    }

    val filteredItems = remember(items, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        items.filter { entry ->
            val matchesFilter = when (activeFilter) {
                PatientFilter.ALL -> true
                PatientFilter.IN_PROGRESS -> entry.hasActiveTreatment()
                PatientFilter.COMPLETED -> entry.allCompleted()
            }
            val matchesSearch = if (q.isEmpty()) {
                true
            } else {
                entry.patient.nom.lowercase().contains(q) ||
                    entry.patient.prenom.lowercase().contains(q) ||
                    entry.patient.origine.lowercase().contains(q) ||
                    entry.patient.dossierNumber.lowercase().contains(q) ||
                    entry.treatments.any { tr ->
                        tr.localisation.lowercase().contains(q) ||
                            tr.technique.lowercase().contains(q)
                    }
            }
            matchesFilter && matchesSearch
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "kpi_strip") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactKpiTile(
                        label = "Patients",
                        value = totalPatients.toString(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "En cours",
                        value = activeTreatmentsCount.toString(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        label = "Séances",
                        value = totalSessionsDone.toString(),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "search_bar") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.patients_search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.patients_clear_search),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("patients_search_input")
                )
            }

            item(key = "filter_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == PatientFilter.ALL,
                        onClick = { onFilterChange(PatientFilter.ALL) },
                        label = { Text(stringResource(R.string.patients_filter_all)) },
                        modifier = Modifier.testTag("filter_patients_all")
                    )
                    FilterChip(
                        selected = activeFilter == PatientFilter.IN_PROGRESS,
                        onClick = { onFilterChange(PatientFilter.IN_PROGRESS) },
                        label = { Text(stringResource(R.string.patients_filter_active)) },
                        modifier = Modifier.testTag("filter_patients_active")
                    )
                    FilterChip(
                        selected = activeFilter == PatientFilter.COMPLETED,
                        onClick = { onFilterChange(PatientFilter.COMPLETED) },
                        label = { Text(stringResource(R.string.patients_filter_completed)) },
                        modifier = Modifier.testTag("filter_patients_completed")
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                item(key = "empty_patients") {
                    Spacer(modifier = Modifier.height(8.dp))
                    EmptyStateCard(
                        icon = Icons.Filled.PersonSearch,
                        title = if (items.isEmpty()) {
                            stringResource(R.string.patients_empty_title)
                        } else {
                            stringResource(R.string.patients_search_empty_title)
                        },
                        subtitle = if (items.isEmpty()) {
                            stringResource(R.string.patients_empty_subtitle)
                        } else {
                            stringResource(R.string.patients_search_empty_subtitle)
                        }
                    )
                }
            } else {
                items(
                    items = filteredItems,
                    key = { it.patient.id }
                ) { entry ->
                    PatientClinicalCard(
                        entry = entry,
                        onClick = { onPatientClick(entry.patient.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PatientClinicalCard(
    entry: PatientWithTreatments,
    onClick: () -> Unit
) {
    val patient = entry.patient
    val latestTreatment = entry.treatments.firstOrNull()

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("patient_card_${patient.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = patient.initials(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = patient.fullName(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = patient.origine.ifBlank {
                                    stringResource(R.string.detail_origin_unspecified)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (patient.dossierNumber.isNotBlank()) {
                            Text(
                                text = "• ${patient.dossierNumber}",
                                style = ClinicalMonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (entry.treatments.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Aucune localisation enregistrée — appuyez pour ajouter",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Localisations summary tags
                if (entry.treatments.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        entry.treatments.forEach { tr ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "${tr.localisation} • ${ClinicalDateUtils.formatGy(tr.doseTotalGy)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (latestTreatment != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = latestTreatment.localisation,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(ClinicalDateUtils.formatDisplayDate(latestTreatment.startDate))
                                    if (latestTreatment.endDate.isNotBlank()) {
                                        append(" → ")
                                        append(ClinicalDateUtils.formatDisplayDate(latestTreatment.endDate))
                                    }
                                },
                                style = ClinicalMonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TechniqueBadge(technique = latestTreatment.technique)
                            StatusPill(isCompleted = latestTreatment.completedStatus())
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Dose totale : ${ClinicalDateUtils.formatGy(latestTreatment.doseTotalGy)}",
                            style = ClinicalMonoSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${ClinicalDateUtils.formatGyNumber(latestTreatment.dosePerFractionGy())} Gy/fr",
                            style = ClinicalMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FractionProgressBar(
                        completed = latestTreatment.fractionsCompleted,
                        planned = latestTreatment.fractionsPlanned,
                        isCompleted = latestTreatment.completedStatus()
                    )
                }
            }
        }
    }
}
