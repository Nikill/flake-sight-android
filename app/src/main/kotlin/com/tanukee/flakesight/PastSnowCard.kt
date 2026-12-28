package com.tanukee.flakesight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.ForecastLevel
import com.tanukee.flakesight.core.PastSnowfall
import com.tanukee.flakesight.core.Resort
import com.tanukee.flakesight.core.ResortForecast
import com.tanukee.flakesight.core.SnowDepthHistoryService
import com.tanukee.flakesight.core.SnowDepthTrend
import com.tanukee.flakesight.core.SnowfallPeriod
import android.icu.text.DateFormat
import android.icu.util.TimeZone
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** The bulletins' history by massif, kept until the day changes in French time. */
internal val snowDepthHistoryService = SnowDepthHistoryService()

/**
 * The snow fallen over the last 7 days, 30 days or the season so far, in a tinted
 * card, and over the two longer periods the model's snow on the ground. The longer
 * periods cost a request covering months, so it is sent only when one is picked,
 * then kept until midnight. Port of the recent snow card of `AdvancedForecastView`
 * (iOS #103, #147).
 */
@Composable
internal fun PastSnowCard(forecast: ResortForecast, resort: Resort) {
    val now = Instant.now()
    val periods = remember(resort.id) { SnowfallPeriod.available(now, resort.timeZone) }
    var periodName by rememberSaveable(resort.id) { mutableStateOf(SnowfallPeriod.LAST_WEEK.name) }
    val period = SnowfallPeriod.valueOf(periodName)
    var past by remember(resort.id) { mutableStateOf(forecastService.cachedPastSnowfall(resort)) }
    var isLoading by remember(resort.id) { mutableStateOf(false) }
    var hasFailed by remember(resort.id) { mutableStateOf(false) }
    // The bulletins' depth over the period when the resort has a massif (iOS #122), Open-Meteo's estimate otherwise.
    val massif = resort.avalancheMassif
    var history by remember(resort.id) { mutableStateOf(massif?.let(snowDepthHistoryService::cachedHistory)) }
    LaunchedEffect(resort.id, period) {
        if (period == SnowfallPeriod.LAST_WEEK || massif == null || history != null) return@LaunchedEffect
        try {
            history = snowDepthHistoryService.history(massif)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Without the file, the model's curve stays.
        }
    }
    LaunchedEffect(resort.id, period) {
        if (period == SnowfallPeriod.LAST_WEEK || past != null) return@LaunchedEffect
        isLoading = true
        hasFailed = false
        try {
            past = forecastService.pastSnowfall(resort)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            hasFailed = true
        } finally {
            isLoading = false
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SnowBlue.copy(alpha = 0.12f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            periods.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice == period,
                    onClick = { periodName = choice.name },
                    shape = SegmentedButtonDefaults.itemShape(index, periods.size),
                    icon = {},
                ) { Text(periodTitle(choice)) }
            }
        }
        val sentence = when (period) {
            SnowfallPeriod.LAST_WEEK -> recentSnowSentence(forecast)
            SnowfallPeriod.LAST_MONTH, SnowfallPeriod.SEASON -> past?.totals(period, now, resort.timeZone)?.let {
                pastSnowSentence(it, if (period == SnowfallPeriod.LAST_MONTH) SnowfallPeriod.LAST_MONTH_DAYS else null)
            }
        }
        when {
            sentence != null -> Text("❄️  $sentence", style = MaterialTheme.typography.bodyMedium)
            isLoading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            hasFailed -> Text(stringResource(R.string.past_snow_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val shown = past
        val trend = SnowDepthTrend.make(period, resort, history, now)
        if (trend != null) {
            SnowDepthTrendChart(trend, period)
        } else if (period != SnowfallPeriod.LAST_WEEK && shown != null && shown.hasDepths(period, now, resort.timeZone)) {
            PastSnowDepthChart(shown, period, resort, now)
        }
    }
}

@Composable
private fun periodTitle(period: SnowfallPeriod) = stringResource(
    when (period) {
        SnowfallPeriod.LAST_WEEK -> R.string.period_7_days
        SnowfallPeriod.LAST_MONTH -> R.string.period_30_days
        SnowfallPeriod.SEASON -> R.string.period_season
    },
)

/**
 * "About 115 cm on the ground at the summit yesterday, +30 cm in the last 30 days.",
 * from [PastSnowfall.depthSummary].
 */
@Composable
private fun pastDepthSentence(past: PastSnowfall, period: SnowfallPeriod, resort: Resort, now: Instant): String? {
    val summary = past.depthSummary(period, now, resort.timeZone) ?: return null
    val locale = LocalConfiguration.current.locales[0]
    val place = placePhrase(summary.level)
    return when (summary) {
        is PastSnowfall.DepthSummary.LittleOrNone -> stringResource(R.string.past_depth_little, place)
        is PastSnowfall.DepthSummary.Steady -> stringResource(R.string.past_depth_steady, centimetres(summary.centimetres, locale), place)
        is PastSnowfall.DepthSummary.Changed -> {
            val amount = centimetres(summary.centimetres, locale)
            // Japanese ends the sentence with a verb: "85 cm増えました", "減りました" (iOS #192).
            val size = centimetres(kotlin.math.abs(summary.change), locale)
            val signed = stringResource(if (summary.change > 0) R.string.snow_depth_rise else R.string.snow_depth_fall, size)
            if (period == SnowfallPeriod.SEASON) {
                stringResource(R.string.past_depth_change_season, amount, place, signed)
            } else {
                stringResource(R.string.past_depth_change_days, amount, place, signed, SnowfallPeriod.LAST_MONTH_DAYS)
            }
        }
    }
}

/**
 * The model's snow on the ground each day of the period, one line per level
 * (summit and village), drawn in Compose. Open-Meteo's figure, not a measurement:
 * the footnote says so. Port of `PastSnowDepthChart`.
 */
@Composable
private fun PastSnowDepthChart(past: PastSnowfall, period: SnowfallPeriod, resort: Resort, now: Instant) {
    val series = past.levels.mapNotNull { level ->
        val points = past.depths(period, level, now, resort.timeZone)
        if (points.size >= PastSnowfall.MINIMUM_DEPTH_POINTS) level.level to points.map { it.date to it.centimetres } else null
    }
    val title = stringResource(R.string.past_depth_title)
    val sentence = pastDepthSentence(past, period, resort, now)
    DepthChart(
        series = series,
        period = period,
        title = title,
        subtitle = sentence,
        spoken = listOfNotNull(title, sentence).joinToString(". "),
        footer = { Text(stringResource(R.string.past_depth_model_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}

/**
 * The bulletins' snow on the ground at the summit and in the village over the
 * period, each level's last and highest day under it ("105 cm on 15 Jan · highest
 * 150 cm on 10 Dec"), and whose figures they are, as the licence asks. Port of
 * `SnowDepthTrendChart` (iOS #122).
 */
@Composable
private fun SnowDepthTrendChart(trend: SnowDepthTrend, period: SnowfallPeriod) {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val title = stringResource(R.string.past_depth_title)
    val source = stringResource(R.string.snow_depth_trend_source, shortDay(trend.lastDay, locale))
    val summaries = trend.levels.mapNotNull { level -> trendSummary(level, locale)?.let { level.level to it } }
    val spoken = summaries.map { (level, summary) -> stringResource(R.string.snow_depth_trend_spoken, levelName(level, locale), summary) }
    DepthChart(
        series = trend.levels.map { level -> level.level to level.points.map { it.date to it.centimetres.toDouble() } },
        period = period,
        title = title,
        subtitle = source,
        spoken = (listOf(title, source) + spoken).joinToString(" "),
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                summaries.forEachIndexed { index, (_, summary) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(DepthColors[index % DepthColors.size]))
                        Text(summary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
    )
}

/** "105 cm on 15 Jan · highest 150 cm on 10 Dec", or "90 cm on 14 Jan, the highest". */
@Composable
private fun trendSummary(level: SnowDepthTrend.Level, locale: Locale): String? {
    val latest = level.latest ?: return null
    val maximum = level.maximum ?: return null
    val now = centimetres(latest.centimetres, locale)
    val day = shortDay(latest.date, locale)
    return if (level.endsAtItsHighest) {
        stringResource(R.string.snow_depth_trend_highest, now, day)
    } else {
        stringResource(R.string.snow_depth_trend_summary, now, day, centimetres(maximum.centimetres, locale), shortDay(maximum.date, locale))
    }
}

/** "15 Jan", "15 janv.", "1月15日". */
private fun shortDay(date: LocalDate, locale: Locale): String =
    DateFormat.getInstanceForSkeleton("dMMM", locale).apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(java.util.Date.from(date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()))

/** The summit in the snow blue, the village lighter. */
private val DepthColors = listOf(SnowBlue, SnowBlue.copy(alpha = 0.5f))

/**
 * Snow on the ground each day of the period, one line per level (summit and
 * village), each from the ground, drawn in Compose.
 */
@Composable
private fun DepthChart(
    series: List<Pair<ForecastLevel, List<Pair<LocalDate, Double>>>>,
    period: SnowfallPeriod,
    title: String,
    subtitle: String?,
    spoken: String,
    footer: @Composable () -> Unit,
) {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val first = series.minOf { (_, points) -> points.first().first }
    val last = series.maxOf { (_, points) -> points.last().first }
    val dayCount = max(1L, ChronoUnit.DAYS.between(first, last)).toFloat()
    val highest = series.maxOf { (_, points) -> points.maxOf { it.second } }
    // Round steps on the axis: 25, 50, 100 cm.
    val step = when {
        highest <= 100 -> 25.0
        highest <= 250 -> 50.0
        else -> 100.0
    }
    val top = max(step, ceil(highest / step) * step)
    val colors = DepthColors
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
    // A tick a week over a month, a tick a month over the season.
    val axisFormat = DateTimeFormatter.ofPattern(if (period == SnowfallPeriod.SEASON) "LLL" else "d MMM", locale)
    val ticks = generateSequence(first) { if (period == SnowfallPeriod.SEASON) it.plusMonths(1).withDayOfMonth(1) else it.plusWeeks(1) }
        .takeWhile { it <= last }.toList()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            series.forEachIndexed { index, (level, _) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors[index % colors.size]))
                    Text(levelName(level, locale), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Row(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
            Column(verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End, modifier = Modifier.height(170.dp).padding(end = 6.dp)) {
                Text(centimetres(top.toInt(), locale), style = MaterialTheme.typography.labelSmall)
                Text(centimetres((top / 2).toInt(), locale), style = MaterialTheme.typography.labelSmall)
                Text(centimetres(0, locale), style = MaterialTheme.typography.labelSmall)
            }
            Column(Modifier.weight(1f)) {
                Canvas(Modifier.fillMaxWidth().height(170.dp)) {
                    for (fraction in listOf(0f, 0.5f, 1f)) {
                        val y = size.height * fraction
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }
                    for (tick in ticks) {
                        val x = size.width * ChronoUnit.DAYS.between(first, tick) / dayCount
                        drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                    }
                    series.forEachIndexed { index, (_, points) ->
                        val color = colors[index % colors.size]
                        val line = Path()
                        points.forEachIndexed { pointIndex, (date, depth) ->
                            val x = size.width * ChronoUnit.DAYS.between(first, date) / dayCount
                            val y = size.height * (1 - (depth / top).toFloat())
                            if (pointIndex == 0) line.moveTo(x, y) else line.lineTo(x, y)
                        }
                        // Each level from the ground, not stacked on the one below.
                        val area = Path().apply {
                            addPath(line)
                            val lastX = size.width * ChronoUnit.DAYS.between(first, points.last().first) / dayCount
                            val firstX = size.width * ChronoUnit.DAYS.between(first, points.first().first) / dayCount
                            lineTo(lastX, size.height)
                            lineTo(firstX, size.height)
                            close()
                        }
                        drawPath(area, color.copy(alpha = 0.18f))
                        drawPath(line, color, style = Stroke(width = 2.dp.toPx()))
                    }
                }
                Box(Modifier.fillMaxWidth().height(16.dp)) {
                    ticks.forEach { tick ->
                        val fraction = ChronoUnit.DAYS.between(first, tick) / dayCount
                        Text(
                            tick.format(axisFormat),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(fraction.coerceIn(0f, 0.85f)).wrapStart(),
                        )
                    }
                }
            }
        }
        footer()
    }
}

/** Places a label so that it starts where its box ends: the box's width is the tick's position. */
private fun Modifier.wrapStart(): Modifier = layout { measurable, constraints ->
    val offset = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    layout(offset, placeable.height) { placeable.place(offset, 0) }
}

/** "Summit, 2,700 m", "Village, 1,650 m". */
@Composable
private fun levelName(level: ForecastLevel, locale: Locale): String = when (level) {
    is ForecastLevel.Summit -> stringResource(R.string.level_summit, metres(level.altitude, locale))
    is ForecastLevel.Village -> stringResource(R.string.level_village, metres(level.altitude, locale))
    ForecastLevel.ResortCentre -> stringResource(R.string.level_resort)
}
