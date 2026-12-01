package com.hydrobox.app.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.hydrobox.app.api.ApiMeasurement
import com.hydrobox.app.api.ApiAutomationExecution
import com.hydrobox.app.api.ApiCommand
import com.hydrobox.app.api.ApiSensor
import com.hydrobox.app.api.ApiSensorRange
import com.hydrobox.app.api.HydroDomainApi
import com.hydrobox.app.ui.components.DomainDataStatusBanner
import java.time.Duration
import java.time.Instant
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hydrobox.app.ui.components.HydroCard
import com.hydrobox.app.ui.components.SegmentedChip
import com.hydrobox.app.ui.components.SegmentedVariant
import com.hydrobox.app.ui.theme.BrandPrimary
import com.hydrobox.app.ui.model.HistoryEventKind
import com.hydrobox.app.ui.model.buildHistoryEvents
import com.hydrobox.app.ui.model.formatLocalTimestamp
import com.hydrobox.app.ui.model.formatSensorReading
import com.hydrobox.app.ui.model.readingSubtitle
import com.hydrobox.app.ui.model.TimedReading
import com.hydrobox.app.ui.model.telemetrySeries
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    paddingValues: PaddingValues,
    api: HydroDomainApi,
    scopes: Set<String> = emptySet()
) {
    var range by remember { mutableStateOf(TimeRange.Last7d) }
    var metric by remember { mutableStateOf(Metric.PH) }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var records by remember(api) { mutableStateOf<List<ApiMeasurement>>(emptyList()) }
    var hasOlderRecords by remember(api) { mutableStateOf(false) }
    var loadingMeasurements by remember(api) { mutableStateOf(true) }
    var readingsError by remember(api) { mutableStateOf(false) }
    var commands by remember { mutableStateOf<List<ApiCommand>>(emptyList()) }
    var executions by remember { mutableStateOf<List<ApiAutomationExecution>>(emptyList()) }
    var actuatorNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var automationNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var sensorsByKey by remember { mutableStateOf<Map<String, ApiSensor>>(emptyMap()) }
    var rangesByKey by remember { mutableStateOf<Map<String, ApiSensorRange>>(emptyMap()) }

    LaunchedEffect(api) {
        try {
            sensorsByKey = api.sensors()
                .filter(ApiSensor::active)
                .associateBy(ApiSensor::sensorKey)
            val activeCycle = api.activeCycle()
            rangesByKey = activeCycle?.cropKey
                ?.let { api.sensorRanges(it).associateBy(ApiSensorRange::sensorKey) }
                .orEmpty()
            if ("command:read" in scopes) {
                commands = api.commands(limit = 100).items
                actuatorNames = api.actuators().associate { it.actuatorKey to it.name }
            }
            if ("automation:read" in scopes) {
                executions = api.automationExecutions(limit = 100).items
                automationNames = api.automations(limit = 100).items.associate { it.ruleUuid to it.name }
            }
        } catch (e: Exception) {
            error = "No se pudieron cargar todos los datos del historial"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(api) {
        try {
            val page = api.measurements(limit = 100)
            records = page.items
            hasOlderRecords = page.hasMore
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readingsError = true
        } finally {
            loadingMeasurements = false
        }
    }

    val availableMetrics = remember(sensorsByKey) {
        Metric.entries.filter { it.sensorKey in sensorsByKey }
    }
    LaunchedEffect(availableMetrics) {
        if (availableMetrics.isNotEmpty() && metric !in availableMetrics) {
            metric = availableMetrics.first()
        }
    }
    val sensor = sensorsByKey[metric.sensorKey]
    val optimum = rangesByKey[metric.sensorKey]
    val points = remember(records, range, metric, sensor) {
        if (sensor == null) emptyList()
        else telemetrySeries(records, metric.sensorKey, range.duration?.let { Instant.now().minus(it) })
    }
    val metricLabel = sensor?.name ?: metric.fallbackLabel
    val historyEvents = remember(commands, executions, actuatorNames, automationNames) {
        buildHistoryEvents(
            commands = commands,
            executions = executions,
            actuatorNames = actuatorNames,
            automationNames = automationNames,
            limit = 8
        )
    }

    Column(
        Modifier
            .padding(paddingValues)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        DomainDataStatusBanner(api)

        if (loading) {
            Text(
                "Cargando mediciones...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (error != null) {
            Text(
                error!!,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }

        // ===================== Filtros =====================
        SectionTitle("Periodo")
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(TimeRange.entries.toList()) { item ->
                SegmentedChip(
                    text = item.label,
                    selected = item == range,
                    onClick = { range = item },
                    variant = SegmentedVariant.Primary
                )
            }
        }

        SectionTitle("Sensor")
        if (availableMetrics.isEmpty() && !loading) {
            Text(
                "No hay sensores activos en el catálogo.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(
                maxItemsInEachRow = 3,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableMetrics.forEach { m ->
                    SegmentedChip(
                        text = sensorsByKey[m.sensorKey]?.name ?: m.fallbackLabel,
                        selected = m == metric,
                        onClick = { metric = m },
                        variant = SegmentedVariant.Tonal
                    )
                }
            }
        }

        HydroCard(
            title = metricLabel + (sensor?.unitSymbol?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
            subtitle = "${range.label} · ${points.size} ${if (points.size == 1) "lectura" else "lecturas"}",
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {

                if (readingsError || loadingMeasurements || sensor == null || points.isEmpty()) {
                    Text(
                        when {
                            readingsError -> "No se pudieron cargar las mediciones."
                            loadingMeasurements || loading -> "Consultando mediciones…"
                            else -> "Sin lecturas en este periodo."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    HistoryTrendChart(points = points, sensorKey = metric.sensorKey, optimum = optimum)
                    StatsRow(points = points, sensor = sensor)
                    if (optimum != null) {
                        Text(
                            "Rango óptimo ${formatSensorReading(sensor, optimum.minValue)} a ${formatSensorReading(sensor, optimum.maxValue)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasOlderRecords) {
                        Text("La gráfica usa las 100 mediciones más recientes disponibles.", style = MaterialTheme.typography.bodySmall)
                    }
                    val latest = records
                        .filter { it.readings.containsKey(metric.sensorKey) }
                        .maxByOrNull(ApiMeasurement::capturedAt)
                    latest?.let {
                        Text(
                            readingSubtitle(it, metric.sensorKey),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ===================== Eventos =====================
        HydroCard(
            title = "Eventos",
            subtitle = "Comandos y ejecuciones registrados por la plataforma",
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (historyEvents.isEmpty()) {
                    Text(
                        "No hay órdenes ni ejecuciones registradas.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    historyEvents.forEach { event ->
                        TimelineEventRow(
                            icon = if (event.kind == HistoryEventKind.COMMAND) {
                                Icons.Filled.Bolt
                            } else {
                                Icons.Filled.Schedule
                            },
                            title = event.title,
                            subtitle = "${event.detail} · ${formatLocalTimestamp(event.occurredAt)}",
                            accent = if (event.failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                BrandPrimary
                            }
                        )
                    }
                }
            }
        }
    }
}

/* ===================== UI helpers ===================== */

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsRow(points: List<TimedReading>, sensor: ApiSensor) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatPill("Mín", formatSensorReading(sensor, points.minOf(TimedReading::value)))
        StatPill("Prom", formatSensorReading(sensor, points.map(TimedReading::value).average()))
        StatPill("Máx", formatSensorReading(sensor, points.maxOf(TimedReading::value)))
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
private fun TimelineEventRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(6.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .25f))
            )
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = .15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
            }
            Box(
                Modifier
                    .width(2.dp)
                    .height(24.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .25f))
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

private enum class TimeRange(val label: String, val duration: Duration?) {
    Today("24 h", Duration.ofDays(1)),
    Last7d("7 días", Duration.ofDays(7)),
    Last30d("30 días", Duration.ofDays(30)),
    Last90d("90 días", Duration.ofDays(90)),
    All("Todo", null)
}

private enum class Metric(val fallbackLabel: String, val sensorKey: String) {
    PH("pH", "ph"), ORP("ORP", "orp"), WaterTemp("Temp Agua", "water_temperature"),
    AirTemp("Temp Aire", "air_temperature"), Humidity("Humedad", "air_humidity"),
    Level("Nivel Agua", "water_level")
}
