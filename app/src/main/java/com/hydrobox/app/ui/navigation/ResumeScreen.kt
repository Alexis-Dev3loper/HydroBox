package com.hydrobox.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.hydrobox.app.api.ApiMeasurement
import com.hydrobox.app.api.ApiSensor
import com.hydrobox.app.api.HydroDomainApi
import com.hydrobox.app.ui.components.DomainDataStatusBanner
import com.hydrobox.app.ui.model.Crop
import com.hydrobox.app.ui.model.formatSensorReading
import com.hydrobox.app.ui.model.readingSubtitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class SensorCardData(
    val title: String,
    val valueText: String,
    val subtitle: String,
    val icon: @Composable () -> Unit,
    val percent: Float? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResumeScreen(paddingValues: PaddingValues, api: HydroDomainApi) {
    var currentCrop by remember { mutableStateOf<Crop?>(null) }
    var currentCropName by remember { mutableStateOf<String?>(null) }
    var totalDays by remember { mutableStateOf<Int?>(null) }
    var startEpoch by remember { mutableStateOf<Long?>(null) }
    var cropLoading by remember { mutableStateOf(true) }
    var cropError by remember { mutableStateOf<String?>(null) }

    // reloj para que el día se actualice solo
    val now by produceState(initialValue = System.currentTimeMillis(), startEpoch) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000L)
        }
    }

    LaunchedEffect(api) {
        try {
            val catalog = api.crops().associateBy { it.cropKey }
            val cycle = api.activeCycle()
            val crop = cycle?.cropKey?.let(Crop::fromKey)
            val catalogCrop = cycle?.cropKey?.let(catalog::get)
            currentCrop = crop
            currentCropName = catalogCrop?.name ?: crop?.fallbackDisplayName
            totalDays = cycle?.plannedDurationDays
                ?: catalogCrop?.defaultCycleDays
            startEpoch = cycle?.startedAt?.toEpochMilli()
            cropError = null
        } catch (_: Exception) {
            cropError = "No se pudo cargar el ciclo de cultivo activo."
        } finally {
            cropLoading = false
        }
    }

    val autoDay = remember(startEpoch, now, totalDays) {
        val start = startEpoch
        val duration = totalDays
        if (start == null || duration == null) 1
        else {
            val diffMillis = (now - start).coerceAtLeast(0L)
            val days = (diffMillis / 86_400_000L).toInt() + 1
            days.coerceIn(1, duration)
        }
    }

    var currentDay by remember(autoDay) { mutableIntStateOf(autoDay) }

    LaunchedEffect(autoDay) {
        if (autoDay > currentDay) currentDay = autoDay
    }

    // --- sensores: último registro de la API cada 15s ---
    var latest by remember { mutableStateOf<ApiMeasurement?>(null) }
    var sensorCatalog by remember { mutableStateOf<List<ApiSensor>>(emptyList()) }
    var sensorsError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(api) {
        try {
            sensorCatalog = api.sensors()
                .filter(ApiSensor::active)
                .sortedBy(ApiSensor::displayOrder)
        } catch (_: Exception) {
            sensorsError = "No se pudo cargar el catálogo de sensores."
            return@LaunchedEffect
        }
        while (true) {
            try {
                latest = api.measurements(limit = 1).items.firstOrNull()
                sensorsError = null
            } catch (e: Exception) {
                sensorsError = "No se pudieron cargar los datos de los sensores."
            }
            delay(15_000L)
        }
    }

    val sensors = remember(latest, sensorCatalog, now) {
        sensorCatalog.map { sensor ->
            val measurement = latest
            SensorCardData(
                title = sensor.name,
                valueText = formatSensorReading(sensor, measurement?.readings?.get(sensor.sensorKey)),
                subtitle = readingSubtitle(
                    measurement = measurement,
                    sensorKey = sensor.sensorKey,
                    now = java.time.Instant.ofEpochMilli(now)
                ),
                icon = { Icon(sensorSummaryIcon(sensor.sensorKey), contentDescription = null) }
            )
        }
    }

    Column(
        Modifier
            .padding(paddingValues)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        DomainDataStatusBanner(api)
        val crop = currentCrop
        if (cropLoading) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (crop == null) {
            Text(
                cropError ?: "No hay un ciclo de cultivo activo.",
                color = if (cropError == null) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.error
            )
        } else {
            CropHeaderCard(crop = crop, displayName = currentCropName ?: crop.fallbackDisplayName)

            val duration = totalDays
            if (duration == null) {
                Text(
                    "Este cultivo no tiene una duración planificada.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                GrowthCard(
                    currentDay = currentDay,
                    totalDays = duration,
                    onDayChanged = { currentDay = it.coerceIn(1, duration) }
                )
            }
        }

        Text("Últimas lecturas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (sensorsError != null) {
            Text(
                sensorsError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (sensors.isEmpty()) {
            if (sensorsError == null) Text("No hay sensores activos en el catálogo.")
        } else {
            sensors.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { sensor -> SensorCard(sensor, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private fun sensorSummaryIcon(sensorKey: String) = when (sensorKey) {
    "air_temperature" -> Icons.Filled.DeviceThermostat
    "air_humidity", "water_level" -> Icons.Filled.Opacity
    "ph" -> Icons.Filled.InvertColors
    else -> Icons.Filled.Speed
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DaysScroller(
    totalDays: Int,
    selectedDay: Int,
    onDaySelected: (Int) -> Unit
) {
    if (totalDays <= 0) return

    val itemWidth = 56.dp
    val spacing   = 8.dp

    val startPad  = 0.dp
    val endPad    = 0.dp

    val state        = rememberLazyListState()
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = state)
    val scope        = rememberCoroutineScope()

    val targetIndex = (selectedDay - 1).coerceIn(0, totalDays - 1)

    LaunchedEffect(totalDays) {
        state.scrollToItem(targetIndex)
    }

    LaunchedEffect(targetIndex, totalDays) {
        val near = state.layoutInfo.visibleItemsInfo
            .any { it.index == targetIndex && it.offset == 0 }
        if (!near) state.animateScrollToItem(targetIndex)
    }

    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        contentPadding = PaddingValues(start = startPad, end = endPad),
        flingBehavior = snapBehavior,
        modifier = Modifier.fillMaxWidth()
    ) {
        items(count = totalDays, key = { it }) { index ->
            val day = index + 1
            FilterChip(
                selected = day == selectedDay,
                onClick = {
                    onDaySelected(day)
                    scope.launch { state.animateScrollToItem(index) }
                },
                label = { Text(day.toString()) },
                modifier = Modifier.width(itemWidth)
            )
        }
    }
}
@Composable
private fun CropHeaderCard(crop: Crop, displayName: String) {
    Box(
        Modifier.fillMaxWidth().height(188.dp).clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        AsyncImage(
            model = crop.imageRes,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize().background(Brush.verticalGradient(
                0.2f to Color.Transparent,
                1f to Color(0xF206201C),
            ))
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Cultivo activo", style = MaterialTheme.typography.labelLarge, color = Color(0xFFD2F8ED))
            Text(displayName, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun GrowthCard(
    currentDay: Int,
    totalDays: Int,
    onDayChanged: (Int) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            DaysScroller(
                totalDays = totalDays,
                selectedDay = currentDay,
                onDaySelected = onDayChanged
            )

            val progress by animateFloatAsState(
                targetValue = currentDay.toFloat() / totalDays.coerceAtLeast(1),
                label = "Avance del ciclo",
            )

            Text("Día $currentDay de $totalDays", style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(
                progress = { progress },
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        }
    }
}

@Composable
private fun SensorCard(data: SensorCardData, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(Modifier.padding(8.dp)) { data.icon() }
            }
            Text(data.title, style = MaterialTheme.typography.labelLarge)
            Text(data.valueText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(data.subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
