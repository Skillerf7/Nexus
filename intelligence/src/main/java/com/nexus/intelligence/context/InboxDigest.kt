package com.nexus.intelligence.context

import com.nexus.database.entity.IncomingNotificationEntity
import com.nexus.intelligence.gmail.MailImportance
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Art der Quelle einer erfassten Benachrichtigung. */
enum class IncomingCategory(val label: String) {
    WHATSAPP("WhatsApp"),
    MAIL("E-Mail"),
    SMS("SMS"),
    MESSENGER("Messenger"),
    OTHER("Sonstiges");

    companion object {
        private const val OWN_PACKAGE = "com.nexus.app"

        fun of(packageName: String): IncomingCategory {
            val p = packageName.lowercase()
            return when {
                p.contains("whatsapp") -> WHATSAPP
                p == "com.google.android.gm" || p == "com.google.android.gm.lite" ||
                    p.contains("email") || p.contains("outlook") || p.contains("protonmail") || p.contains("fsck.k9") -> MAIL
                p.contains("messaging") || p.contains("mms") -> SMS
                p.contains("telegram") || p.contains("securesms") || p.contains("threema") -> MESSENGER
                else -> OTHER
            }
        }

        /** Nur Nachrichten- und Mail-Apps werden mitgeschrieben, nie NEXUS selbst. */
        fun isTracked(packageName: String): Boolean =
            packageName != OWN_PACKAGE && of(packageName) != OTHER
    }
}

/**
 * Macht aus erfassten Benachrichtigungen eine kurze, gruppierte Übersicht („Was ist neu?“).
 * Reine Funktion ohne Android-Abhängigkeit, damit sie sich testen lässt.
 */
object InboxDigest {
    const val WINDOW_MS = 24L * 60 * 60 * 1000
    private const val MAX_GROUPS = 8
    private const val MAX_TEXT = 100
    private val URGENT_WORDS = listOf(
        "dringend", "wichtig", "sofort", "asap", "urgent", "notfall", "mahnung", "kündigung", "frist"
    )

    fun isUrgent(category: IncomingCategory, title: String, text: String): Boolean {
        val blob = "$title $text".lowercase()
        if (URGENT_WORDS.any { it in blob }) return true
        if (category == IncomingCategory.MAIL) {
            val level = MailImportance.assess(title, text, "")
            return level == MailImportance.CRITICAL || level == MailImportance.IMPORTANT
        }
        return false
    }

    /** Liefert null, wenn im Zeitfenster nichts Neues eingegangen ist. */
    fun format(items: List<IncomingNotificationEntity>, now: Long, windowMs: Long = WINDOW_MS): String? {
        val fresh = items
            .filter { it.receivedAt >= now - windowMs && IncomingCategory.isTracked(it.packageName) }
            .distinctBy { Triple(it.packageName, it.title, it.textSummary) }
            .sortedByDescending { it.receivedAt }
        if (fresh.isEmpty()) return null

        val urgentCount = fresh.count { isUrgent(IncomingCategory.of(it.packageName), it.title, it.textSummary) }
        val sb = StringBuilder()
        sb.append("${fresh.size} neue Meldung${if (fresh.size == 1) "" else "en"}")
        if (urgentCount > 0) sb.append(", davon $urgentCount wichtig ❗")
        sb.append(" (letzte 24 Std.)\n")

        for (category in IncomingCategory.values()) {
            if (category == IncomingCategory.OTHER) continue
            val inCategory = fresh.filter { IncomingCategory.of(it.packageName) == category }
            if (inCategory.isEmpty()) continue
            sb.append("\n${category.label} (${inCategory.size})\n")
            val groups = inCategory.groupBy { it.title.ifBlank { "Unbekannt" } }.entries.toList()
            groups.take(MAX_GROUPS).forEach { (sender, list) ->
                val latest = list.first()
                val urgent = list.any { isUrgent(category, it.title, it.textSummary) }
                sb.append("• ")
                if (urgent) sb.append("❗ ")
                sb.append(sender)
                if (list.size > 1) sb.append(" (${list.size})")
                val text = latest.textSummary.trim()
                if (text.isNotEmpty()) {
                    sb.append(": ").append(if (text.length > MAX_TEXT) text.take(MAX_TEXT).trimEnd() + "…" else text)
                }
                sb.append(" – ").append(timeLabel(latest.receivedAt, now)).append('\n')
            }
            if (groups.size > MAX_GROUPS) sb.append("• … und ${groups.size - MAX_GROUPS} weitere\n")
        }
        return sb.toString().trim()
    }

    private fun timeLabel(timestamp: Long, now: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(timestamp))
        val a = Calendar.getInstance().apply { timeInMillis = timestamp }
        val b = Calendar.getInstance().apply { timeInMillis = now }
        val sameDay = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) time else "gestern $time"
    }
}
