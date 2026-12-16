package com.nexus.intelligence.agent

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionEngineTest {

    private fun engine(env: TestEnv) = ExecutionEngine(ToolRouter(env.registry), clock = { 1L })

    @Test fun all_steps_succeed() = runTest {
        val env = TestEnv()
        val plan = planOf(step("a", "device", "battery"), step("b", "device", "storage"))
        val report = engine(env).execute(plan)
        assertEquals(PlanState.COMPLETED, report.state)
        assertEquals(listOf(StepState.SUCCEEDED, StepState.SUCCEEDED), report.outcomes.map { it.state })
        assertEquals(listOf("battery", "storage"), env.device.calls.map { it.action })
    }

    @Test fun failed_step_skips_dependents_but_not_independent_steps() = runTest {
        val env = TestEnv(deviceHandler = { call ->
            if (call.action == "battery") ToolResult.Failure(FailureKind.EXECUTION_ERROR, "kaputt")
            else ToolResult.Success("ok")
        })
        val plan = planOf(
            step("a", "device", "battery"),
            step("b", "device", "storage", dependsOn = listOf("a")),
            step("c", "device", "memory")
        )
        val report = engine(env).execute(plan)
        assertEquals(
            listOf(StepState.FAILED, StepState.SKIPPED, StepState.SUCCEEDED),
            report.outcomes.map { it.state }
        )
        assertEquals(PlanState.PARTIALLY_COMPLETED, report.state)
        // übersprungener Schritt wurde nie ausgeführt
        assertEquals(listOf("battery", "memory"), env.device.calls.map { it.action })
    }

    @Test fun all_failed_means_failed_plan() = runTest {
        val env = TestEnv(deviceHandler = { ToolResult.Failure(FailureKind.NOT_FOUND, "weg") })
        val report = engine(env).execute(planOf(step("a", "device", "battery")))
        assertEquals(PlanState.FAILED, report.state)
        assertTrue(report.outcomes.single().result is ToolResult.Failure)
    }

    @Test fun unknown_tool_step_fails_with_unavailable() = runTest {
        val report = engine(TestEnv()).execute(planOf(step("a", "ghost", "x")))
        val result = report.outcomes.single().result as ToolResult.Failure
        assertEquals(FailureKind.UNAVAILABLE, result.kind)
        assertEquals(StepState.FAILED, report.outcomes.single().state)
    }

    @Test fun destructive_action_without_confirmation_is_not_executed() = runTest {
        val tool = FakeTool("danger", listOf(spec("wipe", risk = ActionRisk.DESTRUCTIVE)))
        val engine = ExecutionEngine(ToolRouter(ToolRegistry(listOf(tool))), clock = { 1L })
        val report = engine.execute(planOf(step("a", "danger", "wipe")))
        assertTrue(tool.calls.isEmpty())
        assertEquals(FailureKind.CONFIRMATION_REQUIRED, (report.outcomes.single().result as ToolResult.Failure).kind)
    }

    @Test fun destructive_action_is_denied_when_user_says_no() = runTest {
        val tool = FakeTool("danger", listOf(spec("wipe", risk = ActionRisk.DESTRUCTIVE)))
        val engine = ExecutionEngine(ToolRouter(ToolRegistry(listOf(tool))), clock = { 1L })
        engine.execute(planOf(step("a", "danger", "wipe")), confirmation = ConfirmationHandler { _, _ -> false })
        assertTrue(tool.calls.isEmpty())
    }

    @Test fun destructive_action_runs_after_confirmation() = runTest {
        val tool = FakeTool("danger", listOf(spec("wipe", risk = ActionRisk.DESTRUCTIVE)))
        val engine = ExecutionEngine(ToolRouter(ToolRegistry(listOf(tool))), clock = { 1L })
        val report = engine.execute(planOf(step("a", "danger", "wipe")), confirmation = ConfirmationHandler { _, _ -> true })
        assertEquals(1, tool.calls.size)
        assertEquals(PlanState.COMPLETED, report.state)
    }

    @Test fun listener_receives_events_in_order() = runTest {
        val listener = RecordingListener()
        engine(TestEnv()).execute(planOf(step("a", "device", "battery"), step("b", "device", "memory")), listener)
        assertEquals(
            listOf(
                "plan-start",
                "start:a", "end:a:SUCCEEDED",
                "start:b", "end:b:SUCCEEDED",
                "plan-end:COMPLETED"
            ),
            listener.events
        )
    }

    @Test fun listener_failure_does_not_break_execution() = runTest {
        val broken = object : ExecutionListener {
            override suspend fun onStepStarted(step: PlanStep) {
                throw IllegalStateException("Listener kaputt")
            }
        }
        val report = engine(TestEnv()).execute(planOf(step("a", "device", "battery")), broken)
        assertEquals(PlanState.COMPLETED, report.state)
    }

    @Test fun outcomes_carry_timestamps() = runTest {
        val report = engine(TestEnv()).execute(planOf(step("a", "device", "battery")))
        val outcome = report.outcomes.single()
        assertEquals(1L, outcome.startedAt)
        assertEquals(1L, outcome.finishedAt)
    }

    @Test fun cancellation_marks_steps_cancelled_and_notifies_listener() = runTest {
        val slow = FakeTool("slow", listOf(spec("wait")), handler = { awaitCancellation() })
        val env = TestEnv()
        val registry = ToolRegistry(listOf(slow, env.device))
        val engine = ExecutionEngine(ToolRouter(registry), clock = { 1L })
        val listener = RecordingListener()

        val job = launch {
            engine.execute(planOf(step("a", "slow", "wait"), step("b", "device", "battery")), listener)
        }
        runCurrent()
        job.cancelAndJoin()

        val report = listener.finished
        assertEquals(PlanState.CANCELLED, report?.state)
        assertEquals(listOf(StepState.CANCELLED, StepState.CANCELLED), report?.outcomes?.map { it.state })
        // der zweite Schritt wurde nie gestartet
        assertTrue(env.device.calls.isEmpty())
        assertNull(report?.outcomes?.last()?.startedAt)
    }
}
