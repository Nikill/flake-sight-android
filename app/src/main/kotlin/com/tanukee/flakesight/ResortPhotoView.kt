package com.tanukee.flakesight

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.Resort
import com.tanukee.flakesight.core.ResortPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI

/**
 * The top of the screen of a resort without a webcam: its Wikimedia Commons
 * photo across the width under the clear bar, fading into the page, with the
 * resort's name over it and "Photo: author, licence" under it. A tap on the
 * credit offers the file's page and the licence (decision D28, iOS #136).
 */
@Composable
internal fun ResortPhotoHero(resort: Resort, photo: ResortPhoto, modifier: Modifier = Modifier) {
    var image by remember(photo.imageURL) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.imageURL) { image = loadResortPhoto(photo.imageURL) }
    val page = MaterialTheme.colorScheme.background
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(300.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.BottomStart) {
            image?.let {
                // The resort's name below says what the photo shows.
                Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.3f to Color.Transparent, 0.5f to Color.Transparent, 1f to page),
                ),
            )
            Text(
                resort.name,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(16.dp).semantics { heading() },
            )
        }
        PhotoCredit(photo, Modifier.padding(horizontal = 16.dp))
    }
}

/** "Photo: Jane Doe, CC BY-SA 4.0", whose menu opens the file page and the licence. */
@Composable
private fun PhotoCredit(photo: ResortPhoto, modifier: Modifier) {
    val uriHandler = LocalUriHandler.current
    var isShowingMenu by remember { mutableStateOf(false) }
    Box(modifier) {
        Text(
            stringResource(R.string.resort_photo_credit, photo.author, photo.license),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { isShowingMenu = true },
        )
        DropdownMenu(expanded = isShowingMenu, onDismissRequest = { isShowingMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.view_on_commons)) },
                onClick = {
                    isShowingMenu = false
                    uriHandler.openUri(photo.sourceURL)
                },
            )
            photo.licenseURL?.let { licence ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.view_licence)) },
                    onClick = {
                        isShowingMenu = false
                        uriHandler.openUri(licence)
                    },
                )
            }
        }
    }
}

/** Downloads and decodes a Commons thumbnail; `null` when it fails, which leaves the grey frame. */
private suspend fun loadResortPhoto(url: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 30_000
            connection.readTimeout = 30_000
            // Wikimedia asks clients to name themselves; nothing about the user.
            connection.setRequestProperty("User-Agent", "FlakeSight/1.0 (Android; https://tanukee.com/flake-sight)")
            if (connection.responseCode != 200) return@runCatching null
            val bytes = connection.inputStream.use { it.readBytes() }
            decodeBytes(bytes, maxPixelSize = 1600)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
