package com.tanukee.flakesight

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.Resort
import com.tanukee.flakesight.core.SkiAreaNeighbours
import com.tanukee.flakesight.core.SnapshotFreshness
import com.tanukee.flakesight.core.SnapshotSize
import com.tanukee.flakesight.core.Webcam
import com.tanukee.flakesight.core.featuring

/**
 * At the bottom of a resort's screen, the other resorts of its ski area
 * (decision D33): one thumbnail each, in a row that scrolls sideways, to see
 * what the other side of the area looks like. Touching the image opens the
 * webcam, touching the resort's name opens its screen. Each thumbnail loads
 * when it comes into view. Port of `SkiAreaSection`.
 */
@Composable
internal fun SkiAreaSection(
    neighbours: SkiAreaNeighbours,
    /** The webcam the user put at the top of each resort's screen, by resort ID. */
    featuredWebcamIDs: Map<String, String>,
    onOpenResort: (Resort) -> Unit,
    onOpenWebcam: (Resort, Webcam) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        Text(
            stringResource(R.string.ski_area, neighbours.area.name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 16.dp)) {
            // The webcam that stands for a neighbour: its featured one, otherwise its first.
            val cards = neighbours.resorts.mapNotNull { resort ->
                resort.webcams.featuring(featuredWebcamIDs[resort.id]).firstOrNull()?.let { resort to it }
            }
            items(cards, key = { it.second.id }) { (resort, webcam) ->
                NeighbourCard(resort, webcam, onOpenResort, onOpenWebcam)
            }
        }
    }
}

/** A neighbour's thumbnail, its name and the image's capture time. */
@Composable
private fun NeighbourCard(resort: Resort, webcam: Webcam, onOpenResort: (Resort) -> Unit, onOpenWebcam: (Resort, Webcam) -> Unit) {
    var state by remember(webcam.id) { mutableStateOf(ImageState()) }
    LaunchedEffect(webcam.id) { loadImage(webcam, resort, SnapshotSize.THUMBNAIL) { state = it(state) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(220.dp)) {
        val description = "${webcam.name}, ${resort.name}"
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(220.dp)
                .height(124.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onOpenWebcam(resort, webcam) }
                .semantics { contentDescription = description },
        ) {
            val image = state.image
            when {
                image != null -> Image(image.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                state.error != null -> Text("⚠️")
                else -> CircularProgressIndicator()
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clickable { onOpenResort(resort) },
        ) {
            Text(resort.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.snapshot?.let { FreshnessLabel(SnapshotFreshness.of(it), resort) }
    }
}
