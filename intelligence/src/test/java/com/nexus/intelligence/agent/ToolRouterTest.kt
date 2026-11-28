package com.nexus.intelligence.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ToolRouterTest {

    private fun failure(result: ToolResult): ToolResult.Failure {
        assertTrue("erwartet Failure, war $result", result is ToolResult.Failure)
        return result as ToolResult.Failure
    }

    @Test fun unknown_tool_is_rejected_as_unavailable() = runTest {
        val router = ToolRouter(TestEnv().registry)
        val result = router.route(ToolCall("ghost", "x"))
        assertTrue(result is RouteResult.Rejected)
        assertEquals(FailureKind.UNAVAILABLE, (result as RouteResult.Rejected).failure.kind)
    }

    @Test fun unknown_action_is_rejected() = runTest {
        val result = ToolRouter(TestEnv().registry).route(ToolCall("device", "fly"))
        assertEquals(FailureKind.UNAVAILABLE, (result as RouteResult.Rejected).failure.kind)
    }

    @Test fun missing_required_param_is_rejected() = runTest {
        val env = TestEnv()
        val result = ToolRouter(env.registry).route(ToolCall("notes", "create"))
        assertEquals(FailureKind.INVALID_PARAMS, (result as RouteResult.Rejected).failure.kind)
        assertTrue(env.notes.calls.isEmpty())
    }

    @Test fun unknown_param_is_rejected() = runTest {
        val result = ToolRouter(TestEnv().registry).route(ToolCall("device", "battery", mapOf("x" to "1")))
        assertEquals(FailureKind.INVALID_PARAMS, (result as RouteResult.Rejected).failure.kind)
    }

    @Test fun valid_call_is_routed_and_executed() = runTest {
        val env = TestEnv()
        val result = ToolRouter(env.registry).dispatch(ToolCall("device", "battery"))
        assertEquals(ToolResult.Success("OK device.battery"), result)
        assertEquals(1, env.device.calls.size)
    }

    @Test fun tool_exception_becomes_execution_error() = runTest {
        val env = TestEnv(deviceHandler = { throw IllegalStateException("kaputt") })
        val f = failure(ToolRouter(env.registry).dispatch(ToolCall("device", "battery")))
        assertEquals(FailureKind.EXECUTION_ERROR, f.kind)
        assertTrue(f.message.contains("kaputt"))
    }

    @Test fun security_exception_becomes_permission_missing() = runTest {
        val env = TestEnv(deviceHandler = { throw SecurityException("ACCESS_FINE_LOCATION") })
        val f = failure(ToolRouter(env.registry).dispatch(ToolCall("device", "battery")))
        assertEquals(FailureKind.PERMISSION_MISSING, f.kind)
        assertEquals("ACCESS_FINE_LOCATION", f.permission)
    }

    @Test fun cancellation_is_not_swallowed() = runTest {
        val env = TestEnv(deviceHandler = { throw CancellationException("abgebrochen") })
        try {
            ToolRouter(env.registry).dispatch(ToolCall("device", "battery"))
            fail("CancellationException wurde verschluckt")
        } catch (e: CancellationException) {
            // erwartet
        }
    }

    @Test fun tool_failure_result_is_passed_through_unchanged() = runTest {
        val env = TestEnv(deviceHandler = { ToolResult.Failure(FailureKind.NOT_FOUND, "weg") })
        val f = failure(ToolRouter(env.registry).dispatch(ToolCall("device", "battery")))
        assertEquals(FailureKind.NOT_FOUND, f.kind)
        assertEquals("weg", f.message)
    }

    @Test fun registry_rejects_duplicate_tool_ids() {
        val registry = ToolRegistry(listOf(FakeTool("a", emptyList())))
        try {
            registry.register(FakeTool("a", emptyList()))
            fail("Doppelte Registrierung wurde akzeptiert")
        } catch (e: IllegalArgumentException) {
            // erwartet
        }
    }
}
