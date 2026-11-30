package com.hydrobox.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hydrobox.app.api.ApiSmartRule
import com.hydrobox.app.api.ApiSmartRuleDraft
import com.hydrobox.app.api.DomainApiException
import com.hydrobox.app.api.HydroDomainApi
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SmartRuleEditor(api: HydroDomainApi, rule: ApiSmartRule?, onClose: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val draftUuid = remember(rule) { rule?.ruleUuid ?: UUID.randomUUID().toString() }
    var name by remember(rule) { mutableStateOf(rule?.name.orEmpty()) }
    var sensor by remember(rule) { mutableStateOf(rule?.sensorKey.orEmpty()) }
    var actuator by remember(rule) { mutableStateOf(rule?.actuatorKey.orEmpty()) }
    var direction by remember(rule) { mutableStateOf(rule?.direction ?: "above") }
    var activeState by remember(rule) { mutableStateOf(rule?.activeState ?: true) }
    var threshold by remember(rule) { mutableStateOf(rule?.threshold.orEmpty()) }
    var hysteresis by remember(rule) { mutableStateOf(rule?.hysteresis ?: "0") }
    var debounce by remember(rule) { mutableStateOf(rule?.debounceSeconds?.toString() ?: "0") }
    var cooldown by remember(rule) { mutableStateOf(rule?.cooldownSeconds?.toString() ?: "0") }
    var freshness by remember(rule) { mutableStateOf(rule?.freshnessSeconds?.toString() ?: "60") }
    var priority by remember(rule) { mutableStateOf(rule?.priority?.toString() ?: "50") }
    var busy by remember { mutableStateOf(false) }
    var stale by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sensors by remember(api) { mutableStateOf(emptyMap<String, String>()) }
    var actuators by remember(api) { mutableStateOf(emptyMap<String, String>()) }

    LaunchedEffect(api) {
        try {
            sensors = api.sensors().filter { it.active }.associate { it.sensorKey to sensorTitle(it.sensorKey) }
            actuators = api.actuators().filter { it.active && it.actuatorKey in setOf("fan", "water_pump", "led_lamp") }
                .associate { it.actuatorKey to it.name }
            if (sensors.isEmpty() || actuators.isEmpty()) error = "El sitio necesita un sensor y un actuador disponibles."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = "No se pudieron consultar los sensores y actuadores disponibles."
        }
    }

    val debounceSeconds = debounce.toIntOrNull()
    val cooldownSeconds = cooldown.toIntOrNull()
    val freshnessSeconds = freshness.toIntOrNull()
    val rulePriority = priority.toIntOrNull()
    val thresholdValue = threshold.trim().replace(',', '.')
    val hysteresisValue = hysteresis.trim().replace(',', '.')
    val valid = name.trim().length in 1..100 && sensor in sensors && actuator in actuators &&
        thresholdValue.matches(RuleThreshold) && hysteresisValue.matches(RuleHysteresis) &&
        debounceSeconds != null && debounceSeconds in 0..3600 &&
        cooldownSeconds != null && cooldownSeconds in 0..86400 &&
        freshnessSeconds != null && freshnessSeconds in 1..3600 && rulePriority != null && rulePriority in 0..100

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (rule == null) "Nueva regla" else "Editar regla") },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("La definición se guardará pausada.")
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true,
                    enabled = !busy, modifier = Modifier.fillMaxWidth())
                RuleChoice("Sensor", sensor, sensors, !busy) { sensor = it }
                RuleChoice("Condición", direction, mapOf("above" to "Igual o superior", "below" to "Igual o inferior"), !busy) { direction = it }
                RuleNumber("Umbral", threshold, !busy, KeyboardType.Text) { threshold = it }
                RuleNumber("Histéresis", hysteresis, !busy, KeyboardType.Decimal) { hysteresis = it }
                RuleChoice("Actuador", actuator, actuators, !busy) { actuator = it }
                RuleChoice("Al cumplirse la condición", activeState.toString(),
                    mapOf("true" to "Encender", "false" to "Apagar"), !busy) { activeState = it.toBoolean() }
                Text(if (activeState) "Al regresar del umbral se apagará." else "Al regresar del umbral se encenderá.")
                RuleNumber("Estabilidad requerida (0–3600 s)", debounce, !busy) { debounce = it }
                RuleNumber("Espera entre cambios (0–86400 s)", cooldown, !busy) { cooldown = it }
                RuleNumber("Antigüedad máxima de lectura (1–3600 s)", freshness, !busy) { freshness = it }
                RuleNumber("Prioridad (0–100)", priority, !busy) { priority = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text("Cancelar") } },
        confirmButton = {
            Button(enabled = valid && !busy && !stale, onClick = {
                val draft = ApiSmartRuleDraft(
                    name.trim(), sensor, direction, thresholdValue, hysteresisValue,
                    requireNotNull(debounceSeconds), requireNotNull(cooldownSeconds),
                    requireNotNull(freshnessSeconds), requireNotNull(rulePriority), actuator, activeState, !activeState
                )
                error = null
                busy = true
                scope.launch {
                    try {
                        if (rule == null) api.createSmartRule(draftUuid, draft)
                        else api.updateSmartRule(draftUuid, rule.version, draft)
                        onSaved()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = smartRuleWriteError(failure)
                        stale = rule != null && (failure as? DomainApiException)?.problem?.status in setOf(404, 409, 412)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Guardando…" else "Guardar") }
        }
    )
}

private val RuleThreshold = Regex("-?(0|[1-9][0-9]{0,7})(\\.[0-9]{1,4})?")
private val RuleHysteresis = Regex("(0|[1-9][0-9]{0,7})(\\.[0-9]{1,4})?")

@Composable
private fun RuleChoice(label: String, current: String, options: Map<String, String>, enabled: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(enabled = enabled && options.isNotEmpty(), onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()) { Text(options[current] ?: "Seleccionar") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for ((key, name) in options) {
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(key); expanded = false })
            }
        }
    }
}

@Composable
private fun RuleNumber(label: String, value: String, enabled: Boolean, keyboard: KeyboardType = KeyboardType.Number, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth())
}

internal fun smartRuleWriteError(failure: Exception): String = when ((failure as? DomainApiException)?.problem?.status) {
    401, 403 -> "Tu cuenta no puede modificar reglas en este sitio."
    404, 409, 412 -> "La regla cambió. Cierra este diálogo y vuelve a consultar la lista."
    422 -> "Revisa los valores del formulario y vuelve a intentarlo."
    else -> "No se pudo completar la operación. Vuelve a intentarlo."
}
