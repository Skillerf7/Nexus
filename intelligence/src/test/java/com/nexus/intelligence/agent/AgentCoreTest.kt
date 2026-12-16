package com.nexus.intelligence.agent

import com.nexus.localai.NoOpLocalAiEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCoreTest {

    private fun core(env: TestEnv, planner: Planner = RuleBasedPlanner(env.registry), memory: AgentMemory = InMemoryAgentMemory()) =
        AgentCore(
            recognizer = CompositeIntentRecognizer(listOf(RuleBasedIntentRecognizer())),
            planner = planner,
            engine = ExecutionEngine(ToolRouter(env.registry), clock = { 1L }),
            registry = env.registry,
            memory = memory,
            localAi = NoOpLocalAiEngine(),
            clock = { 1L }
        )

    @Test fun device_question_runs_tool_and_returns_its_message() = runTest {
        val env = TestEnv(deviceHandler = { ToolResult.Success("Akku: 80 %") })
        val response = core(env).handle("Wie voll ist der Akku?")
        assertEquals(AgentResponse.Kind.ANSWER, response.kind)
        assertEquals("Akku: 80 %", response.text)
        assertEquals(1, env.device.calls.size)
    }

    @Test fun compound_request_runs_all_tools() = runTest {
        val env = TestEnv(deviceHandler = { call -> ToolResult.Success("Ergebnis ${call.action}") })
        val response = core(env).handle("Zeig mir Akku und Speicher")
        assertEquals("Ergebnis battery\n\nErgebnis storage", response.text)
    }

    @Test fun missing_param_triggers_question_and_next_message_fills_it() = runTest {
        val env = TestEnv()
        val core = core(env)

        val question = core.handle("Neue Notiz")
        assertEquals(AgentResponse.Kind.NEEDS_INPUT, question.kind)
        assertEquals("Was soll in der Notiz stehen?", question.text)
        assertTrue(env.notes.calls.isEmpty())

        val answer = core.handle("Milch kaufen")
        assertEquals(AgentResponse.Kind.ANSWER, answer.kind)
        assertEquals(ToolCall("notes", "create", mapOf("title" to "Milch kaufen")), env.notes.calls.single())
    }

    @Test fun pending_question_can_be_cancelled() = runTest {
        val env = TestEnv()
        val core = core(env)
        core.handle("Neue Notiz")
        val cancelled = core.handle("abbrechen")
        assertEquals(AgentResponse.Kind.CANCELLED, cancelled.kind)
        // danach funktioniert eine normale Frage wieder
        assertEquals(AgentResponse.Kind.ANSWER, core.handle("Wie voll ist der Akku?").kind)
        assertTrue(env.notes.calls.isEmpty())
    }

    @Test fun new_command_replaces_pending_question() = runTest {
        val env = TestEnv()
        val core = core(env)
        core.handle("Neue Notiz")
        val response = core.handle("Wie voll ist der Akku?")
        assertEquals(AgentResponse.Kind.ANSWER, response.kind)
        assertTrue(env.notes.calls.isEmpty())
    }

    @Test fun not_understood_reports_local_ai_honestly() = runTest {
        val response = core(TestEnv()).handle("blablabla")
        assertEquals(AgentResponse.Kind.NOT_UNDERSTOOD, response.kind)
        assertTrue(response.text.contains("lokale KI ist noch nicht verfügbar"))
    }

    @Test fun unsupported_feature_is_reported() = runTest {
        val response = core(TestEnv()).handle("Wie wird das Wetter morgen?")
        assertEquals(AgentResponse.Kind.UNSUPPORTED, response.kind)
    }

    @Test fun missing_permission_is_shown_to_the_user() = runTest {
        val env = TestEnv(deviceHandler = { throw SecurityException("READ_PHONE_STATE") })
        val response = core(env).handle("Wie voll ist der Akku?")
        assertTrue(response.text.contains("Berechtigung"))
        assertEquals(PlanState.FAILED, response.report?.state)
    }

    @Test fun tool_failure_is_shown_not_hidden() = runTest {
        val env = TestEnv(deviceHandler = { ToolResult.Failure(FailureKind.EXECUTION_ERROR, "Sensor nicht lesbar") })
        val response = core(env).handle("Wie voll ist der Akku?")
        assertTrue(response.text.contains("Sensor nicht lesbar"))
    }

    @Test fun invalid_plan_from_any_planner_is_never_executed() = runTest {
        val env = TestEnv()
        // simuliert einen fehlerhaften (z. B. LLM-)Planner, der ein nicht existierendes Tool plant
        val badPlanner = object : Planner {
            override suspend fun plan(intents: List<Intent>, context: AgentContext): PlanningResult =
                PlanningResult.Planned(
                    Plan("böse", listOf(step("a", "ghost", "format_everything")), PlanOrigin.LLM)
                )
        }
        val response = core(env, planner = badPlanner).handle("Wie voll ist der Akku?")
        assertEquals(AgentResponse.Kind.ERROR, response.kind)
        assertTrue(env.device.calls.isEmpty())
    }

    @Test fun conversation_is_recorded_in_memory() = runTest {
        val memory = InMemoryAgentMemory()
        val core = core(TestEnv(), memory = memory)
        core.handle("Wie voll ist der Akku?")
        val turns = memory.context().recentTurns
        assertEquals(listOf(TurnRole.USER, TurnRole.ASSISTANT), turns.map { it.role })
    }

    @Test fun blank_input_is_rejected_without_touching_tools() = runTest {
        val env = TestEnv()
        val response = core(env).handle("   ")
        assertEquals(AgentResponse.Kind.NOT_UNDERSTOOD, response.kind)
        assertTrue(env.device.calls.isEmpty())
    }

    @Test fun memory_keeps_only_max_turns() = runTest {
        val memory = InMemoryAgentMemory(maxTurns = 2)
        repeat(3) { memory.recordTurn(ConversationTurn(TurnRole.USER, "t$it", it.toLong())) }
        assertEquals(listOf("t1", "t2"), memory.context().recentTurns.map { it.text })
    }
}
