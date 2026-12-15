package com.tanukee.flakesight

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.UriHandler
import androidx.core.net.toUri
import com.tanukee.flakesight.core.InAppBrowser

/**
 * Opens web pages in a Custom Tab over the screen they were tapped on, closed
 * with its close button, as iOS opens them in Safari's in-app view (#123).
 * YouTube, `mailto:` and other apps' links leave for their app
 * ([InAppBrowser.opens]).
 */
internal class InAppUriHandler(private val context: Context, private val toolbarColor: Int) : UriHandler {
    override fun openUri(uri: String) = openWebPage(context, uri, toolbarColor)
}

/** Opens [url] in a Custom Tab when it is a web page, else in the app that handles it. */
internal fun openWebPage(context: Context, url: String, toolbarColor: Int? = null) {
    val uri = url.toUri()
    try {
        if (InAppBrowser.opens(url)) {
            val builder = CustomTabsIntent.Builder().setShowTitle(true)
            toolbarColor?.let {
                builder.setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(it).build())
            }
            val intent = builder.build()
            if (context !is android.app.Activity) intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.launchUrl(context, uri)
        } else {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    } catch (_: ActivityNotFoundException) {
        // No browser or app for it: nothing to open.
    }
}

/** Makes every `LocalUriHandler.openUri` below go through [InAppUriHandler]. */
@Composable
internal fun InAppBrowserProvider(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val color = MaterialTheme.colorScheme.surface.toArgb()
    val handler = remember(context, color) { InAppUriHandler(context, color) }
    CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides handler, content = content)
}
