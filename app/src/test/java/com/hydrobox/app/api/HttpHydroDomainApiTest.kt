package com.hydrobox.app.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID

class HttpHydroDomainApiTest {
    private val context = DomainApiContext("access-token", "university-lab")

    @Test
    fun readsCanonicalCatalogsWithBearerAndLogicalKeys() = runBlocking {
        val connections = mutableListOf<StubHttpURLConnection>()
        val responses = ArrayDeque(
            listOf(
                StubResponse(200, envelope("""[{"sensor_key":"ph","name":"pH","unit_symbol":"pH","description":null,"display_order":1,"is_active":true}]""")),
                StubResponse(200, envelope("""[{"crop_key":"chard","name":"Acelga","description":null,"default_cycle_days":35,"is_active":true}]""")),
                StubResponse(200, envelope("""[{"sensor_key":"ph","unit_symbol":"pH","min_value":5.5,"max_value":6.5}]"""))
            )
        )
        val api = api(responses, connections)

        val sensors = api.sensors()
        val crops = api.crops()
        val ranges = api.sensorRanges("chard")

        assertEquals("ph", sensors.single().sensorKey)
        assertEquals("chard", crops.single().cropKey)
        assertEquals(35, crops.single().defaultCycleDays)
        assertEquals(5.5, ranges.single().minValue, 0.0)
        assertEquals(
            "https://api.example.test/api/v1/sites/university-lab/catalogs/sensors",
            connections.first().url.toString()
        )
        assertEquals("Bearer access-token", connections.first().headers["Authorization"])
    }

    @Test
    fun readsActuatorsAndNutrientsWithoutCollapsingReportedState() = runBlocking {
        val responses = ArrayDeque(
            listOf(
                StubResponse(200, envelope("""[{"actuator_key":"fan","name":"Ventilador","actuator_type":"switch","safe_state":0,"is_active":true,"state":{"desired_state":1,"reported_state":null,"availability_key":"unknown","desired_changed_at":"2026-09-15T12:00:00Z","reported_at":null,"last_seen_at":null}}]""")),
                StubResponse(200, envelope("""[{"nutrient_key":"flora_grow","name":"Flora Grow","dosing_actuator_key":"flora_grow_pump","description":null,"is_active":true}]"""))
            )
        )
        val api = api(responses, mutableListOf())

        val actuator = api.actuators().single()
        val nutrient = api.nutrients().single()

        assertTrue(actuator.state.desiredState)
        assertNull(actuator.state.reportedState)
        assertEquals("unknown", actuator.state.availabilityKey)
        assertEquals("flora_grow_pump", nutrient.dosingActuatorKey)
    }

    @Test
    fun createsListsAndReadsCommandsWithOneIdempotentUuid() = runBlocking {
        val commandUuid = UUID.fromString("44444444-4444-4444-8444-444444444444")
        val pending = commandJson(commandUuid.toString(), "pending", null, null)
        val sent = commandJson(commandUuid.toString(), "sent", null, null)
        val acknowledged = commandJson(
            commandUuid.toString(),
            "acknowledged",
            "2026-09-15T12:00:03Z",
            1
        )
        val responses = ArrayDeque(
            listOf(
                StubResponse(202, envelope(pending)),
                StubResponse(200, pageEnvelope("[$sent]", false, null)),
                StubResponse(200, envelope(acknowledged))
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(responses, connections, uuid = { commandUuid })

        val created = api.createSetStateCommand("fan", true)
        val listed = api.commands().items.single()
        val confirmed = api.command(commandUuid.toString())

        assertEquals("pending", created.statusKey)
        assertEquals("sent", listed.statusKey)
        assertEquals("acknowledged", confirmed.statusKey)
        assertEquals(Instant.parse("2026-09-15T12:05:00Z"), created.expiresAt)
        assertTrue(confirmed.physicalEvidence.reportedState == true)
        assertEquals(commandUuid.toString(), connections.first().headers["Idempotency-Key"])
        assertTrue(connections.first().requestBodyText.contains("\"target_state\":1"))
        assertTrue(connections.first().requestBodyText.contains("\"expires_at\":\"2026-09-15T12:05:00Z\""))
        assertEquals(listOf("POST", "GET", "GET"), connections.map { it.requestMethod })
    }

    @Test
    fun readsHistoricalCommandsWithNoExpiration() = runBlocking {
        val uuid = "44444444-4444-4444-8444-444444444444"
        val historical = commandJson(uuid, "sent", null, null, expiresAt = null)
        val client = api(ArrayDeque(listOf(
            StubResponse(200, pageEnvelope("[$historical]", false, null)),
            StubResponse(200, envelope(historical))
        )), mutableListOf())

        val command = client.commands().items.single()
        assertEquals("sent", command.statusKey)
        assertNull(command.expiresAt)
        assertNull(command.physicalEvidence.reportedState)
        assertEquals(command, client.command(uuid))
    }

    @Test
    fun createsAndReadsDurableDosingWithoutInventingPhysicalCommand() = runBlocking {
        val requestUuid = UUID.fromString("55555555-5555-4555-8555-555555555555")
        val pending = dosingJson(requestUuid.toString(), "pending", null, null)
        val completed = dosingJson(
            requestUuid.toString(),
            "completed",
            "66666666-6666-4666-8666-666666666666",
            "77777777-7777-4777-8777-777777777777"
        )
        val responses = ArrayDeque(
            listOf(
                StubResponse(202, envelope(pending)),
                StubResponse(200, envelope(completed))
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(responses, connections, uuid = { requestUuid })

        val created = api.createDosingRequest("flora_grow", 12.5)
        val confirmed = api.dosingRequest(requestUuid.toString())

        assertEquals("pending", created.statusKey)
        assertNull(created.commandUuid)
        assertNull(created.applicationUuid)
        assertEquals("completed", confirmed.statusKey)
        assertEquals(requestUuid.toString(), connections.first().headers["Idempotency-Key"])
        assertTrue(connections.first().requestBodyText.contains("\"amount_ml\":12.5"))
        assertFalse(connections.first().requestBodyText.contains("duration_ms"))
    }

    @Test
    fun readsCanonicalAutomationsAndExecutionsWithoutTreatingDispatchAsAck() = runBlocking {
        val ruleUuid = "66666666-6666-4666-8666-666666666666"
        val responses = ArrayDeque(
            listOf(
                StubResponse(200, pageEnvelope("[${automationJson(ruleUuid, 3, true)}]", false, null)),
                StubResponse(200, pageEnvelope("[${executionJson(ruleUuid, "dispatched")}]", false, null))
            )
        )
        val api = api(responses, mutableListOf())

        val rule = api.automations().items.single()
        val execution = api.automationExecutions().items.single()

        assertEquals(3, rule.version)
        assertTrue(rule.enabled)
        assertTrue(rule.action is ApiAutomationAction.SetState)
        assertTrue(rule.schedule is ApiAutomationSchedule.Daily)
        assertEquals("dispatched", execution.statusKey)
        assertNull(execution.commandUuid)
    }

    @Test
    fun readsSmartRulesWithExactDecimalAndPermissionEnforcedByApi() = runBlocking {
        val rule = smartRuleJson("66666666-6666-4666-8666-666666666666", 1, true)
        val connections = mutableListOf<StubHttpURLConnection>()
        val responses = ArrayDeque(listOf(
            StubResponse(200, pageEnvelope("[$rule]", true, "next+/page=")),
            StubResponse(200, pageEnvelope("[]", false, null)),
            StubResponse(403, problem(403, "authorization.scope_denied"))
        ))
        val consumer = api(responses, connections)

        val first = consumer.smartRules()
        assertEquals("28.1234", first.items.single().threshold)
        assertTrue(first.items.single().activeState)
        assertFalse(first.items.single().inactiveState)
        assertEquals("/api/v1/sites/university-lab/smart-rules", connections.first().url.path)
        assertEquals("Bearer access-token", connections.first().headers["Authorization"])
        assertTrue(consumer.smartRules(cursor = first.nextCursor).items.isEmpty())
        assertEquals("limit=50&cursor=next%2B%2Fpage%3D", connections[1].url.query)

        try {
            consumer.smartRules()
            fail("A forbidden response must not show a list")
        } catch (error: DomainApiException) {
            assertEquals(403, error.problem.status)
        }
    }

    @Test
    fun savesPausedSmartRulesWithAnIdempotentCreateAndVersionedEdits() = runBlocking {
        val uuid = "66666666-6666-4666-8666-666666666666"
        val connections = mutableListOf<StubHttpURLConnection>()
        val consumer = api(ArrayDeque(listOf(
            StubResponse(201, envelope(smartRuleJson(uuid, 1, false))),
            StubResponse(200, envelope(smartRuleJson(uuid, 2, false))),
            StubResponse(412, problem(412, "concurrency.version_mismatch")),
            StubResponse(204, "")
        )), connections)
        val draft = ApiSmartRuleDraft("Ventilar", "air_temperature", "above", "28.1234", "1.5",
            0, 120, 60, 50, "fan", true, false)

        val created = consumer.createSmartRule(uuid, draft)
        val updated = consumer.updateSmartRule(created.ruleUuid, created.version, draft)
        assertFalse(updated.enabled)
        assertEquals("1.5000", updated.hysteresis)
        try {
            consumer.deleteSmartRule(uuid, created.version)
            fail("Stale deletes must fail")
        } catch (failure: DomainApiException) {
            assertEquals(412, failure.problem.status)
        }
        consumer.deleteSmartRule(uuid, updated.version)

        assertEquals(listOf("POST", "PATCH", "DELETE", "DELETE"), connections.map { it.requestMethod })
        assertEquals(uuid, connections[0].headers["Idempotency-Key"])
        assertEquals("\"1\"", connections[1].headers["If-Match"])
        assertEquals("\"2\"", connections[3].headers["If-Match"])
        val create = JSONObject(connections[0].requestBodyText)
        assertEquals(uuid, create.getString("rule_uuid"))
        assertEquals("28.1234", create.getString("threshold"))
        assertEquals(1, create.getInt("active_state"))
        assertFalse(create.has("is_enabled"))
    }

    private fun smartRuleJson(uuid: String, version: Int, enabled: Boolean) = """{
        "rule_uuid":"$uuid", "version":$version, "name":"Ventilar",
        "sensor_key":"air_temperature", "direction":"above", "threshold":"28.1234",
        "hysteresis":"1.5000", "debounce_seconds":0, "cooldown_seconds":120,
        "freshness_seconds":60, "priority":50, "actuator_key":"fan",
        "active_state":1, "inactive_state":0, "is_enabled":$enabled
    }""".trimIndent()

    @Test
    fun createsUpdatesAndDeletesAutomationWithIdempotencyAndStrongVersion() = runBlocking {
        val ruleUuid = UUID.fromString("66666666-6666-4666-8666-666666666666")
        val responses = ArrayDeque(
            listOf(
                StubResponse(201, envelope(automationJson(ruleUuid.toString(), 1, false))),
                StubResponse(200, envelope(automationJson(ruleUuid.toString(), 2, true))),
                StubResponse(204, "")
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(responses, connections, uuid = { ruleUuid })
        val draft = ApiAutomationDraft(
            name = "Ventilación diaria",
            action = ApiAutomationAction.SetState("fan", true),
            schedule = ApiAutomationSchedule.Daily(
                timeOfDay = "08:30:00",
                timezoneName = "America/Mexico_City",
                misfireGraceSeconds = 300
            )
        )

        val created = api.createAutomation(draft)
        val enabled = api.updateAutomation(created.ruleUuid, created.version, enabled = true)
        api.deleteAutomation(enabled.ruleUuid, enabled.version)

        assertFalse(created.enabled)
        assertTrue(enabled.enabled)
        assertEquals(listOf("POST", "PATCH", "DELETE"), connections.map { it.requestMethod })
        assertEquals(ruleUuid.toString(), connections[0].headers["Idempotency-Key"])
        assertTrue(connections[0].requestBodyText.contains("\"rule_uuid\":\"$ruleUuid\""))
        assertTrue(connections[0].requestBodyText.contains("\"timezone_name\":\"America/Mexico_City\""))
        assertFalse(connections[0].requestBodyText.contains("is_enabled"))
        assertEquals("\"1\"", connections[1].headers["If-Match"])
        assertEquals("\"2\"", connections[2].headers["If-Match"])
    }

    @Test
    fun readsDurableAlertsWithCanonicalFiltersAndLifecycle() = runBlocking {
        val alertUuid = "11111111-1111-4111-8111-111111111111"
        val responses = ArrayDeque(
            listOf(
                StubResponse(
                    200,
                    pageEnvelope("[${alertJson(alertUuid, "open", null, null)}]", false, null)
                )
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()

        val alert = api(responses, connections).alerts(
            limit = 25,
            cursor = "opaque+/cursor=",
            statusKey = "open",
            severity = "critical"
        ).items.single()

        assertEquals("edge_offline", alert.alertKey)
        assertEquals("critical", alert.severity)
        assertEquals("open", alert.statusKey)
        assertEquals(2, alert.occurrenceCount)
        assertNull(alert.acknowledgedAt)
        assertTrue(connections.single().url.query.contains("cursor=opaque%2B%2Fcursor%3D"))
        assertTrue(connections.single().url.query.contains("status_key=open"))
        assertTrue(connections.single().url.query.contains("severity=critical"))
    }

    @Test
    fun acknowledgesAlertOnlineWithIdempotencyAndInvalidatesReadCache() = runBlocking {
        val alertUuid = "11111111-1111-4111-8111-111111111111"
        val acknowledgementUuid = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val cache = FakeResponseCache()
        cache.write(
            CACHE_SCOPE,
            "alerts?limit=100",
            CachedDomainResponse(pageEnvelope("[]", false, null), Instant.parse("2026-09-15T12:00:00Z"))
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(
            ArrayDeque(
                listOf(
                    StubResponse(
                        201,
                        envelope(
                            alertJson(
                                alertUuid,
                                "acknowledged",
                                "2026-09-15T12:01:00Z",
                                null
                            )
                        )
                    )
                )
            ),
            connections,
            uuid = { acknowledgementUuid },
            responseCache = cache
        )

        val acknowledged = api.acknowledgeAlert(alertUuid)

        assertEquals("acknowledged", acknowledged.statusKey)
        assertEquals(Instant.parse("2026-09-15T12:01:00Z"), acknowledged.acknowledgedAt)
        assertEquals("POST", connections.single().requestMethod)
        assertEquals(acknowledgementUuid.toString(), connections.single().headers["Idempotency-Key"])
        assertEquals("{}", connections.single().requestBodyText)
        assertNull(cache.read(CACHE_SCOPE, "alerts?limit=100"))
    }

    @Test
    fun acknowledgesAllOpenAlertsWithOneIdempotentRequest() = runBlocking {
        val key = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val cached = FakeResponseCache()
        cached.write(CACHE_SCOPE, "alerts?limit=100", CachedDomainResponse(pageEnvelope("[]", false, null), Instant.EPOCH))
        val connections = mutableListOf<StubHttpURLConnection>()
        val client = api(
            ArrayDeque(listOf(StubResponse(200, envelope("""{"acknowledged_count":37}""")))),
            connections, uuid = { key }, responseCache = cached
        )

        assertEquals(37, client.acknowledgeOpenAlerts())
        val request = connections.single()
        assertEquals("POST", request.requestMethod)
        assertTrue(request.url.path.endsWith("/alerts/acknowledgements"))
        assertEquals(key.toString(), request.headers["Idempotency-Key"])
        assertNull(cached.read(CACHE_SCOPE, "alerts?limit=100"))
    }

    @Test
    fun rejectsContradictoryAlertLifecycleInsteadOfInventingState() = runBlocking {
        val alertUuid = "11111111-1111-4111-8111-111111111111"
        val contradictory = alertJson(
            alertUuid,
            "open",
            "2026-09-15T12:01:00Z",
            null
        )

        val error = expectDomainError {
            api(
                ArrayDeque(listOf(StubResponse(200, pageEnvelope("[$contradictory]", false, null)))),
                mutableListOf()
            ).alerts()
        }

        assertEquals("api.invalid_response", error.problem.code)
    }

    @Test
    fun rejectsUnknownAutomationShapesAndInvalidClientDrafts() = runBlocking {
        val ruleUuid = "66666666-6666-4666-8666-666666666666"
        val invalidResponses = listOf(
            automationJson(ruleUuid, 1, false).replace("\"set_state\"", "\"unknown\""),
            automationJson(ruleUuid, 1, false).replace("America/Mexico_City", "Not/AZone")
        )
        invalidResponses.forEach { body ->
            val error = expectDomainError {
                api(
                    ArrayDeque(listOf(StubResponse(200, pageEnvelope("[$body]", false, null)))),
                    mutableListOf()
                ).automations()
            }
            assertEquals("api.invalid_response", error.problem.code)
        }

        val invalidExecution = executionJson(ruleUuid, "acknowledged")
        val executionError = expectDomainError {
            api(
                ArrayDeque(listOf(StubResponse(200, pageEnvelope("[$invalidExecution]", false, null)))),
                mutableListOf()
            ).automationExecutions()
        }
        assertEquals("api.invalid_response", executionError.problem.code)

        val draftError = expectDomainError {
            api(ArrayDeque<StubResponse>(), mutableListOf()).createAutomation(
                ApiAutomationDraft(
                    name = " ",
                    action = ApiAutomationAction.RunFor("fan", 0),
                    schedule = ApiAutomationSchedule.Weekdays(
                        "07:00:00",
                        "America/Mexico_City",
                        emptyList(),
                        300
                    )
                )
            )
        }
        assertEquals("api.invalid_response", draftError.problem.code)
    }

    @Test
    fun retriesLostIdempotentCommandWithTheSameUuidAndPayload() = runBlocking {
        val commandUuid = UUID.fromString("88888888-8888-4888-8888-888888888888")
        val responses = ArrayDeque(
            listOf(
                StubResponse(0, "", IOException("response lost")),
                StubResponse(202, envelope(commandJson(commandUuid.toString(), "pending", null, null)))
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(responses, connections, uuid = { commandUuid })

        val command = api.createSetStateCommand("fan", true)

        assertEquals("pending", command.statusKey)
        assertEquals(2, connections.size)
        assertEquals(
            connections[0].headers["Idempotency-Key"],
            connections[1].headers["Idempotency-Key"]
        )
        assertEquals(connections[0].requestBodyText, connections[1].requestBodyText)
    }

    @Test
    fun rejectsContradictoryCommandShapesAndUnknownLifecycle() = runBlocking {
        val invalid = listOf(
            commandJson("44444444-4444-4444-8444-444444444444", "unknown", null, null),
            commandJson("44444444-4444-4444-8444-444444444444", "pending", null, null)
                .replace("\"duration_ms\":null", "\"duration_ms\":100")
        )

        invalid.forEach { body ->
            val error = expectDomainError {
                api(ArrayDeque(listOf(StubResponse(200, envelope(body)))), mutableListOf())
                    .command("44444444-4444-4444-8444-444444444444")
            }
            assertEquals("api.invalid_response", error.problem.code)
        }
    }

    @Test
    fun changesCropByClosingCurrentCycleAndCreatingAnIdempotentUuidIntent() = runBlocking {
        val current = cycleJson(
            uuid = "11111111-1111-4111-8111-111111111111",
            cropKey = "lettuce",
            active = true,
            endedAt = null
        )
        val closed = cycleJson(
            uuid = "11111111-1111-4111-8111-111111111111",
            cropKey = "lettuce",
            active = false,
            endedAt = "2026-09-15T12:00:00Z"
        )
        val createdUuid = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val created = cycleJson(createdUuid.toString(), "chard", true, null)
        val responses = ArrayDeque(
            listOf(
                StubResponse(200, pageEnvelope("[$current]", false, null)),
                StubResponse(200, envelope(closed)),
                StubResponse(201, envelope(created))
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(
            responses,
            connections,
            now = { Instant.parse("2026-09-15T12:00:00Z") },
            uuid = { createdUuid }
        )

        val result = api.changeActiveCrop("chard", 35)

        assertEquals("chard", result.cropKey)
        assertEquals(listOf("GET", "PATCH", "POST"), connections.map { it.requestMethod })
        assertTrue(connections[1].requestBodyText.contains("\"is_active\":false"))
        assertTrue(connections[1].requestBodyText.contains("\"ended_at\":\"2026-09-15T12:00:00Z\""))
        assertEquals(createdUuid.toString(), connections[2].headers["Idempotency-Key"])
        assertTrue(connections[2].requestBodyText.contains("\"crop_key\":\"chard\""))
        assertFalse(connections[2].requestBodyText.contains("crop_id"))
    }

    @Test
    fun selectingTheAlreadyActiveCropDoesNotMutateIt() = runBlocking {
        val current = cycleJson(
            uuid = "11111111-1111-4111-8111-111111111111",
            cropKey = "lettuce",
            active = true,
            endedAt = null
        )
        val responses = ArrayDeque(listOf(StubResponse(200, pageEnvelope("[$current]", false, null))))
        val connections = mutableListOf<StubHttpURLConnection>()

        val result = api(responses, connections).changeActiveCrop("lettuce", 45)

        assertEquals("lettuce", result.cropKey)
        assertEquals(listOf("GET"), connections.map { it.requestMethod })
    }

    @Test
    fun preservesZeroMissingReadingsUtcAndOpaquePagination() = runBlocking {
        val responses = ArrayDeque(
            listOf(
                StubResponse(
                    200,
                    pageEnvelope(
                        """[{"event_uuid":"33333333-3333-4333-8333-333333333333","device_key":"edge_primary","source_record_key":null,"captured_at":"2026-09-15T11:59:59Z","ingested_at":"2026-09-15T12:00:00Z","crop_key":"lettuce","cycle_uuid":"11111111-1111-4111-8111-111111111111","readings":{"ph":0}}]""",
                        true,
                        "opaque+/cursor="
                    )
                )
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val page = api(responses, connections).measurements(
            limit = 1,
            cursor = "previous+/cursor=",
            capturedFrom = Instant.parse("2026-09-15T00:00:00Z"),
            capturedBefore = Instant.parse("2026-09-16T00:00:00Z")
        )

        assertEquals(0.0, page.items.single().readings.getValue("ph"), 0.0)
        assertFalse(page.items.single().readings.containsKey("orp"))
        assertEquals(Instant.parse("2026-09-15T11:59:59Z"), page.items.single().capturedAt)
        assertTrue(page.hasMore)
        assertEquals("opaque+/cursor=", page.nextCursor)
        assertTrue(connections.single().url.query.contains("cursor=previous%2B%2Fcursor%3D"))
    }

    @Test
    fun preservesAllMissingCaptureAndContinuesPagingToRealZero() = runBlocking {
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(ArrayDeque(listOf(
            StubResponse(200, pageEnvelope("[${measurementJson("{}")}]", true, "next+/page=")),
            StubResponse(200, pageEnvelope("[${measurementJson("{\"ph\":0}")}]", false, null))
        )), connections)
        val first = api.measurements(limit = 1)
        val second = api.measurements(limit = 1, cursor = first.nextCursor)

        assertTrue(first.items.single().readings.isEmpty())
        assertEquals(Instant.parse("2026-09-15T11:59:59Z"), first.items.single().capturedAt)
        assertTrue(first.hasMore)
        assertEquals("next+/page=", first.nextCursor)
        assertEquals(mapOf("ph" to 0.0), second.items.single().readings)
        assertFalse(second.hasMore)
        assertNull(second.nextCursor)
        assertTrue(connections.last().url.query.contains("cursor=next%2B%2Fpage%3D"))
    }

    @Test
    fun restoresAllMissingSnapshotFromExistingScopedCacheWithoutInventingReadings() = runBlocking {
        val cache = FakeResponseCache()
        val live = api(ArrayDeque(listOf(
            StubResponse(200, pageEnvelope("[${measurementJson("{}")}]", false, null))
        )), mutableListOf(), responseCache = cache)
        val observed = live.measurements()
        val offline = api(ArrayDeque(listOf(
            StubResponse(0, "", IOException("offline-1")),
            StubResponse(0, "", IOException("offline-2"))
        )), mutableListOf(), responseCache = cache)

        assertEquals(observed, offline.measurements())
        assertTrue(observed.items.single().readings.isEmpty())
        assertEquals(DomainDataSource.CACHE_FRESH, offline.dataStatus.value.source)
    }

    @Test
    fun rejectsMalformedReadingObjectsAndNonNumericValuesWithoutCoercingThemToZero() = runBlocking {
        val invalidReadings = listOf(
            "[]", "[0]", "null", "true", "0", "\"0\"",
            "{\"ph\":null}", "{\"ph\":true}", "{\"ph\":\"0\"}",
            "{\"ph\":1e999}", "{\"legacy_ce\":0}"
        )
        invalidReadings.forEach { readings ->
            val connections = mutableListOf<StubHttpURLConnection>()
            val error = expectDomainError {
                api(ArrayDeque(listOf(StubResponse(
                    200, pageEnvelope("[${measurementJson(readings)}]", false, null)
                ))), connections).measurements()
            }
            assertEquals(readings, "api.invalid_response", error.problem.code)
            assertEquals(1, connections.size)
        }
    }

    @Test
    fun rejectsUnknownApiVersionAndUnknownReadingKey() = runBlocking {
        val cases = listOf(
            """{"data":[],"meta":{"api_version":"2","request_id":"$REQUEST_ID","has_more":false,"next_cursor":null}}""",
            pageEnvelope(
                """[{"event_uuid":"33333333-3333-4333-8333-333333333333","device_key":"edge_primary","source_record_key":null,"captured_at":"2026-09-15T11:59:59Z","ingested_at":"2026-09-15T12:00:00Z","crop_key":null,"cycle_uuid":null,"readings":{"legacy_ce":1.2}}]""",
                false,
                null
            )
        )

        cases.forEach { body ->
            val error = expectDomainError {
                api(ArrayDeque(listOf(StubResponse(200, body))), mutableListOf())
                    .measurements()
            }
            assertEquals("api.invalid_response", error.problem.code)
        }
    }

    @Test
    fun rejectsUnknownSensorAndCropCatalogKeys() = runBlocking {
        val responses = ArrayDeque(
            listOf(
                StubResponse(
                    200,
                    envelope("""[{"sensor_key":"legacy_ce","name":"CE","unit_symbol":"mS","description":null,"display_order":1,"is_active":true}]""")
                ),
                StubResponse(
                    200,
                    envelope("""[{"crop_key":"legacy_crop","name":"Legacy","description":null,"default_cycle_days":30,"is_active":true}]""")
                )
            )
        )
        val api = api(responses, mutableListOf())

        assertEquals("api.invalid_response", expectDomainError { api.sensors() }.problem.code)
        assertEquals("api.invalid_response", expectDomainError { api.crops() }.problem.code)
    }

    @Test
    fun parsesProblemDetailsAndInvalidatesOnlyUnauthorizedSessions() = runBlocking {
        var unauthorizedCalls = 0
        val responses = ArrayDeque(
            listOf(
                StubResponse(401, problem(401, "auth.token_revoked")),
                StubResponse(403, problem(403, "authorization.scope_denied"))
            )
        )
        val api = api(responses, mutableListOf(), onUnauthorized = { unauthorizedCalls += 1 })

        val unauthorized = expectDomainError { api.sensors() }
        val forbidden = expectDomainError { api.sensors() }

        assertEquals("auth.token_revoked", unauthorized.problem.code)
        assertEquals(REQUEST_ID, unauthorized.problem.requestId)
        assertEquals("authorization.scope_denied", forbidden.problem.code)
        assertEquals(1, unauthorizedCalls)
        assertFalse(unauthorized.message.orEmpty().contains("Access denied"))
    }

    @Test
    fun classifiesOfflineWithoutLeakingTransportDetails() = runBlocking {
        val api = HttpHydroDomainApi(
            baseUrl = BASE_URL,
            contextProvider = { context },
            connectionFactory = { throw IOException("private-host.example: secret detail") }
        )

        val error = expectDomainError { api.sensors() }

        assertEquals("network.unavailable", error.problem.code)
        assertTrue(error.problem.transient)
        assertFalse(error.message.orEmpty().contains("private-host"))
    }

    @Test
    fun validatedGetFallsBackToScopedCacheAfterCancelableRetry() = runBlocking {
        val cache = FakeResponseCache()
        val liveResponses = ArrayDeque(listOf(
            StubResponse(200, envelope("""[{"sensor_key":"ph","name":"pH","unit_symbol":"pH","description":null,"display_order":1,"is_active":true}]"""))
        ))
        val live = api(liveResponses, mutableListOf(), responseCache = cache)
        assertEquals("ph", live.sensors().single().sensorKey)

        val retryDelays = mutableListOf<Long>()
        val offlineResponses = ArrayDeque(listOf(
            StubResponse(0, "", IOException("offline-1")),
            StubResponse(0, "", IOException("offline-2"))
        ))
        val offline = api(
            offlineResponses,
            mutableListOf(),
            responseCache = cache,
            retryDelay = { retryDelays += it }
        )

        assertEquals("ph", offline.sensors().single().sensorKey)
        assertEquals(listOf(250L), retryDelays)
        assertEquals(DomainDataSource.CACHE_FRESH, offline.dataStatus.value.source)
        assertEquals(Instant.parse("2026-09-15T12:00:00Z"), offline.dataStatus.value.cacheStoredAt)
    }

    @Test
    fun staleOrExpiredCacheIsExplicitAndNeverMasksUnauthorized() = runBlocking {
        val cache = FakeResponseCache()
        cache.write(
            CACHE_SCOPE,
            "catalogs/sensors",
            CachedDomainResponse(
                envelope("""[{"sensor_key":"ph","name":"pH","unit_symbol":"pH","description":null,"display_order":1,"is_active":true}]"""),
                Instant.parse("2026-09-13T12:00:00Z")
            )
        )
        val offline = api(
            ArrayDeque(listOf(
                StubResponse(0, "", IOException("offline-1")),
                StubResponse(0, "", IOException("offline-2"))
            )),
            mutableListOf(),
            now = { Instant.parse("2026-09-15T12:00:00Z") },
            responseCache = cache
        )
        assertEquals("ph", offline.sensors().single().sensorKey)
        assertEquals(DomainDataSource.CACHE_STALE, offline.dataStatus.value.source)

        val unauthorized = api(
            ArrayDeque(listOf(StubResponse(401, problem(401, "auth.token_revoked")))),
            mutableListOf(),
            responseCache = cache
        )
        assertEquals("auth.token_revoked", expectDomainError { unauthorized.sensors() }.problem.code)
        assertEquals(DomainDataSource.UNAVAILABLE, unauthorized.dataStatus.value.source)

        val expired = api(
            ArrayDeque(listOf(
                StubResponse(0, "", IOException("offline-1")),
                StubResponse(0, "", IOException("offline-2"))
            )),
            mutableListOf(),
            now = { Instant.parse("2026-09-23T12:00:01Z") },
            responseCache = cache
        )
        assertEquals("network.unavailable", expectDomainError { expired.sensors() }.problem.code)
        assertNull(cache.read(CACHE_SCOPE, "catalogs/sensors"))
    }

    @Test
    fun physicalIntentNeverFallsBackToCachedGet() = runBlocking {
        val cache = FakeResponseCache()
        cache.write(
            CACHE_SCOPE,
            "commands?limit=100",
            CachedDomainResponse(pageEnvelope("[]", false, null), Instant.parse("2026-09-15T12:00:00Z"))
        )
        val api = api(
            ArrayDeque(listOf(
                StubResponse(0, "", IOException("offline-1")),
                StubResponse(0, "", IOException("offline-2"))
            )),
            mutableListOf(),
            uuid = { UUID.fromString("99999999-9999-4999-8999-999999999999") },
            responseCache = cache
        )

        assertEquals(
            "network.unavailable",
            expectDomainError { api.createSetStateCommand("fan", true) }.problem.code
        )
    }

    @Test
    fun acceptedPhysicalIntentInvalidatesRelatedReads() = runBlocking {
        val cache = FakeResponseCache()
        cache.write(
            CACHE_SCOPE,
            "commands?limit=100",
            CachedDomainResponse(pageEnvelope("[]", false, null), Instant.parse("2026-09-15T12:00:00Z"))
        )
        cache.write(
            CACHE_SCOPE,
            "catalogs/actuators",
            CachedDomainResponse(envelope("[]"), Instant.parse("2026-09-15T12:00:00Z"))
        )
        val commandUuid = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val api = api(
            ArrayDeque(listOf(
                StubResponse(202, envelope(commandJson(commandUuid.toString(), "pending", null, null)))
            )),
            mutableListOf(),
            uuid = { commandUuid },
            responseCache = cache
        )

        assertEquals("pending", api.createSetStateCommand("fan", true).statusKey)
        assertNull(cache.read(CACHE_SCOPE, "commands?limit=100"))
        assertNull(cache.read(CACHE_SCOPE, "catalogs/actuators"))
    }

    @Test
    fun createsAndClosesAnEphemeralCameraSessionWithoutCachingItsBearer() = runBlocking {
        val sessionUuid = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        val idempotencyUuid = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
        val responses = ArrayDeque(
            listOf(
                StubResponse(201, envelope(cameraSessionJson(sessionUuid.toString()))),
                StubResponse(204, "")
            )
        )
        val connections = mutableListOf<StubHttpURLConnection>()
        val api = api(responses, connections, uuid = { idempotencyUuid })

        val session = api.createCameraSession()
        api.closeCameraSession(session.sessionUuid)

        assertEquals(sessionUuid.toString(), session.sessionUuid)
        assertEquals("https://media.example.test/whep/sites/university-lab/$sessionUuid", session.playbackUrl)
        assertEquals(listOf("POST", "DELETE"), connections.map { it.requestMethod })
        assertEquals(idempotencyUuid.toString(), connections.first().headers["Idempotency-Key"])
        assertEquals(
            "https://api.example.test/api/v1/sites/university-lab/camera-sessions/$sessionUuid",
            connections.last().url.toString()
        )
        assertFalse(connections.last().headers.values.any { it.contains(session.accessToken) })
    }

    @Test
    fun rejectsUnsafeCameraUrlsAndHeaderInjectedMediaTokensAsInvalidResponses() = runBlocking {
        val original = cameraSessionJson("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        val validUrl = "https://media.example.test/whep/sites/university-lab/bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val invalidBodies = listOf(
            original.replace(validUrl, "https://user:pass@media.example.test/whep"),
            original.replace(validUrl, "https://media.example.test/whep?token=x"),
            original.replace(validUrl, "https://media.example.test:0/whep"),
            original.replace("synthetic-ephemeral-camera-bearer-token", "synthetic-ephemeral-camera-bearer-token\\r\\nInjected: value")
        )
        invalidBodies.forEach { body ->
            val responses = ArrayDeque(listOf(StubResponse(201, envelope(body))))
            val connections = mutableListOf<StubHttpURLConnection>()
            val error = expectDomainError { api(responses, connections).createCameraSession() }
            assertEquals("api.invalid_response", error.problem.code)
            assertEquals(1, connections.size) // API only; no media transport/cache fallback
        }
    }

    @Test
    fun cancellationDuringReadBackoffStopsBeforeCacheFallback() = runBlocking {
        val cache = FakeResponseCache()
        cache.write(
            CACHE_SCOPE,
            "catalogs/sensors",
            CachedDomainResponse(envelope("[]"), Instant.parse("2026-09-15T12:00:00Z"))
        )
        val api = api(
            ArrayDeque(listOf(StubResponse(0, "", IOException("offline")))),
            mutableListOf(),
            responseCache = cache,
            retryDelay = { throw CancellationException("screen left") }
        )

        val error = runCatching { api.sensors() }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertEquals(DomainDataSource.IDLE, api.dataStatus.value.source)
    }

    @Test
    fun contextResolverFailsClosedForMissingOrAmbiguousSites() {
        val missing = runCatching { DomainApiContextResolver.resolve("token", emptyList()) }.exceptionOrNull()
        val ambiguous = runCatching {
            DomainApiContextResolver.resolve("token", listOf("site-a", "site-b"))
        }.exceptionOrNull()

        assertEquals("authorization.site_required", (missing as DomainApiException).problem.code)
        assertEquals("mobile.site_selection_required", (ambiguous as DomainApiException).problem.code)
        assertEquals("site-a", DomainApiContextResolver.resolve("token", listOf("site-a", "site-a")).siteKey)
    }

    private fun api(
        responses: ArrayDeque<StubResponse>,
        connections: MutableList<StubHttpURLConnection>,
        now: () -> Instant = { Instant.parse("2026-09-15T12:00:00Z") },
        uuid: () -> UUID = { UUID.randomUUID() },
        onUnauthorized: suspend () -> Unit = {},
        responseCache: DomainResponseCache = NoOpDomainResponseCache,
        retryDelay: suspend (Long) -> Unit = {}
    ) = HttpHydroDomainApi(
        baseUrl = BASE_URL,
        contextProvider = { context },
        onUnauthorized = onUnauthorized,
        responseCache = responseCache,
        cacheScopeProvider = { CACHE_SCOPE },
        now = now,
        uuid = uuid,
        retryDelay = retryDelay,
        connectionFactory = { url ->
            val response = responses.removeFirst()
            StubHttpURLConnection(
                url,
                response.status,
                response.body,
                response.responseFailure
            ).also(connections::add)
        }
    )

    private suspend fun expectDomainError(block: suspend () -> Unit): DomainApiException {
        try {
            block()
            fail("Expected DomainApiException")
        } catch (error: DomainApiException) {
            return error
        }
        throw AssertionError("unreachable")
    }

    private fun envelope(data: String): String =
        """{"data":$data,"meta":{"api_version":"1","request_id":"$REQUEST_ID"}}"""

    private fun pageEnvelope(data: String, hasMore: Boolean, nextCursor: String?): String =
        """{"data":$data,"meta":{"api_version":"1","request_id":"$REQUEST_ID","has_more":$hasMore,"next_cursor":${nextCursor?.let { "\"$it\"" } ?: "null"}}}"""

    private fun problem(status: Int, code: String): String =
        """{"type":"about:blank","title":"Request failed","status":$status,"code":"$code","detail":"Access denied","request_id":"$REQUEST_ID"}"""

    private fun cycleJson(uuid: String, cropKey: String, active: Boolean, endedAt: String?): String =
        """{"cycle_uuid":"$uuid","crop_key":"$cropKey","started_at":"2026-09-01T00:00:00Z","ended_at":${endedAt?.let { "\"$it\"" } ?: "null"},"planned_duration_days":45,"is_active":$active,"source":"api_v1","notes":null,"created_at":"2026-09-01T00:00:00Z","updated_at":null}"""

    private fun measurementJson(readings: String): String =
        """{"event_uuid":"33333333-3333-4333-8333-333333333333","device_key":"edge_primary","source_record_key":null,"captured_at":"2026-09-15T11:59:59Z","ingested_at":"2026-09-15T12:00:00Z","crop_key":null,"cycle_uuid":null,"readings":$readings}"""

    private fun commandJson(
        uuid: String,
        status: String,
        completedAt: String?,
        reportedState: Int?,
        expiresAt: String? = "2026-09-15T12:05:00Z"
    ): String =
        """{"command_uuid":"$uuid","actuator_key":"fan","command_key":"set_state","target_state":1,"duration_ms":null,"status_key":"$status","requested_at":"2026-09-15T12:00:00Z","sent_at":${if (status == "pending") "null" else "\"2026-09-15T12:00:01Z\""},"acknowledged_at":${completedAt?.let { "\"$it\"" } ?: "null"},"failed_at":null,"expires_at":${expiresAt?.let { "\"$it\"" } ?: "null"},"error_code":null,"error_message":null,"physical_evidence":{"accepted_at":null,"completed_at":${completedAt?.let { "\"$it\"" } ?: "null"},"completion_basis":${completedAt?.let { "\"output_applied\"" } ?: "null"},"reported_state":${reportedState ?: "null"}}}"""

    private fun dosingJson(
        uuid: String,
        status: String,
        commandUuid: String?,
        applicationUuid: String?
    ): String =
        """{"request_uuid":"$uuid","nutrient_key":"flora_grow","actuator_key":"flora_grow_pump","amount_ml":12.5,"status_key":"$status","command_uuid":${commandUuid?.let { "\"$it\"" } ?: "null"},"application_uuid":${applicationUuid?.let { "\"$it\"" } ?: "null"},"requested_at":"2026-09-15T12:00:00Z","expires_at":"2026-09-15T12:05:00Z","correlated_at":${commandUuid?.let { "\"2026-09-15T12:00:01Z\"" } ?: "null"},"completed_at":${applicationUuid?.let { "\"2026-09-15T12:00:03Z\"" } ?: "null"},"failed_at":null,"error_message":null,"updated_at":"2026-09-15T12:00:03Z"}"""

    private fun automationJson(uuid: String, version: Int, enabled: Boolean): String =
        """{"rule_uuid":"$uuid","version":$version,"name":"Ventilación diaria","action":{"actuator_key":"fan","action_key":"set_state","target_state":1},"schedule":{"schedule_type":"daily","time_of_day":"08:30:00","timezone_name":"America/Mexico_City","misfire_grace_seconds":300},"is_enabled":$enabled,"deleted_at":null,"next_run_at":"2026-09-16T14:30:00Z","updated_at":"2026-09-15T12:00:03Z"}"""

    private fun executionJson(ruleUuid: String, status: String): String =
        """{"execution_uuid":"99999999-9999-4999-8999-999999999999","rule_uuid":"$ruleUuid","scheduled_for":"2026-09-16T14:30:00Z","status_key":"$status","command_uuid":null,"error_message":null}"""

    private fun alertJson(
        uuid: String,
        status: String,
        acknowledgedAt: String?,
        resolvedAt: String?
    ): String =
        """{"alert_uuid":"$uuid","alert_key":"edge_offline","severity":"critical","subject_type":"device","subject_key":"edge_main","status_key":"$status","summary":"Edge sin health reciente","detail":"La evidencia superó el umbral.","occurrence_count":2,"occurred_at":"2026-09-15T12:00:00Z","first_occurred_at":"2026-09-15T11:55:00Z","last_occurred_at":"2026-09-15T12:00:00Z","acknowledged_at":${acknowledgedAt?.let { "\"$it\"" } ?: "null"},"resolved_at":${resolvedAt?.let { "\"$it\"" } ?: "null"},"correlation_uuid":null}"""

    private fun cameraSessionJson(uuid: String): String =
        """{"session_uuid":"$uuid","site_key":"university-lab","transport":"webrtc-whep","status":"requested","playback_url":"https://media.example.test/whep/sites/university-lab/$uuid","access_token":"synthetic-ephemeral-camera-bearer-token","expires_at":"2026-09-15T12:05:00Z"}"""

    private data class StubResponse(
        val status: Int,
        val body: String,
        val responseFailure: IOException? = null
    )

    private class FakeResponseCache : DomainResponseCache {
        private val values = mutableMapOf<Pair<String, String>, CachedDomainResponse>()

        override suspend fun read(scope: String, key: String): CachedDomainResponse? =
            values[scope to key]

        override suspend fun write(scope: String, key: String, response: CachedDomainResponse) {
            values[scope to key] = response
        }

        override suspend fun remove(scope: String, key: String) {
            values.remove(scope to key)
        }

        override suspend fun removeByPrefix(scope: String, prefixes: Set<String>) {
            values.keys.removeAll { (entryScope, key) ->
                entryScope == scope && prefixes.any { prefix -> key.startsWith(prefix) }
            }
        }

        override suspend fun clearScope(scope: String) {
            values.keys.removeAll { it.first == scope }
        }
    }

    private class StubHttpURLConnection(
        url: URL,
        private val status: Int,
        private val responseBody: String,
        private val responseFailure: IOException? = null
    ) : HttpURLConnection(url) {
        private val requestBody = ByteArrayOutputStream()
        private var recordedRequestMethod = "GET"
        val headers = mutableMapOf<String, String>()
        val requestBodyText: String get() = requestBody.toString(Charsets.UTF_8.name())

        override fun setRequestMethod(method: String) {
            recordedRequestMethod = method
        }

        override fun getRequestMethod(): String = recordedRequestMethod

        override fun setRequestProperty(key: String, value: String) {
            headers[key] = value
        }

        override fun getOutputStream() = requestBody
        override fun getResponseCode(): Int = responseFailure?.let { throw it } ?: status
        override fun getInputStream() = ByteArrayInputStream(responseBody.toByteArray())
        override fun getErrorStream() = ByteArrayInputStream(responseBody.toByteArray())
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun connect() = Unit
    }

    companion object {
        private const val BASE_URL = "https://api.example.test/api/v1"
        private const val CACHE_SCOPE = "7:university-lab"
        private const val REQUEST_ID = "99999999-9999-4999-8999-999999999999"
    }
}
