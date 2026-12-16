package com.nexus.intelligence.agent

/** Tool-Attrappe für Tests. Zeichnet alle Aufrufe auf. Das ist KEINE echte Modulanbindung. */
class FakeTool(
    override val id: String,
    override val actions: List<ToolActionSpec>,
    private val handler: suspend (ToolCall) -> ToolResult = { call ->
        ToolResult.Success("OK ${call.tool}.${call.action}")
    }
) : Tool {
    override val displayName: String = id
    val calls = ArrayList<ToolCall>()

    override suspend fun execute(call: ToolCall): ToolResult {
        calls.add(call)
        return handler(call)
    }
}

fun spec(
    name: String,
    vararg required: Pair<String, String>,
    optional: List<String> = emptyList(),
    risk: ActionRisk = ActionRisk.READ
): ToolActionSpec = ToolActionSpec(
    name = name,
    description = "Beschreibung $name",
    params = required.map { ParamSpec(it.first, it.first, question = it.second) } +
        optional.map { ParamSpec(it, it, required = false) },
    risk = risk
)

/** Registry mit denselben Tool-/Aktionsnamen wie die echten Tools, aber Fake-Verhalten. */
class TestEnv(
    deviceHandler: suspend (ToolCall) -> ToolResult = { call -> ToolResult.Success("OK ${call.tool}.${call.action}") }
) {
    val device = FakeTool(
        "device",
        listOf(spec("battery"), spec("memory"), spec("storage"), spec("info")),
        deviceHandler
    )
    val notes = FakeTool(
        "notes",
        listOf(
            spec("list"),
            spec("create", "title" to "Was soll in der Notiz stehen?", optional = listOf("content"), risk = ActionRisk.WRITE),
            spec("search", "query" to "Wonach soll ich in den Notizen suchen?")
        )
    )
    val projects = FakeTool(
        "projects",
        listOf(
            spec("list"),
            spec("create", "name" to "Wie soll das Projekt heißen?", risk = ActionRisk.WRITE),
            spec("open_tasks"),
            spec(
                "add_task",
                "title" to "Wie soll die Aufgabe heißen?",
                "project" to "Zu welchem Projekt soll die Aufgabe gehören?",
                risk = ActionRisk.WRITE
            )
        )
    )
    val agent = FakeTool("agent", listOf(spec("help")))
    val registry = ToolRegistry(listOf(device, notes, projects, agent))
}

fun intent(name: String, vararg params: Pair<String, String>) = Intent(name, params.toMap())

fun planOf(vararg steps: PlanStep) = Plan(goal = "test", steps = steps.toList())

fun step(id: String, tool: String, action: String, params: Map<String, String> = emptyMap(), dependsOn: List<String> = emptyList()) =
    PlanStep(id, "Schritt $id", ToolCall(tool, action, params), dependsOn)

/** Zeichnet Listener-Ereignisse auf. */
class RecordingListener : ExecutionListener {
    val events = ArrayList<String>()
    var finished: ExecutionReport? = null

    override suspend fun onPlanStarted(plan: Plan) { events.add("plan-start") }
    override suspend fun onStepStarted(step: PlanStep) { events.add("start:${step.id}") }
    override suspend fun onStepFinished(outcome: StepOutcome) { events.add("end:${outcome.step.id}:${outcome.state}") }
    override suspend fun onPlanFinished(report: ExecutionReport) {
        events.add("plan-end:${report.state}")
        finished = report
    }
}
