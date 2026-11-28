package com.nexus.intelligence.persistence

import com.nexus.database.dao.AgentTaskDao
import com.nexus.database.entity.AgentExecutionLogEntity
import com.nexus.database.entity.AgentTaskEntity
import com.nexus.database.entity.AgentTaskStepEntity
import com.nexus.intelligence.agent.ExecutionListener
import com.nexus.intelligence.agent.ExecutionReport
import com.nexus.intelligence.agent.Plan
import com.nexus.intelligence.agent.PlanStep
import com.nexus.intelligence.agent.StepOutcome
import com.nexus.intelligence.agent.ToolResult
import org.json.JSONObject

/**
 * Schreibt Aufträge, Schritte und Protokollzeilen in die Room-Tabellen (agent_tasks,
 * agent_task_steps, agent_execution_logs). Pro Auftrag eine eigene Instanz verwenden
 * (AgentCore erzeugt sie über recorderFactory).
 */
class RoomExecutionRecorder(
    private val dao: AgentTaskDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ExecutionListener {

    private var task: AgentTaskEntity? = null
    private val stepRows = HashMap<String, AgentTaskStepEntity>()

    override suspend fun onPlanStarted(plan: Plan) {
        val newTask = AgentTaskEntity(
            userInput = plan.request,
            goal = plan.goal,
            origin = plan.origin.name,
            status = STATUS_RUNNING,
            createdAt = clock()
        )
        val taskId = dao.insertTask(newTask)
        task = newTask.copy(id = taskId)

        plan.steps.forEachIndexed { index, step ->
            val row = AgentTaskStepEntity(
                taskId = taskId,
                stepKey = step.id,
                position = index,
                description = step.description,
                tool = step.call.tool,
                action = step.call.action,
                paramsJson = paramsToJson(step.call.params),
                status = "PENDING"
            )
            stepRows[step.id] = row.copy(id = dao.insertStep(row))
        }
        log("INFO", "Plan gestartet: ${plan.goal} (${plan.steps.size} Schritte, Quelle ${plan.origin})")
    }

    override suspend fun onStepStarted(step: PlanStep) {
        val row = stepRows[step.id] ?: return
        val updated = row.copy(status = "RUNNING", startedAt = clock())
        dao.updateStep(updated)
        stepRows[step.id] = updated
        log("INFO", "Schritt gestartet: ${step.description}")
    }

    override suspend fun onStepFinished(outcome: StepOutcome) {
        val row = stepRows[outcome.step.id] ?: return
        val result = outcome.result
        val updated = row.copy(
            status = outcome.state.name,
            resultMessage = when (result) {
                is ToolResult.Success -> result.message.take(MAX_TEXT)
                is ToolResult.Failure -> result.message.take(MAX_TEXT)
                null -> null
            },
            failureKind = (result as? ToolResult.Failure)?.kind?.name,
            startedAt = outcome.startedAt ?: row.startedAt,
            finishedAt = outcome.finishedAt ?: clock()
        )
        dao.updateStep(updated)
        stepRows[outcome.step.id] = updated
        val level = if (result is ToolResult.Failure) "WARN" else "INFO"
        log(level, "Schritt ${outcome.state.name}: ${outcome.step.description}")
    }

    override suspend fun onPlanFinished(report: ExecutionReport) {
        val current = task ?: return
        val updated = current.copy(status = report.state.name, finishedAt = clock())
        dao.updateTask(updated)
        task = updated
        log("INFO", "Plan beendet: ${report.state.name}")
    }

    private suspend fun log(level: String, message: String) {
        val current = task ?: return
        dao.insertLog(
            AgentExecutionLogEntity(
                taskId = current.id,
                timestamp = clock(),
                level = level,
                message = message.take(MAX_TEXT)
            )
        )
    }

    private fun paramsToJson(params: Map<String, String>): String {
        val json = JSONObject()
        for ((key, value) in params) json.put(key, value)
        return json.toString()
    }

    private companion object {
        const val STATUS_RUNNING = "RUNNING"
        const val MAX_TEXT = 500
    }
}
