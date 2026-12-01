package com.hydrobox.app.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

data class DomainApiContext(
    val accessToken: String,
    val siteKey: String
)

object DomainApiContextResolver {
    fun resolve(accessToken: String?, siteKeys: List<String>): DomainApiContext {
        if (accessToken.isNullOrBlank()) {
            throw DomainApiException(ApiProblem(401, "auth.session_required"))
        }
        val distinctSites = siteKeys.distinct()
        val siteKey = when (distinctSites.size) {
            1 -> distinctSites.single()
            0 -> throw DomainApiException(ApiProblem(403, "authorization.site_required"))
            else -> throw DomainApiException(ApiProblem(409, "mobile.site_selection_required"))
        }
        return DomainApiContext(accessToken, siteKey)
    }
}

data class ApiProblem(
    val status: Int?,
    val code: String,
    val detail: String? = null,
    val requestId: String? = null,
    val transient: Boolean = false
)

class DomainApiException(val problem: ApiProblem) :
    Exception("Domain API request failed: ${problem.code}")

data class ApiSensor(
    val sensorKey: String,
    val name: String,
    val unitSymbol: String,
    val description: String?,
    val displayOrder: Int,
    val active: Boolean
)

data class ApiActuatorState(
    val desiredState: Boolean,
    val reportedState: Boolean?,
    val availabilityKey: String,
    val desiredChangedAt: Instant?,
    val reportedAt: Instant?,
    val lastSeenAt: Instant?
)

data class ApiActuator(
    val actuatorKey: String,
    val name: String,
    val actuatorType: String,
    val safeState: Boolean,
    val active: Boolean,
    val state: ApiActuatorState
)

data class ApiNutrient(
    val nutrientKey: String,
    val name: String,
    val dosingActuatorKey: String,
    val description: String?,
    val active: Boolean
)

data class ApiCrop(
    val cropKey: String,
    val name: String,
    val description: String?,
    val defaultCycleDays: Int?,
    val active: Boolean
)

data class ApiSensorRange(
    val sensorKey: String,
    val unitSymbol: String,
    val minValue: Double,
    val maxValue: Double
)

data class ApiCycle(
    val cycleUuid: String,
    val cropKey: String,
    val startedAt: Instant?,
    val endedAt: Instant?,
    val plannedDurationDays: Int?,
    val active: Boolean,
    val source: String,
    val createdAt: Instant
)

data class ApiMeasurement(
    val eventUuid: String,
    val deviceKey: String,
    val capturedAt: Instant,
    val ingestedAt: Instant,
    val cropKey: String?,
    val cycleUuid: String?,
    val readings: Map<String, Double>
)

data class ApiPhysicalEvidence(
    val acceptedAt: Instant?,
    val completedAt: Instant?,
    val completionBasis: String?,
    val reportedState: Boolean?
)

data class ApiCommand(
    val commandUuid: String,
    val actuatorKey: String,
    val commandKey: String,
    val targetState: Boolean?,
    val durationMs: Long?,
    val statusKey: String,
    val requestedAt: Instant,
    val sentAt: Instant?,
    val acknowledgedAt: Instant?,
    val failedAt: Instant?,
    val expiresAt: Instant?,
    val errorCode: String?,
    val errorMessage: String?,
    val physicalEvidence: ApiPhysicalEvidence
)

data class ApiDosingRequest(
    val requestUuid: String,
    val nutrientKey: String,
    val actuatorKey: String,
    val amountMl: Double,
    val statusKey: String,
    val commandUuid: String?,
    val applicationUuid: String?,
    val requestedAt: Instant,
    val expiresAt: Instant,
    val correlatedAt: Instant?,
    val completedAt: Instant?,
    val failedAt: Instant?,
    val errorMessage: String?,
    val updatedAt: Instant
)

sealed interface ApiAutomationAction {
    val actuatorKey: String

    data class SetState(
        override val actuatorKey: String,
        val targetState: Boolean
    ) : ApiAutomationAction

    data class RunFor(
        override val actuatorKey: String,
        val durationSeconds: Int
    ) : ApiAutomationAction

    data class NutrientDose(
        override val actuatorKey: String,
        val nutrientKey: String,
        val amountMl: Double
    ) : ApiAutomationAction
}

sealed interface ApiAutomationSchedule {
    val misfireGraceSeconds: Int

    data class Once(
        val onceAt: Instant,
        override val misfireGraceSeconds: Int
    ) : ApiAutomationSchedule

    data class Daily(
        val timeOfDay: String,
        val timezoneName: String,
        override val misfireGraceSeconds: Int
    ) : ApiAutomationSchedule

    data class Weekdays(
        val timeOfDay: String,
        val timezoneName: String,
        val isoWeekdays: List<Int>,
        override val misfireGraceSeconds: Int
    ) : ApiAutomationSchedule
}

data class ApiAutomationDraft(
    val name: String,
    val action: ApiAutomationAction,
    val schedule: ApiAutomationSchedule
)

data class ApiAutomation(
    val ruleUuid: String,
    val version: Int,
    val name: String,
    val action: ApiAutomationAction,
    val schedule: ApiAutomationSchedule,
    val enabled: Boolean,
    val deletedAt: Instant?,
    val nextRunAt: Instant?,
    val updatedAt: Instant
)

data class ApiAutomationExecution(
    val executionUuid: String,
    val ruleUuid: String,
    val scheduledFor: Instant,
    val statusKey: String,
    val commandUuid: String?,
    val errorMessage: String?
)

data class ApiSmartRule(
    val ruleUuid: String,
    val name: String,
    val sensorKey: String,
    val direction: String,
    val threshold: String,
    val actuatorKey: String,
    val activeState: Boolean,
    val inactiveState: Boolean,
    val enabled: Boolean,
    val version: Int,
    val hysteresis: String,
    val debounceSeconds: Int,
    val cooldownSeconds: Int,
    val freshnessSeconds: Int,
    val priority: Int
)

data class ApiSmartRuleDraft(
    val name: String,
    val sensorKey: String,
    val direction: String,
    val threshold: String,
    val hysteresis: String,
    val debounceSeconds: Int,
    val cooldownSeconds: Int,
    val freshnessSeconds: Int,
    val priority: Int,
    val actuatorKey: String,
    val activeState: Boolean,
    val inactiveState: Boolean
)

data class ApiAlert(
    val alertUuid: String,
    val alertKey: String,
    val severity: String,
    val subjectType: String,
    val subjectKey: String,
    val statusKey: String,
    val summary: String,
    val detail: String,
    val occurrenceCount: Int,
    val occurredAt: Instant,
    val firstOccurredAt: Instant,
    val lastOccurredAt: Instant,
    val acknowledgedAt: Instant?,
    val resolvedAt: Instant?,
    val correlationUuid: String?
)

data class ApiCameraSession(
    val sessionUuid: String,
    val siteKey: String,
    val playbackUrl: String,
    val accessToken: String,
    val expiresAt: Instant
)

data class ApiPage<T>(
    val items: List<T>,
    val hasMore: Boolean,
    val nextCursor: String?
)

enum class DomainDataSource {
    IDLE,
    LIVE,
    CACHE_FRESH,
    CACHE_STALE,
    UNAVAILABLE
}

data class DomainDataStatus(
    val source: DomainDataSource = DomainDataSource.IDLE,
    val observedAt: Instant? = null,
    val cacheStoredAt: Instant? = null,
    val problemCode: String? = null
)

private object DefaultDomainDataStatus {
    val state = MutableStateFlow(DomainDataStatus())
}

interface HydroDomainApi {
    val dataStatus: StateFlow<DomainDataStatus>
        get() = DefaultDomainDataStatus.state

    suspend fun sensors(): List<ApiSensor>
    suspend fun actuators(): List<ApiActuator>
    suspend fun nutrients(): List<ApiNutrient>
    suspend fun crops(): List<ApiCrop>
    suspend fun sensorRanges(cropKey: String): List<ApiSensorRange>
    suspend fun activeCycle(): ApiCycle?
    suspend fun changeActiveCrop(cropKey: String, plannedDurationDays: Int?): ApiCycle
    suspend fun measurements(
        limit: Int = 100,
        cursor: String? = null,
        capturedFrom: Instant? = null,
        capturedBefore: Instant? = null
    ): ApiPage<ApiMeasurement>
    suspend fun commands(limit: Int = 100, cursor: String? = null): ApiPage<ApiCommand>
    suspend fun command(commandUuid: String): ApiCommand
    suspend fun createSetStateCommand(actuatorKey: String, targetState: Boolean): ApiCommand
    suspend fun dosingRequest(requestUuid: String): ApiDosingRequest
    suspend fun createDosingRequest(nutrientKey: String, amountMl: Double): ApiDosingRequest
    suspend fun automations(limit: Int = 100, cursor: String? = null): ApiPage<ApiAutomation>
    suspend fun smartRules(limit: Int = 50, cursor: String? = null): ApiPage<ApiSmartRule>
    suspend fun createSmartRule(ruleUuid: String, draft: ApiSmartRuleDraft): ApiSmartRule
    suspend fun updateSmartRule(ruleUuid: String, version: Int, draft: ApiSmartRuleDraft): ApiSmartRule
    suspend fun deleteSmartRule(ruleUuid: String, version: Int)
    suspend fun automation(ruleUuid: String): ApiAutomation
    suspend fun createAutomation(draft: ApiAutomationDraft): ApiAutomation
    suspend fun updateAutomation(
        ruleUuid: String,
        version: Int,
        name: String? = null,
        action: ApiAutomationAction? = null,
        schedule: ApiAutomationSchedule? = null,
        enabled: Boolean? = null
    ): ApiAutomation
    suspend fun deleteAutomation(ruleUuid: String, version: Int)
    suspend fun automationExecutions(
        limit: Int = 100,
        cursor: String? = null
    ): ApiPage<ApiAutomationExecution>
    suspend fun alerts(
        limit: Int = 100,
        cursor: String? = null,
        statusKey: String? = null,
        severity: String? = null
    ): ApiPage<ApiAlert>
    suspend fun acknowledgeAlert(alertUuid: String): ApiAlert
    suspend fun acknowledgeOpenAlerts(): Int
    suspend fun createCameraSession(): ApiCameraSession
    suspend fun closeCameraSession(sessionUuid: String)
}

object HydroApiContract {
    val sensorKeys: Set<String> = setOf(
        "ph",
        "water_temperature",
        "orp",
        "water_level",
        "air_temperature",
        "air_humidity"
    )

    val cropKeys: Set<String> = setOf(
        "lettuce",
        "spinach",
        "chard",
        "arugula",
        "basil",
        "mustard"
    )

    val actuatorKeys: Set<String> = setOf(
        "flora_grow_pump",
        "flora_micro_pump",
        "flora_bloom_pump",
        "water_pump",
        "led_lamp",
        "fan"
    )

    val nutrientKeys: Set<String> = setOf(
        "flora_grow",
        "flora_micro",
        "flora_bloom"
    )

    val availabilityKeys: Set<String> = setOf("unknown", "online", "offline")
    val commandKeys: Set<String> = setOf("set_state", "run_for")
    val commandStatusKeys: Set<String> = setOf("pending", "sent", "acknowledged", "failed", "expired")
    val dosingStatusKeys: Set<String> = setOf("pending", "command_created", "completed", "failed", "expired")
    val completionBases: Set<String> = setOf("output_applied", "feedback_verified", "safe_state_applied")
    val automationActionKeys: Set<String> = setOf("set_state", "run_for", "nutrient_dose")
    val automationScheduleTypes: Set<String> = setOf("once", "daily", "weekdays")
    val automationExecutionStatusKeys: Set<String> = setOf("running", "dispatched", "skipped", "failed")
    val alertKeys: Set<String> = setOf(
        "sensor_out_of_range",
        "water_level_critical",
        "telemetry_stale",
        "edge_offline",
        "arduino_offline",
        "actuator_offline",
        "command_timeout",
        "dosing_failed",
        "automation_failed"
    )
    val alertSeverities: Set<String> = setOf("info", "warning", "critical")
    val alertSubjectTypes: Set<String> = setOf(
        "sensor",
        "device",
        "actuator",
        "command",
        "dosing",
        "automation"
    )
    val alertStatusKeys: Set<String> = setOf("open", "acknowledged", "resolved")
}
