package com.nexus.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.nexus.core.result.NexusResult
import java.net.URLEncoder

/** Bevorzugter Browser: Brave (com.brave.browser). Ist er nicht installiert, wird das klar gemeldet. */
class BraveLauncher(private val context: Context) : BrowserOpener {

    override fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(BRAVE_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    override fun open(url: String): NexusResult<Unit> {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return NexusResult.error("Ich öffne nur Webadressen mit http:// oder https://.")
        }
        if (!isInstalled()) return NexusResult.error(NOT_INSTALLED, code = "BRAVE_MISSING")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(BRAVE_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            NexusResult.success(Unit)
        } catch (e: ActivityNotFoundException) {
            NexusResult.error("Brave konnte nicht geöffnet werden.", e)
        } catch (e: SecurityException) {
            NexusResult.error("Android hat das Öffnen von Brave blockiert (${e.message}).", e)
        }
    }

    override fun searchUrl(query: String): String =
        "https://search.brave.com/search?q=" + URLEncoder.encode(query, "UTF-8")

    companion object {
        const val BRAVE_PACKAGE = BrowserConstants.BRAVE_PACKAGE
        const val NOT_INSTALLED = BrowserConstants.NOT_INSTALLED
    }
}
