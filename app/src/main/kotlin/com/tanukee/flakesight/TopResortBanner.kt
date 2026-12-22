package com.tanukee.flakesight

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.TopResort
import com.tanukee.flakesight.core.WeatherCondition

/** The blue of the banner, as the iOS `.blue` heading and tint. */
private val TopResortBlue = Color(0xFF0A84FF)

/**
 * The banner over the list (iOS #160): "Top resort", the resort's name, its
 * fresh snow and sky ("+25 cm in 4 days · Sunny today") and its distance as the
 * crow flies, read by TalkBack as one sentence. Touching it opens the resort.
 */
@Composable
internal fun TopResortBanner(topResort: TopResort, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val heading = stringResource(R.string.top_resort)
    val amount = "+" + centimetres(topResort.freshSnowCentimetres, locale)
    val freshSnow = stringResource(R.string.top_resort_fresh_snow, amount, TopResort.FRESH_SNOW_DAYS)
    val sky = stringResource(
        when (topResort.condition to topResort.day) {
            WeatherCondition.PARTLY_CLOUDY to TopResort.Day.TODAY -> R.string.sunny_spells_today
            WeatherCondition.PARTLY_CLOUDY to TopResort.Day.TOMORROW -> R.string.sunny_spells_tomorrow
            else -> if (topResort.day == TopResort.Day.TODAY) R.string.sunny_today else R.string.sunny_tomorrow
        },
    )
    val distance = roadDistance(topResort.distance, locale)
    val spoken = listOf(heading, topResort.resort.name, freshSnow, sky, distance).joinToString(", ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TopResortBlue.copy(alpha = 0.12f))
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
            }
            .padding(12.dp),
    ) {
        Text(if (topResort.condition == WeatherCondition.CLEAR) "☀️" else "⛅", style = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                heading.uppercase(locale),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = TopResortBlue,
            )
            Text(topResort.resort.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "$freshSnow · $sky",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(distance, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline)
    }
}
