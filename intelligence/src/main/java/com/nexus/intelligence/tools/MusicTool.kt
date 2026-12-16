package com.nexus.intelligence.tools
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import com.nexus.intelligence.agent.*
import com.nexus.intelligence.music.SecretPlayerContract
import com.nexus.intelligence.workflow.MusicOrganizer

class MusicTool(private val context: Context) : Tool {
    override val id = "music"
    override val displayName = "Musik"
    override val actions = listOf(
        ToolActionSpec("library", "Lokale Bibliothek (MediaStore)", emptyList(), ActionRisk.READ),
        ToolActionSpec("organize", "Genre/Duplikate analysieren", emptyList(), ActionRisk.READ),
        ToolActionSpec("filter", "Nach Genre filtern", listOf(ParamSpec("genre", "Genre", true)), ActionRisk.READ),
        ToolActionSpec("play", "Titel abspielen (System/Player)", listOf(ParamSpec("query", "Titel/Künstler", true)), ActionRisk.WRITE),
        ToolActionSpec("secret_player_status", "Secret-Player-Vertrag", emptyList(), ActionRisk.READ)
    )
    override suspend fun execute(call: ToolCall): ToolResult = when (call.action) {
        "library" -> library()
        "organize" -> organize()
        "filter" -> filter(call.params["genre"].orEmpty())
        "play" -> play(call.params["query"].orEmpty())
        "secret_player_status" -> ToolResult.Success(
            if (SecretPlayerContract.isConfigured())
                "Secret Player Package: ${SecretPlayerContract.PACKAGE_NAME}"
            else
                "Secret Player nicht konfiguriert (docs/SECRET_PLAYER.md). MediaStore und System-Intents aktiv."
        )
        else -> ToolResult.Failure(FailureKind.UNAVAILABLE, "Unbekannt")
    }

    private fun loadTracks(limit: Int = 200): List<MusicOrganizer.Track> {
        val out = ArrayList<MusicOrganizer.Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION
        )
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
            "${MediaStore.Audio.Media.IS_MUSIC}!=0", null,
            "${MediaStore.Audio.Media.TITLE} ASC"
        )?.use { c ->
            val idIx = c.getColumnIndex(MediaStore.Audio.Media._ID)
            val tIx = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val aIx = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val dIx = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            while (c.moveToNext() && out.size < limit) {
                out.add(MusicOrganizer.Track(
                    id = c.getLong(idIx).toString(),
                    title = c.getString(tIx) ?: "?",
                    artist = c.getString(aIx) ?: "?",
                    durationMs = c.getLong(dIx)
                ))
            }
        }
        return out
    }

    private fun library(): ToolResult {
        return try {
            val tracks = loadTracks()
            if (tracks.isEmpty()) ToolResult.Success("Keine lokalen Musiktitel gefunden (Speicherberechtigung?).")
            else ToolResult.Success("${tracks.size} Titel (Auszug):\n" + tracks.take(20).joinToString("\n") { "• ${it.artist} – ${it.title}" }, mapOf("count" to tracks.size.toString()))
        } catch (e: SecurityException) {
            ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Medienzugriff fehlt.", permission = "android.permission.READ_MEDIA_AUDIO")
        }
    }

    private fun organize(): ToolResult = try {
        val tracks = MusicOrganizer.dedupe(loadTracks())
        val groups = MusicOrganizer.groupByGenre(tracks)
        val lines = groups.entries.sortedByDescending { it.value.size }.joinToString("\n") { (g, list) -> "• $g: ${list.size}" }
        ToolResult.Success("Analyse (${tracks.size} nach Dedup):\n$lines")
    } catch (e: SecurityException) {
        ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Medienzugriff fehlt.", permission = "android.permission.READ_MEDIA_AUDIO")
    }

    private fun filter(genre: String): ToolResult {
        if (genre.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Genre fehlt")
        return try {
            val filtered = MusicOrganizer.filterByGenre(loadTracks(), genre)
            if (filtered.isEmpty()) ToolResult.Success("Keine Treffer für „$genre“.")
            else ToolResult.Success(filtered.take(25).joinToString("\n") { "• ${it.artist} – ${it.title}" })
        } catch (e: SecurityException) {
            ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Medienzugriff fehlt.", permission = "android.permission.READ_MEDIA_AUDIO")
        }
    }

    private fun play(query: String): ToolResult {
        if (query.isBlank()) return ToolResult.Failure(FailureKind.INVALID_PARAMS, "Suchtext fehlt")
        return try {
            val match = loadTracks().firstOrNull {
                query.lowercase() in it.title.lowercase() || query.lowercase() in it.artist.lowercase()
            } ?: return ToolResult.Failure(FailureKind.NOT_FOUND, "Kein Titel zu „$query“")
            val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, match.id)
            if (SecretPlayerContract.isConfigured()) {
                val i = Intent(SecretPlayerContract.ACTION_PLAY).setPackage(SecretPlayerContract.PACKAGE_NAME)
                    .putExtra(SecretPlayerContract.EXTRA_TRACK_URI, uri.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (i.resolveActivity(context.packageManager) != null) {
                    context.startActivity(i)
                    return ToolResult.Success("Secret Player: ${match.artist} – ${match.title}")
                }
            }
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) {
                ToolResult.Failure(FailureKind.UNAVAILABLE, "Kein Player für Audio.")
            } else {
                context.startActivity(intent)
                ToolResult.Success("Wiedergabe gestartet: ${match.artist} – ${match.title}")
            }
        } catch (e: SecurityException) {
            ToolResult.Failure(FailureKind.PERMISSION_MISSING, "Medienzugriff fehlt.", permission = "android.permission.READ_MEDIA_AUDIO")
        }
    }
}
