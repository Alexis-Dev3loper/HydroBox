package com.hydrobox.app.api

import com.hydrobox.app.ui.model.Crop
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

internal class DemoDomainApi : HydroDomainApi {
    private val now get() = Instant.now()
    private val sampleTime = now.minusSeconds(120)
    private val sensorCatalog = listOf(
        ApiSensor("ph", "pH del agua", "", null, 1, true),
        ApiSensor("water_temperature", "Temperatura del agua", "°C", null, 2, true),
        ApiSensor("air_temperature", "Temperatura del aire", "°C", null, 3, true),
        ApiSensor("air_humidity", "Humedad del aire", "%", null, 4, true),
        ApiSensor("orp", "Potencial ORP", "mV", null, 5, true),
        ApiSensor("water_level", "Nivel del agua", "cm", null, 6, true)
    )
    private val cropCatalog = Crop.entries.sortedBy(Crop::cropKey).map { crop ->
        ApiCrop(crop.cropKey, crop.fallbackDisplayName, null, null, true)
    }
    private var cycle = ApiCycle(id(), "lettuce", sampleTime.minus(11, ChronoUnit.DAYS), null, 35, true, "demo", sampleTime)
    private val actuatorNames = mapOf(
        "fan" to "Ventilador", "led_lamp" to "Lámpara LED", "water_pump" to "Bomba de agua",
        "flora_grow_pump" to "Bomba Flora Grow", "flora_micro_pump" to "Bomba Flora Micro",
        "flora_bloom_pump" to "Bomba Flora Bloom"
    )
    private val nutrientCatalog = listOf(
        ApiNutrient("flora_grow", "Flora Grow", "flora_grow_pump", null, true),
        ApiNutrient("flora_micro", "Flora Micro", "flora_micro_pump", null, true),
        ApiNutrient("flora_bloom", "Flora Bloom", "flora_bloom_pump", null, true)
    )
    private val states = mutableMapOf("led_lamp" to true)
    private val commandLog = linkedMapOf<String, ApiCommand>()
    private val doses = mutableMapOf<String, ApiDosingRequest>()
    private val calendars = linkedMapOf<String, ApiAutomation>()
    private val rules = linkedMapOf<String, ApiSmartRule>()
    private val alertLog = listOf(
        ApiAlert(id(), "sensor_out_of_range", "warning", "sensor", "air_temperature", "open",
            "Lectura de temperatura fuera de rango", "La última lectura superó el límite del cultivo.",
            2, sampleTime, sampleTime.minusSeconds(60), sampleTime, null, null, null),
        ApiAlert(id(), "telemetry_stale", "info", "sensor", "ph", "resolved",
            "Lecturas de pH restablecidas", "El sensor volvió a publicar lecturas.",
            1, sampleTime.minusSeconds(1800), sampleTime.minusSeconds(1800), sampleTime.minusSeconds(1800),
            null, sampleTime.minusSeconds(900), null)
    ).associateByTo(linkedMapOf(), ApiAlert::alertUuid)

    init {
        val calendar = ApiAutomation(id(), 1, "Iluminación de la mañana",
            ApiAutomationAction.SetState("led_lamp", true),
            ApiAutomationSchedule.Daily("08:00:00", "America/Mexico_City", 60),
            true, null, sampleTime.plus(1, ChronoUnit.DAYS), sampleTime)
        calendars[calendar.ruleUuid] = calendar
        val rule = ApiSmartRule(id(), "Ventilación por temperatura", "air_temperature",
            "above", "28.5", "fan", true, false, false, 1, "1", 20, 120, 90, 50)
        rules[rule.ruleUuid] = rule
    }

    override suspend fun sensors() = sensorCatalog
    override suspend fun crops() = cropCatalog
    override suspend fun nutrients() = nutrientCatalog
    override suspend fun actuators() = actuatorNames.map { (key, name) ->
        val state = states[key] ?: false
        ApiActuator(key, name, if (key.startsWith("flora_")) "dosing" else "switch", false, true,
            ApiActuatorState(state, state, "available", sampleTime, sampleTime, sampleTime))
    }
    override suspend fun sensorRanges(cropKey: String) = listOf(
        ApiSensorRange("ph", "", 5.8, 6.5), ApiSensorRange("water_temperature", "°C", 18.0, 24.0),
        ApiSensorRange("air_temperature", "°C", 18.0, 28.0), ApiSensorRange("air_humidity", "%", 55.0, 75.0),
        ApiSensorRange("orp", "mV", 300.0, 400.0), ApiSensorRange("water_level", "cm", 14.0, 22.0)
    )
    override suspend fun activeCycle() = cycle
    override suspend fun changeActiveCrop(cropKey: String, plannedDurationDays: Int?): ApiCycle {
        val crop = cropCatalog.firstOrNull { it.cropKey == cropKey } ?: unavailable()
        cycle = ApiCycle(id(), cropKey, now, null, plannedDurationDays ?: crop.defaultCycleDays, true, "demo", now)
        return cycle
    }
    override suspend fun measurements(limit: Int, cursor: String?, capturedFrom: Instant?, capturedBefore: Instant?) =
        page((0 until 48).map { index ->
            val time = sampleTime.minusSeconds(index * 1800L)
            ApiMeasurement("demo-reading-$index", "demo", time, time, cycle.cropKey, cycle.cycleUuid,
                mapOf("ph" to 6.21 + index % 5 * 0.04, "water_temperature" to 21.2 + index % 7 * 0.3,
                    "air_temperature" to 24.1 + index % 6 * 0.4, "air_humidity" to 63.0 + index % 8,
                    "orp" to 353.0 + index % 5, "water_level" to 17.8 - index % 4 * 0.2))
        }.filter { (capturedFrom == null || it.capturedAt >= capturedFrom) && (capturedBefore == null || it.capturedAt < capturedBefore) }, limit)

    override suspend fun commands(limit: Int, cursor: String?) = page(commandLog.values.toList().asReversed(), limit)
    override suspend fun command(commandUuid: String) = commandLog[commandUuid] ?: unavailable()
    override suspend fun createSetStateCommand(actuatorKey: String, targetState: Boolean): ApiCommand {
        val time = now
        states[actuatorKey] = targetState
        val command = ApiCommand(id(), actuatorKey, "set_state", targetState, null, "acknowledged", time, time,
            time, null, time.plusSeconds(30), null, null, ApiPhysicalEvidence(time, time, "demo", targetState))
        commandLog[command.commandUuid] = command
        return command
    }
    override suspend fun dosingRequest(requestUuid: String) = doses[requestUuid] ?: unavailable()
    override suspend fun createDosingRequest(nutrientKey: String, amountMl: Double): ApiDosingRequest {
        val nutrient = nutrientCatalog.firstOrNull { it.nutrientKey == nutrientKey } ?: unavailable()
        val time = now
        val dose = ApiDosingRequest(id(), nutrientKey, nutrient.dosingActuatorKey, amountMl, "pending",
            null, null, time, time.plusSeconds(600), null, null, null, null, time)
        doses[dose.requestUuid] = dose
        return dose
    }
    override suspend fun automations(limit: Int, cursor: String?) = page(calendars.values.toList(), limit)
    override suspend fun automation(ruleUuid: String) = calendars[ruleUuid] ?: unavailable()
    override suspend fun createAutomation(draft: ApiAutomationDraft): ApiAutomation {
        val rule = ApiAutomation(id(), 1, draft.name, draft.action, draft.schedule, false, null, null, now)
        calendars[rule.ruleUuid] = rule
        return rule
    }
    override suspend fun updateAutomation(ruleUuid: String, version: Int, name: String?, action: ApiAutomationAction?,
        schedule: ApiAutomationSchedule?, enabled: Boolean?): ApiAutomation {
        val current = automation(ruleUuid)
        val active = enabled ?: current.enabled
        return current.copy(version = version + 1, name = name ?: current.name, action = action ?: current.action,
            schedule = schedule ?: current.schedule, enabled = active,
            nextRunAt = if (active) now.plus(1, ChronoUnit.DAYS) else null, updatedAt = now)
            .also { calendars[ruleUuid] = it }
    }
    override suspend fun deleteAutomation(ruleUuid: String, version: Int) { calendars.remove(ruleUuid) }
    override suspend fun smartRules(limit: Int, cursor: String?) = page(rules.values.toList(), limit)
    override suspend fun createSmartRule(ruleUuid: String, draft: ApiSmartRuleDraft) = saveSmartRule(ruleUuid, 1, draft)
    override suspend fun updateSmartRule(ruleUuid: String, version: Int, draft: ApiSmartRuleDraft) =
        saveSmartRule(ruleUuid, version + 1, draft)
    override suspend fun deleteSmartRule(ruleUuid: String, version: Int) { rules.remove(ruleUuid) }
    private fun saveSmartRule(uuid: String, version: Int, draft: ApiSmartRuleDraft) =
        ApiSmartRule(uuid, draft.name, draft.sensorKey, draft.direction, draft.threshold, draft.actuatorKey,
            draft.activeState, draft.inactiveState, false, version, draft.hysteresis, draft.debounceSeconds,
            draft.cooldownSeconds, draft.freshnessSeconds, draft.priority).also { rules[uuid] = it }

    override suspend fun automationExecutions(limit: Int, cursor: String?) = page(emptyList<ApiAutomationExecution>(), limit)
    override suspend fun alerts(limit: Int, cursor: String?, statusKey: String?, severity: String?) = page(
        alertLog.values.filter { alert ->
            (statusKey == null || alert.statusKey == statusKey) && (severity == null || alert.severity == severity)
        },
        limit
    )

    override suspend fun acknowledgeAlert(alertUuid: String): ApiAlert {
        val alert = alertLog[alertUuid] ?: unavailable()
        if (alert.statusKey != "open") return alert
        return alert.copy(statusKey = "acknowledged", acknowledgedAt = now).also { alertLog[alertUuid] = it }
    }
    override suspend fun acknowledgeOpenAlerts(): Int {
        val pending = alertLog.values.filter { it.statusKey == "open" }
        val at = now
        for (alert in pending) {
            alertLog[alert.alertUuid] = alert.copy(statusKey = "acknowledged", acknowledgedAt = at)
        }
        return pending.size
    }

    override suspend fun createCameraSession() = unavailable()
    override suspend fun closeCameraSession(sessionUuid: String) = Unit

    private fun <T> page(items: List<T>, limit: Int) = ApiPage(items.take(limit), false, null)
    private fun id() = UUID.randomUUID().toString()
    private fun unavailable(): Nothing = throw DomainApiException(ApiProblem(404, "resource.not_found"))
}
