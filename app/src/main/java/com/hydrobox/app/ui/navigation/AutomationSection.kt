package com.hydrobox.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hydrobox.app.api.ApiPage
import com.hydrobox.app.api.ApiSmartRule
import com.hydrobox.app.api.DomainApiException
import com.hydrobox.app.api.HydroDomainApi
import com.hydrobox.app.ui.model.desiredStateLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun AutomationSection(
    paddingValues: PaddingValues,
    api: HydroDomainApi,
    canRead: Boolean,
    canWrite: Boolean,
    offlineMode: Boolean
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(paddingValues)) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Calendarios") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Reglas inteligentes") })
        }
        if (tab == 0) {
            AutomationScreen(PaddingValues(), api, canRead, canWrite, offlineMode)
        } else {
            when {
                !canRead -> Text("Tu cuenta no tiene acceso a las reglas.", Modifier.padding(16.dp))
                offlineMode -> Text("Conéctate para consultar las reglas del sitio.", Modifier.padding(16.dp))
                else -> SmartRuleList(api, canWrite)
            }
        }
    }
}

@Composable
private fun SmartRuleList(api: HydroDomainApi, canWrite: Boolean) {
    val scope = rememberCoroutineScope()
    var cursors by remember(api) { mutableStateOf(listOf<String?>(null)) }
    var revision by remember(api) { mutableIntStateOf(0) }
    var editing by remember(api) { mutableStateOf(false) }
    var selectedRule by remember(api) { mutableStateOf<ApiSmartRule?>(null) }
    var deleting by remember(api) { mutableStateOf<ApiSmartRule?>(null) }
    var applying by remember(api) { mutableStateOf(false) }
    var mutationError by remember(api) { mutableStateOf<String?>(null) }
    val cursor = cursors.last()
    var page by remember(api, cursor, revision) { mutableStateOf<ApiPage<ApiSmartRule>?>(null) }
    var error by remember(api, cursor, revision) { mutableStateOf<String?>(null) }

    LaunchedEffect(api, cursor, revision) {
        while (true) {
            if (!editing && deleting == null) {
                try {
                    page = api.smartRules(cursor = cursor)
                    error = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    val status = (failure as? DomainApiException)?.problem?.status
                    if (status in setOf(401, 403)) {
                        page = null
                        error = "Tu cuenta no tiene acceso a las reglas."
                        break
                    }
                    if (page == null) error = "No se pudieron consultar las reglas del sitio."
                }
            }
            delay(15000)
        }
    }

    val result = page
    val reload = {
        cursors = listOf(null)
        revision += 1
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reglas inteligentes", style = MaterialTheme.typography.headlineSmall)
        if (result != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canWrite) {
                    Button(onClick = { selectedRule = null; editing = true }) { Text("Nueva regla") }
                }
                OutlinedButton(onClick = reload) { Text("Actualizar") }
            }
        }
        when {
            error != null -> {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cursors.size > 1) {
                        OutlinedButton(onClick = { cursors = cursors.dropLast(1) }) { Text("Anterior") }
                    }
                    OutlinedButton(onClick = { revision += 1 }) { Text("Reintentar") }
                }
            }
            result == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            else -> {
                if (result.items.isEmpty()) Text("No hay reglas en esta página.")
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(result.items, key = ApiSmartRule::ruleUuid) { rule ->
                        SmartRuleCard(
                            rule,
                            canWrite && !rule.enabled,
                            onEdit = { selectedRule = rule; editing = true },
                            onDelete = { mutationError = null; deleting = rule }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(onClick = { cursors = cursors.dropLast(1) }, enabled = cursors.size > 1) {
                        Text("Anterior")
                    }
                    val next = result.nextCursor
                    OutlinedButton(
                        onClick = { if (next != null) cursors = cursors + next },
                        enabled = result.hasMore && next != null && next !in cursors
                    ) { Text("Siguiente") }
                }
            }
        }
    }
    if (canWrite && editing) {
        SmartRuleEditor(api, selectedRule, onClose = { editing = false }, onSaved = {
            editing = false
            reload()
        })
    }
    val pendingDelete = deleting
    if (canWrite && pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { if (!applying) deleting = null },
            title = { Text("Eliminar regla") },
            text = {
                Text(mutationError ?: "¿Quieres eliminar «${pendingDelete.name}»?")
            },
            dismissButton = {
                TextButton(enabled = !applying, onClick = { deleting = null }) { Text("Cancelar") }
            },
            confirmButton = {
                TextButton(enabled = !applying, onClick = {
                    applying = true
                    scope.launch {
                        try {
                            api.deleteSmartRule(pendingDelete.ruleUuid, pendingDelete.version)
                            deleting = null
                            reload()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            mutationError = smartRuleWriteError(failure)
                            if ((failure as? DomainApiException)?.problem?.status in setOf(404, 409, 412)) {
                                reload()
                            }
                        } finally {
                            applying = false
                        }
                    }
                }) { Text("Eliminar") }
            }
        )
    }
}

@Composable
private fun SmartRuleCard(rule: ApiSmartRule, canEdit: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val comparison = if (rule.direction == "above") "≥" else "≤"
    val unit = when (rule.sensorKey) {
        "air_temperature", "water_temperature" -> " °C"
        "air_humidity" -> " %"
        "water_level" -> " cm"
        "orp" -> " mV"
        else -> ""
    }
    val threshold = rule.threshold.toBigDecimal().stripTrailingZeros().toPlainString()
    val actuator = when (rule.actuatorKey) {
        "fan" -> "Ventilador"
        "water_pump" -> "Bomba de agua"
        "led_lamp" -> "Lámpara LED"
        else -> rule.actuatorKey
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(rule.name, style = MaterialTheme.typography.titleMedium)
            Text(if (rule.enabled) "Habilitada" else "Pausada", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${sensorTitle(rule.sensorKey)} $comparison $threshold$unit")
            Text("$actuator · Al activar ${desiredStateLabel(rule.activeState)} · Al retornar ${desiredStateLabel(rule.inactiveState)}")
            if (canEdit) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onEdit) { Text("Editar") }
                    TextButton(onClick = onDelete) { Text("Eliminar") }
                }
            }
        }
    }
}
