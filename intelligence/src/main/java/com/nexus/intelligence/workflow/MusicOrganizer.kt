package com.nexus.intelligence.workflow
object MusicOrganizer {
    data class Track(val id: String, val title: String, val artist: String, val genreHint: String? = null, val durationMs: Long = 0)
    private val GENRE = mapOf(
        "rap" to listOf("rap", "hip-hop", "hip hop", "trap"),
        "techno" to listOf("techno", "rave", "hard techno"),
        "house" to listOf("house", "deep house"),
        "rock" to listOf("rock", "metal", "punk"),
        "classical" to listOf("classic", "klassik", "orchestra")
    )
    fun detectGenre(t: Track): String {
        val blob = "${t.genreHint.orEmpty()} ${t.title} ${t.artist}".lowercase()
        for ((g, keys) in GENRE) if (keys.any { it in blob }) return g
        return "unknown"
    }
    fun dedupe(tracks: List<Track>): List<Track> {
        val seen = HashSet<String>()
        return tracks.filter { seen.add("${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}") }
    }
    fun filterByGenre(tracks: List<Track>, genre: String): List<Track> {
        val g = genre.lowercase()
        return tracks.filter { detectGenre(it) == g || g in "${it.title} ${it.artist}".lowercase() }
    }
    fun groupByGenre(tracks: List<Track>): Map<String, List<Track>> = tracks.groupBy { detectGenre(it) }
}
