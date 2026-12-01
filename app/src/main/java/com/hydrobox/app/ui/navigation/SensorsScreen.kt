package com.hydrobox.app.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hydrobox.app.api.ApiSensor
import com.hydrobox.app.api.HydroDomainApi
import com.hydrobox.app.ui.components.DomainDataStatusBanner

@Composable
fun SensorsScreen(paddingValues: PaddingValues, api: HydroDomainApi) {
    var sensores by remember { mutableStateOf<List<ApiSensor>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var detailSensor by remember { mutableStateOf<ApiSensor?>(null) }

    LaunchedEffect(api) {
        try {
            sensores = api.sensors().filter { it.active }.sortedBy { it.displayOrder }
            errorMsg = null
        } catch (e: Exception) {
            errorMsg = "No se pudieron cargar los sensores registrados."
        } finally {
            loading = false
        }
    }

    Column(
        Modifier
            .padding(paddingValues)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Sensores registrados",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
        )
        DomainDataStatusBanner(api)

        when {
            loading -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            errorMsg != null -> {
                Text(
                    errorMsg!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            else -> {
                sensores.forEach { sensor ->
                    SensorRow(
                        title = sensor.name,
                        onDetails = { detailSensor = sensor }
                    )
                }
            }
        }

    }

    detailSensor?.let { sensor ->
        SensorDetailsDialog(
            sensor = sensor,
            onDismiss = { detailSensor = null }
        )
    }
}

@Composable
private fun SensorRow(
    title: String,
    onDetails: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        color = colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledTonalButton(
                onClick = onDetails,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("Características")
            }
        }
    }
}

@Composable
private fun SensorDetailsDialog(
    sensor: ApiSensor,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        },
        title = {
            Text(sensor.name)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Clave lógica: ${sensor.sensorKey}")
                Text("Unidad de medida: ${sensor.unitSymbol}")
                sensor.description?.let { Text(it) }
                Text(if (sensor.active) "Estado: activo" else "Estado: inactivo")
            }
        }
    )
}
