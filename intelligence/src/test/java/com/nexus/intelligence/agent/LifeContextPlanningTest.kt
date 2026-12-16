package com.nexus.intelligence.agent

import com.nexus.core.result.NexusResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testet den Datenfluss Wetter -> Kleidung (mit Fake-Tools; echte Tools brauchen Android). */
class LifeContextPlanningTest {

    private val recognizer = RuleBasedIntentRecognizer()

    private fun registry(weatherHandler: suspend (ToolCall) -> ToolResult): Triple<ToolRegistry, FakeTool, FakeTool> {
        val weather = FakeTool(
            "weather",
            listOf(spec("forecast", optional = listOf("location", "when"))),
            weatherHandler
        )
        val clothing = FakeTool(
            "clothing",
            listOf(
                spec(
                    "recommend",
                    "feels_like_min" to "?", "feels_like_max" to "?", "wind_max_kmh" to "?",
                    "precip_prob_max" to "?", "precip_sum_mm" to "?",
                    optional = listOf(
                        "place", "orig_place", "orig_feels_like_min", "orig_feels_like_max",
                        "orig_wind_max_kmh", "orig_precip_prob_max", "orig_precip_sum_mm", "hours_outdoors"
                    )
                )
            )
        )
        return Triple(ToolRegistry(listOf(weather, clothing)), weather, clothing)
    }

    private fun data(call: ToolCall): ToolResult = ToolResult.Success(
        "Wetter ${call.params["location"]}",
        mapOf(
            "place" to call.params["location"].orEmpty(), "feels_like_min" to "3.0", "feels_like_max" to "8.0",
            "wind_max_kmh" to "20.0", "precip_prob_max" to "60", "precip_sum_mm" to "1.5"
        )
    )

    @Test fun route_sentence_is_recognized_as_outfit_with_origin_and_destination() {
        val intent = recognizer.recognizeText(
            "Ich möchte von Hamm nach Köln fahren. Prüfe das Wetter und sag mir, welche Kleidung ich anziehen sollte."
        ).single()
        assertEquals("outfit.recommend", intent.name)
        assertEquals("Hamm", intent.params["origin"])
        assertEquals("Köln", intent.params["destination"])
    }

    @Test fun outfit_plan_passes_weather_results_to_clothing_step() = runTest {
        val (reg, weather, clothing) = registry { data(it) }
        val intents = listOf(Intent("outfit.recommend", mapOf("origin" to "Hamm", "destination" to "Köln")))
        val planning = RuleBasedPlanner(reg).plan(intents, AgentContext()) as PlanningResult.Planned
        assertEquals(emptyList<String>(), PlanValidator.validate(planning.plan, reg))
        assertEquals(listOf("i0.orig", "i0.dest", "i0.rec"), planning.plan.steps.map { it.id })

        val report = ExecutionEngine(ToolRouter(reg)).execute(planning.plan)
        assertEquals(PlanState.COMPLETED, report.state)
        val recCall = clothing.calls.single()
        assertEquals("3.0", recCall.params["feels_like_min"])
        assertEquals("Köln", recCall.params["place"])
        assertEquals("Hamm", recCall.params["orig_place"])
        assertEquals(listOf("Hamm", "Köln"), weather.calls.map { it.params["location"] })
    }

    @Test fun failed_weather_means_no_recommendation_on_guesswork() = runTest {
        val (reg, _, clothing) = registry { call ->
            if (call.params["location"] == "Köln") ToolResult.Failure(FailureKind.UNAVAILABLE, "offline") else data(call)
        }
        val planning = RuleBasedPlanner(reg).plan(
            listOf(Intent("outfit.recommend", mapOf("destination" to "Köln"))), AgentContext()
        ) as PlanningResult.Planned
        val report = ExecutionEngine(ToolRouter(reg)).execute(planning.plan)
        assertEquals(StepState.FAILED, report.outcomes.first { it.step.id == "i0.dest" }.state)
        assertEquals(StepState.SKIPPED, report.outcomes.first { it.step.id == "i0.rec" }.state)
        assertTrue(clothing.calls.isEmpty())
    }

    @Test fun missing_reference_value_fails_step_instead_of_running_with_blank() = runTest {
        val (reg, _, clothing) = registry { ToolResult.Success("ok", mapOf("place" to "X")) } // keine Zahlenwerte
        val planning = RuleBasedPlanner(reg).plan(
            listOf(Intent("outfit.recommend", mapOf("destination" to "Köln"))), AgentContext()
        ) as PlanningResult.Planned
        val report = ExecutionEngine(ToolRouter(reg)).execute(planning.plan)
        val rec = report.outcomes.last()
        assertEquals(StepState.FAILED, rec.state)
        assertTrue((rec.result as ToolResult.Failure).kind == FailureKind.INVALID_PARAMS)
        assertTrue(clothing.calls.isEmpty())
    }

    @Test fun validator_rejects_reference_without_dependency() {
        val (reg, _, _) = registry { data(it) }
        val plan = planOf(
            step("a", "weather", "forecast"),
            step("b", "weather", "forecast", params = mapOf("location" to "{{a.place}}"))
        )
        assertTrue(PlanValidator.validate(plan, reg).any { it.contains("abhängig") })
    }

    @Test fun step_timeout_is_reported_not_hidden() = runTest {
        val slow = FakeTool("slow", listOf(ToolActionSpec("run", "x", timeoutMs = 1_000L))) {
            kotlinx.coroutines.delay(10_000)
            ToolResult.Success("fertig")
        }
        val report = ExecutionEngine(ToolRouter(ToolRegistry(listOf(slow)))).execute(planOf(step("a", "slow", "run")))
        assertEquals(PlanState.FAILED, report.state)
        assertTrue((report.outcomes.single().result as ToolResult.Failure).message.contains("Zeitlimit"))
    }

    @Test fun external_agents_are_disabled_by_default_and_need_approvals() = runTest {
        val registry = ExternalAgentRegistry()
        registry.register(object : ExternalAgent {
            override val info = ExternalAgentInfo("x", "Test", ExternalAgentRole.RESEARCH, "kostenpflichtig")
            override suspend fun ask(request: ExternalAgentRequest) = NexusResult.success("antwort")
        })
        assertTrue(registry.enabled().isEmpty())
        val denied = registry.consult("x", ExternalAgentRequest("frage", costApproved = true))
        assertTrue(denied is NexusResult.Error)

        val enabledRegistry = ExternalAgentRegistry { true }
        enabledRegistry.register(object : ExternalAgent {
            override val info = ExternalAgentInfo("x", "Test", ExternalAgentRole.RESEARCH, "kostenpflichtig")
            override suspend fun ask(request: ExternalAgentRequest) = NexusResult.success("antwort")
        })
        assertTrue(enabledRegistry.consult("x", ExternalAgentRequest("frage")) is NexusResult.Error)
        assertTrue(enabledRegistry.consult("x", ExternalAgentRequest("frage", costApproved = true, containsPrivateContent = true)) is NexusResult.Error)
        assertTrue(enabledRegistry.consult("x", ExternalAgentRequest("frage", costApproved = true)) is NexusResult.Success)
    }
}
