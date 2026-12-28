package com.tanukee.flakesight

import android.content.Context
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.text.MeasureFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.ForecastBriefing
import com.tanukee.flakesight.core.WindSpeedUnit
import com.tanukee.flakesight.core.WindWarning
import java.util.Locale

/** The unit chosen in About, or m/s for a device in Japan and km/h elsewhere until one is picked (iOS #197). */
internal fun windSpeedUnit(context: Context): WindSpeedUnit =
    WindSpeedUnit.fromStored(settingsPreferences(context).getString(WindSpeedUnit.STORAGE_KEY, null), context.resources.configuration.locales[0])

/** Shared by every screen, so a change in About shows at once. */
private var windSpeedUnitState: MutableState<WindSpeedUnit>? = null

/** The unit chosen in About, followed as it changes. */
@Composable
internal fun rememberWindSpeedUnit(): WindSpeedUnit {
    val context = LocalContext.current
    val state = windSpeedUnitState ?: mutableStateOf(windSpeedUnit(context)).also { windSpeedUnitState = it }
    return state.value
}

/** Keeps [unit] under the iOS key and shows it everywhere. */
internal fun setWindSpeedUnit(context: Context, unit: WindSpeedUnit) {
    settingsPreferences(context).edit().putString(WindSpeedUnit.STORAGE_KEY, unit.rawValue).apply()
    windSpeedUnitState?.value = unit
}

/** A speed given in km/h, written in [unit]: "68 km/h", "19 m/s". */
internal fun windSpeedLabel(kilometresPerHour: Double, unit: WindSpeedUnit, locale: Locale): String {
    val measureUnit = when (unit) {
        WindSpeedUnit.KILOMETERS_PER_HOUR -> MeasureUnit.KILOMETER_PER_HOUR
        WindSpeedUnit.METERS_PER_SECOND -> MeasureUnit.METER_PER_SECOND
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(Measure(unit.value(kilometresPerHour), measureUnit))
}

/**
 * The wind warning (iOS #195): "Gusts up to 68 km/h today, lifts high on the
 * mountain may be disrupted", beside a wind pictogram on an orange ground, out of
 * the folding details so it is always seen.
 */
@Composable
internal fun WindWarningBanner(briefing: ForecastBriefing) {
    val warning = briefing.windWarning ?: return
    val locale = LocalConfiguration.current.locales[0]
    val speed = windSpeedLabel(warning.maxGusts, rememberWindSpeedUnit(), locale)
    val text = stringResource(
        if (warning.day == WindWarning.Day.TODAY) R.string.wind_warning_today else R.string.wind_warning_tomorrow,
        speed,
    )
    val orange = Color(0xFFFF9500)
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(orange.copy(alpha = 0.18f))
            .clearAndSetSemantics { contentDescription = text }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val tint = lerp(orange, MaterialTheme.colorScheme.onSurface, 0.45f)
        Text("💨", style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}
