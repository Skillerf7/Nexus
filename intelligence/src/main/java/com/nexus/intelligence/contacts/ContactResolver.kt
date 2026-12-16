package com.nexus.intelligence.contacts

data class ContactMatch(
    val id: String,
    val displayName: String,
    val phoneNumbers: List<PhoneEntry>,
    val emails: List<String> = emptyList()
) {
    data class PhoneEntry(val number: String, val label: String? = null)
}

sealed class ContactResolution {
    data class Unique(val match: ContactMatch) : ContactResolution()
    data class Ambiguous(val matches: List<ContactMatch>, val query: String) : ContactResolution()
    data class NotFound(val query: String) : ContactResolution()
    data class NeedPhoneChoice(val match: ContactMatch) : ContactResolution()
}

object ContactResolver {
    fun resolve(query: String, contacts: List<ContactMatch>): ContactResolution {
        val q = query.trim()
        if (q.isEmpty()) return ContactResolution.NotFound(q)
        val lower = q.lowercase()
        fun pick(m: ContactMatch): ContactResolution {
            val nums = m.phoneNumbers.map { it.number.trim() }.filter { it.isNotEmpty() }.distinct()
            return when {
                nums.isEmpty() -> ContactResolution.NotFound(m.displayName)
                nums.size == 1 -> ContactResolution.Unique(m.copy(phoneNumbers = listOf(m.phoneNumbers.first { it.number.trim() == nums.first() })))
                else -> ContactResolution.NeedPhoneChoice(m)
            }
        }
        val exact = contacts.filter { it.displayName.equals(q, ignoreCase = true) }
        if (exact.size == 1) return pick(exact.first())
        if (exact.size > 1) return ContactResolution.Ambiguous(exact, q)
        val contains = contacts.filter {
            val n = it.displayName.lowercase()
            n.contains(lower) || n.split(" ", "-", ".").any { p -> p == lower }
        }.distinctBy { it.id }
        if (contains.isEmpty()) return ContactResolution.NotFound(q)
        if (contains.size == 1) return pick(contains.first())
        return ContactResolution.Ambiguous(contains, q)
    }

    /** E.164-ähnlich, behält führendes + und Ziffern. */
    fun normalizePhone(raw: String): String {
        val cleaned = raw.filter { it.isDigit() || it == '+' }
        return if (cleaned.startsWith("00")) "+" + cleaned.drop(2) else cleaned
    }
}
