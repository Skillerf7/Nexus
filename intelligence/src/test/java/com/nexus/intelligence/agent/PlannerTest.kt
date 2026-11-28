package com.nexus.intelligence.agent

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTest {

    private val env = TestEnv()
    private val planner = RuleBasedPlanner(env.registry)
    private val ctx = AgentContext()

    private fun planned(result: PlanningResult): PlanningResult.Planned {
        assertTrue("erwartet Planned, war $result", result is PlanningResult.Planned)
        return result as PlanningResult.Planned
    }

    @Test fun single_device_intent_becomes_one_step() = runTest {
        val result = planned(planner.plan(listOf(intent("device.battery")), ctx))
        val step = result.plan.steps.single()
        assertEquals("i0.run", step.id)
        assertEquals(ToolCall("device", "battery", emptyMap()), step.call)
        assertEquals(PlanOrigin.RULES, result.plan.origin)
    }

    @Test fun compound_intents_become_independent_steps() = runTest {
        val result = planned(planner.plan(listOf(intent("device.battery"), intent("device.storage")), ctx))
        assertEquals(listOf("i0.run", "i1.run"), result.plan.steps.map { it.id })
        assertEquals(listOf("battery", "storage"), result.plan.steps.map { it.call.action })
        assertTrue(result.plan.steps.all { it.dependsOn.isEmpty() })
    }

    @Test fun project_with_task_creates_dependent_steps() = runTest {
        val result = planned(
            planner.plan(listOf(intent("projects.create_with_task", "name" to "Hausumbau", "title" to "Fliesen")), ctx)
        )
        val steps = result.plan.steps
        assertEquals(2, steps.size)
        assertEquals("create", steps[0].call.action)
        assertEquals(mapOf("name" to "Hausumbau"), steps[0].call.params)
        assertEquals("add_task", steps[1].call.action)
        assertEquals(mapOf("project" to "Hausumbau", "title" to "Fliesen"), steps[1].call.params)
        assertEquals(listOf(steps[0].id), steps[1].dependsOn)
    }

    @Test fun missing_required_param_asks_question() = runTest {
        val result = planner.plan(listOf(intent("notes.create")), ctx)
        assertTrue(result is PlanningResult.NeedsInput)
        result as PlanningResult.NeedsInput
        assertEquals("title", result.missingParam)
        assertEquals("Was soll in der Notiz stehen?", result.question)
        assertEquals(0, result.intentIndex)
    }

    @Test fun missing_project_name_in_combined_intent_asks_for_name() = runTest {
        val result = planner.plan(listOf(intent("projects.create_with_task", "title" to "Fliesen")), ctx)
        assertTrue(result is PlanningResult.NeedsInput)
        assertEquals("name", (result as PlanningResult.NeedsInput).missingParam)
    }

    @Test fun optional_params_are_not_required() = runTest {
        val result = planned(planner.plan(listOf(intent("notes.create", "title" to "Milch")), ctx))
        assertEquals(mapOf("title" to "Milch"), result.plan.steps.single().call.params)
    }

    @Test fun future_feature_is_reported_as_unsupported_not_faked() = runTest {
        val result = planner.plan(listOf(intent("weather.forecast", "location" to "Köln")), ctx)
        assertTrue(result is PlanningResult.Unsupported)
        assertTrue((result as PlanningResult.Unsupported).reason.contains("Arbeitspaket E"))
    }

    @Test fun supported_part_is_planned_and_unsupported_part_becomes_warning() = runTest {
        val result = planned(planner.plan(listOf(intent("device.battery"), intent("weather.forecast")), ctx))
        assertEquals(1, result.plan.steps.size)
        assertEquals(1, result.warnings.size)
    }

    @Test fun unknown_intent_is_unsupported() = runTest {
        assertTrue(planner.plan(listOf(intent("foo.bar")), ctx) is PlanningResult.Unsupported)
    }

    @Test fun unregistered_tool_is_unsupported() = runTest {
        val registryWithoutNotes = ToolRegistry(listOf(env.device))
        val result = RuleBasedPlanner(registryWithoutNotes).plan(listOf(intent("notes.list")), ctx)
        assertTrue(result is PlanningResult.Unsupported)
    }

    @Test fun empty_intent_list_is_unsupported() = runTest {
        assertTrue(planner.plan(emptyList(), ctx) is PlanningResult.Unsupported)
    }

    // ---- PlanValidator

    @Test fun validator_accepts_valid_plan() {
        val plan = planOf(step("a", "device", "battery"), step("b", "notes", "search", mapOf("query" to "x"), listOf("a")))
        assertTrue(PlanValidator.validate(plan, env.registry).isEmpty())
    }

    @Test fun validator_rejects_unknown_tool_action_and_params() {
        assertTrue(PlanValidator.validate(planOf(step("a", "ghost", "x")), env.registry).isNotEmpty())
        assertTrue(PlanValidator.validate(planOf(step("a", "device", "fly")), env.registry).isNotEmpty())
        assertTrue(
            PlanValidator.validate(planOf(step("a", "device", "battery", mapOf("evil" to "1"))), env.registry).isNotEmpty()
        )
    }

    @Test fun validator_rejects_missing_required_param() {
        assertTrue(PlanValidator.validate(planOf(step("a", "notes", "create")), env.registry).isNotEmpty())
        assertTrue(
            PlanValidator.validate(planOf(step("a", "notes", "create", mapOf("title" to "  "))), env.registry).isNotEmpty()
        )
    }

    @Test fun validator_rejects_bad_structure() {
        assertTrue(PlanValidator.validate(Plan("leer", emptyList()), env.registry).isNotEmpty())
        val duplicate = planOf(step("a", "device", "battery"), step("a", "device", "memory"))
        assertTrue(PlanValidator.validate(duplicate, env.registry).isNotEmpty())
        val forward = planOf(step("a", "device", "battery", dependsOn = listOf("b")), step("b", "device", "memory"))
        assertTrue(PlanValidator.validate(forward, env.registry).isNotEmpty())
    }

    @Test fun composite_planner_falls_through_unsupported() = runTest {
        val first = object : Planner {
            override suspend fun plan(intents: List<Intent>, context: AgentContext): PlanningResult =
                PlanningResult.Unsupported("nein")
        }
        val result = CompositePlanner(listOf(first, planner)).plan(listOf(intent("device.battery")), ctx)
        assertTrue(result is PlanningResult.Planned)
    }
}
