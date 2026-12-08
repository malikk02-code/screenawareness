package com.personal.awareness.service

import android.view.accessibility.AccessibilityNodeInfo
import java.net.URI

data class ParsedContext(
    val packageName: String,
    val sourceApp: String,
    val contentTitle: String,
    val channelOrDomain: String? = null,
    val isShorts: Boolean = false
) {
    /** Unique key used to determine whether the user is still viewing the same content. */
    val sessionKey: String
        get() = "$packageName|$sourceApp|$contentTitle"
}

object ContextParsers {
    const val PKG_BRAVE = "com.brave.browser"
    const val PKG_YOUTUBE = "com.google.android.youtube"

    private val SHORTS_VIEW_IDS = listOf(
        "com.google.android.youtube:id/reel_watch_fragment_root",
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/shorts_player_view",
        "com.google.android.youtube:id/reel_progress_bar",
        "com.google.android.youtube:id/reel_dyn_remix"
    )

    private val YT_PLAYER_MARKER_IDS = listOf(
        "com.google.android.youtube:id/player_view",
        "com.google.android.youtube:id/watch_player",
        "com.google.android.youtube:id/watch_while_time_bar_view",
        "com.google.android.youtube:id/next_gen_watch_layout",
        "com.google.android.youtube:id/player_fragment_container"
    )

    private val YT_TITLE_VIEW_IDS = listOf(
        "com.google.android.youtube:id/video_title",
        "com.google.android.youtube:id/player_video_title_view",
        "com.google.android.youtube:id/title"
    )

    private val YT_CHANNEL_VIEW_IDS = listOf(
        "com.google.android.youtube:id/channel_name",
        "com.google.android.youtube:id/owner_title",
        "com.google.android.youtube:id/author"
    )

    fun parse(packageName: String, rootNode: AccessibilityNodeInfo): ParsedContext? {
        return when (packageName) {
            PKG_BRAVE -> parseBrave(rootNode)
            PKG_YOUTUBE -> parseYouTube(rootNode)
            else -> null
        }
    }

    private fun parseBrave(rootNode: AccessibilityNodeInfo): ParsedContext? {
        val urlNodes = rootNode.findAccessibilityNodeInfosByViewId("com.brave.browser:id/url_bar")
        val urlNode = urlNodes.firstOrNull { !it.text.isNullOrBlank() } ?: return null

        // Skip while user is actively typing in the address bar
        if (urlNode.isFocused) return null

        val rawUrl = urlNode.text?.toString()?.trim().orEmpty()
        val sanitized = sanitizeUrl(rawUrl) ?: return null

        return ParsedContext(
            packageName = PKG_BRAVE,
            sourceApp = "Brave",
            contentTitle = sanitized.displayUrl,
            channelOrDomain = sanitized.domain,
            isShorts = false
        )
    }

    private fun parseYouTube(rootNode: AccessibilityNodeInfo): ParsedContext? {
        // 1. Check Shorts first — group all consecutive Shorts into a single session
        val isShorts = SHORTS_VIEW_IDS.any { id ->
            rootNode.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }
        }
        if (isShorts) {
            return ParsedContext(
                packageName = PKG_YOUTUBE,
                sourceApp = "YouTube Shorts",
                contentTitle = "YouTube Shorts",
                channelOrDomain = "YouTube Shorts",
                isShorts = true
            )
        }

        // 2. Check if a regular video player is active (avoid logging random home feed titles)
        val hasActivePlayer = YT_PLAYER_MARKER_IDS.any { id ->
            rootNode.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }
        }
        if (!hasActivePlayer) return null

        val title = findFirstTextByIds(rootNode, YT_TITLE_VIEW_IDS)
            ?.takeIf { it.length >= 3 && !it.equals("YouTube", ignoreCase = true) }
            ?: return null

        val channel = findFirstTextByIds(rootNode, YT_CHANNEL_VIEW_IDS)

        return ParsedContext(
            packageName = PKG_YOUTUBE,
            sourceApp = "YouTube",
            contentTitle = title.take(120),
            channelOrDomain = channel?.take(60),
            isShorts = false
        )
    }

    private fun findFirstTextByIds(
        rootNode: AccessibilityNodeInfo,
        viewIds: List<String>
    ): String? {
        for (id in viewIds) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (!node.isVisibleToUser) continue
                val text = node.text?.toString()?.trim()
                if (!text.isNullOrBlank()) {
                    return text
                }
            }
        }
        return null
    }

    internal data class SanitizedUrl(
        val domain: String,
        val displayUrl: String
    )

    internal fun sanitizeUrl(rawInput: String): SanitizedUrl? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()
        if (lower.startsWith("about:") ||
            lower.startsWith("chrome://") ||
            lower.startsWith("brave://") ||
            lower.startsWith("file://") ||
            lower.contains(" ") // Search prompt or non-URL text
        ) {
            return null
        }

        // Strip query parameters and fragments first to remove sensitive tokens/search queries
        val withoutQueryOrFragment = trimmed.substringBefore('?').substringBefore('#')
        val withScheme = if (lower.startsWith("http://") || lower.startsWith("https://")) {
            withoutQueryOrFragment
        } else {
            "https://$withoutQueryOrFragment"
        }

        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val rawHost = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        if (!rawHost.contains('.')) return null

        val rawPath = uri.path.orEmpty().trimEnd('/')
        val shortPath = if (rawPath.isNotEmpty() && rawPath != "/") {
            val segments = rawPath.split('/').filter { it.isNotBlank() }.take(2)
            if (segments.isNotEmpty()) "/${segments.joinToString("/")}" else ""
        } else {
            ""
        }

        val display = (rawHost + shortPath).take(80)
        return SanitizedUrl(domain = rawHost, displayUrl = display)
    }
}
