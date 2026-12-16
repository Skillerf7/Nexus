package com.nexus.browser

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Passiver Dienst: reagiert nicht selbst auf Ereignisse, sondern stellt der Recherche
 * ([AccessibilityBrowserDriver]) auf Anfrage Zugriff auf das Fenster von Brave bereit.
 */
class NexusAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityBridge.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit
}

object AccessibilityBridge {
    @Volatile
    private var service: NexusAccessibilityService? = null

    val isConnected: Boolean get() = service != null

    internal fun attach(s: NexusAccessibilityService) { service = s }

    internal fun detach(s: NexusAccessibilityService) {
        if (service === s) service = null
    }

    /** Wurzel des aktiven Fensters – nur, wenn es wirklich Brave gehört. */
    internal fun braveRoot(): AccessibilityNodeInfo? {
        val root = service?.rootInActiveWindow ?: return null
        return if (root.packageName?.toString() == BraveLauncher.BRAVE_PACKAGE) root else null
    }

    internal fun back(): Boolean = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
}

class AccessibilityBrowserDriver : BrowserDriver {

    override val isConnected: Boolean get() = AccessibilityBridge.isConnected

    override fun visibleTexts(): List<String> {
        val root = AccessibilityBridge.braveRoot() ?: return emptyList()
        val out = LinkedHashSet<String>()
        walk(root, 0, intArrayOf(0)) { node ->
            if (node.isVisibleToUser && !node.isPassword && !isBrowserChrome(node)) {
                labelOf(node)?.takeIf { !ResultRelevance.looksLikeBrowserUi(it) }?.let { out.add(it) }
            }
            false
        }
        return out.toList()
    }

    override fun currentUrl(): String? {
        val root = AccessibilityBridge.braveRoot() ?: return null
        return root.findAccessibilityNodeInfosByViewId("${BraveLauncher.BRAVE_PACKAGE}:id/url_bar")
            .firstOrNull()?.text?.toString()?.takeIf { it.isNotBlank() }
    }

    override fun resultCandidates(): List<String> {
        val root = AccessibilityBridge.braveRoot() ?: return emptyList()
        val out = LinkedHashSet<String>()
        walk(root, 0, intArrayOf(0)) { node ->
            val id = node.viewIdResourceName.orEmpty()
            if (node.isVisibleToUser && node.isClickable && !node.isPassword && !isBrowserChrome(node) &&
                !id.contains("toolbar") && !id.contains("url_bar")
            ) {
                labelOf(node)?.takeIf { it.length >= MIN_TITLE_LENGTH && !ResultRelevance.looksLikeBrowserUi(it) }?.let { out.add(it) }
            }
            false
        }
        return out.toList()
    }

    override fun clickByTitle(title: String): Boolean {
        val root = AccessibilityBridge.braveRoot() ?: return false
        // 1. exakter Treffer, 2. Treffer über den Anfang des Titels (Seite kann sich zwischen Lesen und Klicken leicht ändern)
        if (clickMatching(root) { it == title }) return true
        val prefix = title.take(40)
        return prefix.length >= 15 && clickMatching(root) { it.startsWith(prefix) }
    }

    /**
     * Klickt den ersten sichtbaren Treffer, der sich wirklich anklicken lässt. Ein nicht klickbarer Treffer
     * (z. B. ein Textknoten mit gleichem Label) beendet die Suche nicht – vorher brach sie dort ab und meldete „nicht klickbar“.
     */
    private fun clickMatching(root: AccessibilityNodeInfo, matches: (String) -> Boolean): Boolean {
        var clicked = false
        walk(root, 0, intArrayOf(0)) { node ->
            val label = if (!node.isPassword && node.isVisibleToUser && !isBrowserChrome(node)) labelOf(node) else null
            if (label != null && matches(label)) {
                var target: AccessibilityNodeInfo? = node
                var hops = 0
                while (target != null && hops <= 6) {
                    if (target.isClickable && target.isEnabled && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        clicked = true
                        break
                    }
                    target = target.parent
                    hops++
                }
            }
            clicked
        }
        return clicked
    }

    override fun goBack(): Boolean = AccessibilityBridge.back()

    /** Native Brave-Oberfläche (Ids wie „com.brave.browser:id/…“); Webinhalt hat in der Regel keine solche Id. */
    private fun isBrowserChrome(node: AccessibilityNodeInfo): Boolean =
        node.viewIdResourceName?.startsWith("${BraveLauncher.BRAVE_PACKAGE}:id/") == true

    private fun labelOf(node: AccessibilityNodeInfo): String? =
        (node.text?.toString() ?: node.contentDescription?.toString())?.trim()?.takeIf { it.isNotEmpty() }

    /** Tiefensuche mit Obergrenze; [visit] liefert true, um die Suche zu beenden. */
    private fun walk(node: AccessibilityNodeInfo, depth: Int, counter: IntArray, visit: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (counter[0]++ > MAX_NODES || depth > MAX_DEPTH) return false
        if (visit(node)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (walk(child, depth + 1, counter, visit)) return true
        }
        return false
    }

    private companion object {
        const val MAX_NODES = 1500
        const val MAX_DEPTH = 40
        const val MIN_TITLE_LENGTH = 20
    }
}
