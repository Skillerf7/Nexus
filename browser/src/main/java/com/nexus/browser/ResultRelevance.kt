package com.nexus.browser

/**
 * Geplante Suche: aus der Nutzerfrage abgeleitete Suchanfrage plus Themenbegriffe, an denen später
 * geprüft wird, ob eine gelesene Seite überhaupt zur Frage passt. Reine Kotlin-Logik (ohne Android-Abhängigkeit).
 */
data class PlannedQuery(
    val original: String,
    val searchQuery: String,
    val topicTerms: Set<String>,
    val isPolitics: Boolean
)

object QueryPlanner {

    private val STOP_WORDS = setOf(
        "was", "wie", "wer", "wo", "wann", "warum", "wieso", "ist", "sind", "war", "wird", "werden", "hat", "haben",
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "und", "oder", "mit", "von",
        "zu", "zum", "zur", "in", "im", "auf", "an", "am", "für", "über", "um", "es", "los", "mir", "mich", "bitte",
        "recherchiere", "recherchier", "suche", "such", "suchen", "finde", "sag", "sage", "erzähl", "gibt", "gerade",
        "nach", "im", "internet", "web", "mal", "noch", "so", "ich", "du", "kannst", "könntest", "zum", "thema"
    )

    /** Wörter, die nur Aktualität ausdrücken – sie gehören in die Suchanfrage, nicht in die Themenprüfung. */
    private val RECENCY_WORDS = setOf(
        "aktuell", "aktuelle", "aktuellen", "aktuelles", "neu", "neue", "neuesten", "neueste", "heute", "news",
        "nachrichten", "entwicklungen", "entwicklung", "momentan", "derzeit", "gerade", "neuigkeiten"
    )

    val POLITICS_TERMS = setOf(
        "politik", "politisch", "politische", "regierung", "bundesregierung", "bundestag", "kanzler", "kanzlerin",
        "minister", "ministerin", "ministerium", "koalition", "opposition", "partei", "parteien", "wahl", "wahlen",
        "abgeordnete", "cdu", "csu", "spd", "grüne", "afd", "fdp", "linke", "bsw", "bundesrat", "landtag", "gesetz"
    )

    private val REGIONS = listOf("deutschland", "österreich", "schweiz", "europa", "eu", "usa", "ukraine", "russland", "china")

    fun tokenize(text: String): List<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }

    /**
     * @param recencyHint z. B. „Dezember 2026“; wird nur bei Aktualitätsbezug an die Suchanfrage gehängt.
     */
    fun plan(question: String, recencyHint: String? = null): PlannedQuery {
        val tokens = tokenize(question)
        val wantsRecent = tokens.any { it in RECENCY_WORDS }
        val content = tokens.filter { it !in STOP_WORDS && it !in RECENCY_WORDS }.distinct()
        val politics = tokens.any { it.startsWith("politi") || it in POLITICS_TERMS }

        val search = buildString {
            if (politics) {
                append("aktuelle Nachrichten Politik ")
                append(REGIONS.firstOrNull { it in tokens }?.replaceFirstChar { it.uppercase() } ?: "Deutschland")
            } else {
                if (wantsRecent) append("aktuell ")
                append(content.joinToString(" ").ifBlank { question.trim() })
            }
            if (wantsRecent && !recencyHint.isNullOrBlank()) append(' ').append(recencyHint)
        }.trim()

        val terms: Set<String> = if (politics) POLITICS_TERMS else content.toSet()
        return PlannedQuery(question, search, terms, politics)
    }
}

object ResultRelevance {

    /** Bezeichnungen der Browser-Oberfläche (Brave Rewards, Shields, Banner …) – nie Rechercheinhalt. */
    private val UI_MARKERS = listOf(
        "brave rewards", "brave shields", "schutzschilder", "brave news", "brave vpn", "brave talk", "brave wallet",
        "brave leo", "als standardbrowser", "set as default browser", "cookie-einstellungen", "cookie settings",
        "alle cookies akzeptieren", "accept all cookies", "nur notwendige cookies", "werbung ansehen",
        "datenschutz und sicherheit", "privacy and security", "neuen tab", "new tab", "inkognito"
    )
    private val UI_EXACT = setOf("einstellungen", "settings", "menü", "menu", "lesezeichen", "verlauf", "downloads", "tabs", "teilen")

    fun looksLikeBrowserUi(label: String): Boolean {
        val l = label.trim().lowercase()
        return l in UI_EXACT || UI_MARKERS.any { it in l }
    }

    fun isInternalUrl(url: String?): Boolean {
        if (url == null) return false
        val u = url.trim().lowercase()
        return u.startsWith("brave://") || u.startsWith("chrome://") || u.startsWith("about:") ||
            Regex("^(https?://)?([a-z0-9-]+\\.)*brave\\.com/(rewards|shields|privacy|settings)").containsMatchIn(u) ||
            u.contains("search.brave.com/settings")
    }

    /** true, solange die Adresse noch die Suchmaschine selbst ist – dann wurde kein Ergebnis geöffnet. */
    fun isSearchEngineUrl(url: String?): Boolean =
        url != null && url.trim().lowercase().removePrefix("https://").removePrefix("http://").startsWith("search.brave.com")

    /** Anzahl verschiedener Themenbegriffe, die in [text] vorkommen (Präfixvergleich auf 5 Zeichen für Wortformen). */
    fun hits(planned: PlannedQuery, text: String): Int {
        if (planned.topicTerms.isEmpty()) return 0
        val tokens = QueryPlanner.tokenize(text).toHashSet()
        return planned.topicTerms.count { term ->
            if (term.length < 5) term in tokens else tokens.any { it.startsWith(term.take(5)) }
        }
    }

    fun requiredHits(planned: PlannedQuery): Int =
        if (planned.isPolitics) 2 else maxOf(1, (planned.topicTerms.size + 1) / 2)

    /** Reihenfolge-Hilfe für Kandidatentitel (kein Ausschlusskriterium: Schlagzeilen nennen das Thema oft nicht wörtlich). */
    fun titleScore(planned: PlannedQuery, title: String): Int = hits(planned, title)

    /** Seite gilt nur dann als Quelle, wenn sie genug Text hat, kein Browser-UI ist und zum Thema passt. */
    fun isRelevantContent(planned: PlannedQuery, title: String, texts: List<String>): Boolean {
        val body = texts.filterNot { looksLikeBrowserUi(it) }.joinToString(" ")
        if (body.length < MIN_BODY_CHARS) return false
        return hits(planned, "$title $body") >= requiredHits(planned)
    }

    const val MIN_BODY_CHARS = 80
}
