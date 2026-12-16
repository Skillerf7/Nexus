package com.nexus.intelligence.tools
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.nexus.intelligence.agent.*
import java.text.SimpleDateFormat
import java.util.*

class CalendarTool(private val context: Context) : Tool {
    override val id = "calendar"
    override val displayName = "Kalender"
    override val actions = listOf(
        ToolActionSpec("today","Heute", emptyList(), ActionRisk.READ),
        ToolActionSpec("search","Suchen", listOf(ParamSpec("query","Text",true)), ActionRisk.READ),
        ToolActionSpec("create","Termin vorbereiten", listOf(ParamSpec("title","Titel",true), ParamSpec("begin","yyyy-MM-dd HH:mm",true), ParamSpec("end","Ende",false)), ActionRisk.WRITE),
        ToolActionSpec("conflicts","Konflikte", emptyList(), ActionRisk.READ)
    )
    override suspend fun execute(call: ToolCall): ToolResult {
        return try {
        when (call.action) {
            "today" -> {
                val events = query(dayBounds(0).first, dayBounds(0).second, null)
                if (events.isEmpty()) ToolResult.Success("Heute keine Termine.")
                else ToolResult.Success(events.joinToString("\n") { format(it) }, mapOf("count" to events.size.toString()))
            }
            "search" -> {
                val q = call.params["query"].orEmpty()
                if (q.isBlank()) ToolResult.Failure(FailureKind.INVALID_PARAMS, "query fehlt")
                else {
                    val events = query(dayBounds(-7).first, dayBounds(30).second, q)
                    if (events.isEmpty()) ToolResult.Success("Keine Treffer.") else ToolResult.Success(events.take(20).joinToString("\n") { format(it) })
                }
            }
            "create" -> {
                val title = call.params["title"].orEmpty().trim()
                val begin = parse(call.params["begin"].orEmpty()) ?: return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Start ungültig")
                val end = parse(call.params["end"].orEmpty()) ?: (begin + 3600000)
                if (title.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Titel fehlt")
                val intent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, title)
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) == null) ToolResult.Failure(FailureKind.UNAVAILABLE, "Keine Kalender-App")
                else { context.startActivity(intent); ToolResult.Success("Kalender-App geöffnet für „$title“.") }
            }
            "conflicts" -> {
                val events = query(dayBounds(0).first, dayBounds(0).second, null).sortedBy { it.begin }
                val conflicts = mutableListOf<String>()
                for (i in 0 until events.size - 1) if (events[i].end > events[i + 1].begin) conflicts.add("„${events[i].title}“ / „${events[i + 1].title}“")
                if (conflicts.isEmpty()) ToolResult.Success("Keine Überschneidungen heute.") else ToolResult.Success(conflicts.joinToString("\n"))
            }
            else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
        }
    } catch (e: SecurityException) {
        ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Kalenderzugriff fehlt.", permission = "android.permission.READ_CALENDAR")
    }
    }
    private data class Ev(val title: String, val begin: Long, val end: Long, val allDay: Boolean)
    private fun query(start: Long, end: Long, q: String?): List<Ev> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start); ContentUris.appendId(it, end)
        }.build()
        val out = ArrayList<Ev>()
        val sel = if (q != null) "${CalendarContract.Instances.TITLE} LIKE ?" else null
        val args = if (q != null) arrayOf("%$q%") else null
        context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY), sel, args, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            val t = c.getColumnIndex(CalendarContract.Instances.TITLE)
            val b = c.getColumnIndex(CalendarContract.Instances.BEGIN)
            val e = c.getColumnIndex(CalendarContract.Instances.END)
            val a = c.getColumnIndex(CalendarContract.Instances.ALL_DAY)
            while (c.moveToNext()) out.add(Ev(c.getString(t) ?: "?", c.getLong(b), c.getLong(e), c.getInt(a) == 1))
        }
        return out
    }
    private fun format(e: Ev): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.GERMAN)
        return if (e.allDay) "• ${e.title} (ganztägig)" else "• ${fmt.format(Date(e.begin))}–${fmt.format(Date(e.end))} ${e.title}"
    }
    private fun dayBounds(offset: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance(TimeZone.getDefault())
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, offset)
        val s = cal.timeInMillis; cal.add(Calendar.DAY_OF_YEAR, 1); return s to cal.timeInMillis
    }
    private fun parse(raw: String): Long? = try { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getDefault() }.parse(raw)?.time } catch (_: Exception) { null }
}
