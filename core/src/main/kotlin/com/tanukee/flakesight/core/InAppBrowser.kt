package com.tanukee.flakesight.core

import java.net.URI

/**
 * Which links open inside the app, in a Custom Tab closed with its close button,
 * rather than leaving it: web pages do (a resort's website, a webcam's official
 * page, the bulletin, the credits), so the user comes back to the screen they
 * were on. Port of `InAppBrowser`.
 *
 * YouTube stays outside: its app plays a live stream better and with the user's
 * account. Bluesky does too, for the same reason: writing to the developer
 * takes the user's account. Other schemes (`mailto:`, Maps, Settings) are not web pages and go
 * to their app.
 */
object InAppBrowser {
    private val outsideHosts = listOf("youtube.com", "youtu.be", "bsky.app")

    fun opens(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return outsideHosts.none { host == it || host.endsWith(".$it") }
    }
}
