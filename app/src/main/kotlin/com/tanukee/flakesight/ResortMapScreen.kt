package com.tanukee.flakesight

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.tanukee.flakesight.core.mapRadius
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.tanukee.flakesight.core.Coordinate
import com.tanukee.flakesight.core.ForecastService
import com.tanukee.flakesight.core.nearest
import androidx.compose.material3.RadioButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import com.tanukee.flakesight.core.WeatherCondition
import com.tanukee.flakesight.core.CurrentWeather
import com.tanukee.flakesight.core.SnowDepthReport
import com.tanukee.flakesight.core.SnowMapLayer
import com.tanukee.flakesight.core.onHomeContinent
import com.tanukee.flakesight.core.Resort
import com.tanukee.flakesight.core.SnowBand
import com.tanukee.flakesight.core.SnowTotals
import java.util.Locale
import kotlin.math.cos

/**
 * Every resort as a pin. Selecting one shows a card to open the resort or get
 * driving directions in Google Maps. Port of `ResortMapView`.
 *
 * The snow layer, off by default and switched from the top bar, turns each pin
 * into the snow coming over the forecast days, or fallen over the last days,
 * coloured on one scale (`SnowBand`) explained by the legend at the top. Until
 * the totals are in, or when they cannot be loaded, the pins stay plain.
 *
 * Once the user is located, the map opens framed on them and the nearest
 * resorts rather than on the whole catalogue.
 *
 * The 3D button of the top bar swaps the flat map for the relief
 * ([ReliefMap]), on the same view and with the same pins. It is a second
 * Google SDK, billed by opening beyond a monthly free cap, so the map always
 * opens flat and the relief only when asked for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResortMapScreen(
    resorts: List<Resort>,
    /** Loaded by the list for every row; `null` until then. */
    snowTotals: SnowTotals?,
    snowTotalsFailed: Boolean,
    /** What "View Resort" does: show the resort over the map, or beside the list. */
    onOpenResort: (Resort) -> Unit,
    onBack: (() -> Unit)?,
    userLocation: Coordinate? = null,
    /** Asks for location access if needed, then locates. */
    onRequestLocation: () -> Unit = {},
    /** The avalanche bulletins' snow depths, for the Snow Depth layer and the card. */
    snowDepthReport: SnowDepthReport? = null,
) {
    // Asks for location access so the map can show the user's position.
    LaunchedEffect(Unit) { onRequestLocation() }
    // Remembered between launches under the iOS keys.
    val settings = LocalContext.current.let { remember { it.getSharedPreferences("settings", Context.MODE_PRIVATE) } }
    var showsSnow by remember { mutableStateOf(settings.getBoolean("mapShowsSnow", false)) }
    // The layer under the iOS key `mapSnowKind`, whose two totals keep the values stored before (iOS #99, #108).
    var layer by remember { mutableStateOf(SnowMapLayer.fromRawValue(settings.getString("mapSnowKind", null)) ?: SnowMapLayer.FORECAST) }
    var selectedResortID by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedResort = resorts.firstOrNull { it.id == selectedResortID }
    var showsRelief by rememberSaveable { mutableStateOf(false) }
    val view = rememberFlatMapView(resorts)
    val snow = if (showsSnow) snowTotals else null
    val activeLayer = if (showsSnow) layer else null
    val chooseLayer: (SnowMapLayer?) -> Unit = { choice ->
        showsSnow = choice != null
        settings.edit().putBoolean("mapShowsSnow", choice != null).apply()
        if (choice != null) {
            layer = choice
            settings.edit().putString("mapSnowKind", choice.rawValue).apply()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.map)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    ReliefButton(showsRelief) { showsRelief = !showsRelief }
                    LayerMenu(activeLayer, chooseLayer)
                },
            )
        },
    ) { padding ->
        // The map keeps its Google logo and controls clear of the legend and the card.
        var legendHeight by remember { mutableStateOf(0.dp) }
        var cardHeight by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current
        val contentPadding = PaddingValues(
            top = if (showsSnow) legendHeight else 0.dp,
            bottom = if (selectedResort != null) cardHeight else 0.dp,
        )
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (showsRelief) {
                val isDark = isSystemInDarkTheme()
                val locale = LocalConfiguration.current.locales[0]
                ReliefMap(
                    pins = resorts.map { resort ->
                        val pin = pinContent(resort, activeLayer, snow, snowDepthReport, locale)
                        ReliefPin(
                            resort,
                            color = pin?.band?.color(isDark),
                            inkColor = pin?.band?.inkColor(isDark),
                            figure = pin?.symbol ?: pin?.figure,
                        )
                    },
                    selectedResort = selectedResort,
                    onSelect = { selectedResortID = it },
                    view = view,
                    userLocation = userLocation,
                    // Out of the panels' way rather than under them: Google's logo and credits must stay in sight.
                    modifier = Modifier.padding(contentPadding),
                )
            } else {
                SnowMap(
                    resorts,
                    snow,
                    activeLayer,
                    snowDepthReport,
                    selectedResortID,
                    onSelect = { selectedResortID = it },
                    view = view,
                    userLocation = userLocation,
                    contentPadding = contentPadding,
                )
            }
            if (showsSnow) {
                SnowLegend(
                    layer,
                    state = when {
                        layer == SnowMapLayer.DEPTH -> if (snowDepthReport != null) LegendState.READY else LegendState.UNAVAILABLE
                        snowTotals != null -> LegendState.READY
                        snowTotalsFailed -> LegendState.UNAVAILABLE
                        else -> LegendState.LOADING
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                        .onSizeChanged { legendHeight = with(density) { it.height.toDp() } },
                )
            }
            if (selectedResort != null) {
                ResortMapCard(
                    selectedResort,
                    snow,
                    activeLayer,
                    snowDepthReport,
                    onOpen = onOpenResort,
                    onClose = { selectedResortID = null },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .onSizeChanged { cardHeight = with(density) { it.height.toDp() } },
                )
            }
        }
    }
}

/** Where the flat map looks, kept while the relief replaces it. */
internal class FlatMapView(
    /** The resorts of the user's continent. */
    val bounds: LatLngBounds,
    val camera: CameraPositionState,
    isFramed: MutableState<Boolean>,
    isPositionedByUser: MutableState<Boolean>,
) {
    /** The map was fitted to its first framing. */
    var isFramed by isFramed

    /** The user moved the map, which stays where they left it. */
    var isPositionedByUser by isPositionedByUser
}

@Composable
private fun rememberFlatMapView(resorts: List<Resort>): FlatMapView {
    // Before the user is located, the resorts of their continent: framing them all would show an ocean (iOS #136).
    val regionCode = LocalConfiguration.current.locales[0].country.ifEmpty { null }
    val bounds = remember(resorts, regionCode) {
        LatLngBounds.builder().apply {
            resorts.onHomeContinent(regionCode).forEach { include(LatLng(it.latitude, it.longitude)) }
        }.build()
    }
    // Centred on the catalogue straight away, then fitted to it, or to the user and the
    // nearest resorts, once the map knows its size; the camera then stays where the user leaves it.
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(bounds.center, 5f) }
    val isFramed = rememberSaveable { mutableStateOf(false) }
    val isPositionedByUser = rememberSaveable { mutableStateOf(false) }
    return remember(bounds, camera) { FlatMapView(bounds, camera, isFramed, isPositionedByUser) }
}

/** Swaps the flat map and the relief, naming the one it leads to as on iOS. */
@Composable
private fun ReliefButton(showsRelief: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (showsRelief) R.string.map_show_flat else R.string.map_show_relief)
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Text(if (showsRelief) "2D" else "3D", fontWeight = FontWeight.SemiBold, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun SnowMap(
    resorts: List<Resort>,
    snow: SnowTotals?,
    layer: SnowMapLayer?,
    snowDepthReport: SnowDepthReport?,
    selectedResortID: String?,
    onSelect: (String?) -> Unit,
    view: FlatMapView,
    userLocation: Coordinate?,
    contentPadding: PaddingValues,
) {
    val cameraPositionState = view.camera
    var isMapLoaded by remember { mutableStateOf(false) }
    val framingPadding = with(LocalDensity.current) { 48.dp.roundToPx() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(cameraPositionState.isMoving) {
        if (cameraPositionState.isMoving && cameraPositionState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            view.isPositionedByUser = true
        }
    }
    // Located after opening: move there unless the user already moved the map.
    LaunchedEffect(userLocation, isMapLoaded) {
        if (userLocation != null && isMapLoaded && !view.isPositionedByUser) {
            framing(resorts, userLocation)?.let { cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(it, framingPadding)) }
        }
    }
    val isDark = isSystemInDarkTheme()
    val locale = LocalConfiguration.current.locales[0]
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState,
        // The blue dot and its button, once located (which means access was granted).
        properties = MapProperties(isMyLocationEnabled = userLocation != null),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false),
        contentPadding = contentPadding,
        onMapClick = { onSelect(null) },
        // My Location centres on the user, wide enough to show the resorts around
        // (iOS #208), instead of the street zoom of the default button.
        onMyLocationButtonClick = {
            userLocation?.let { user ->
                myLocationBounds(resorts, user)?.let {
                    view.isPositionedByUser = true
                    scope.launch { cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(it, framingPadding)) }
                }
            }
            userLocation != null
        },
        onMapLoaded = {
            if (!view.isFramed) {
                val start = userLocation?.let { framing(resorts, it) } ?: view.bounds
                cameraPositionState.move(CameraUpdateFactory.newLatLngBounds(start, framingPadding))
                view.isFramed = true
            }
            isMapLoaded = true
        },
    ) {
        resorts.forEach { resort ->
            key(resort.id) {
                val state = rememberUpdatedMarkerState(LatLng(resort.latitude, resort.longitude))
                val isSelected = resort.id == selectedResortID
                val onClick: (com.google.android.gms.maps.model.Marker) -> Boolean = {
                    onSelect(resort.id)
                    true
                }
                val pin = pinContent(resort, layer, snow, snowDepthReport, locale)
                if (pin != null) {
                    MarkerComposable(
                        pin, isSelected, isDark,
                        state = state,
                        contentDescription = listOfNotNull(resort.name, pin.description).joinToString(", "),
                        anchor = Offset(0.5f, 0.5f),
                        zIndex = if (isSelected) 1f else 0f,
                        onClick = onClick,
                    ) { SnowPin(pin, isSelected, isDark) }
                } else {
                    Marker(state = state, title = resort.name, contentDescription = resort.name, zIndex = if (isSelected) 1f else 0f, onClick = onClick)
                }
            }
        }
    }
}

/**
 * What My Location shows: the user in the middle, [mapRadius] each way, or the
 * user and the 5 nearest resorts when the closest is too far for a radius.
 */
private fun myLocationBounds(resorts: List<Resort>, user: Coordinate): LatLngBounds? {
    val radius = resorts.mapRadius(user) ?: return framing(resorts, user, count = 5)
    val latitudeReach = radius / METRES_PER_DEGREE_OF_LATITUDE
    val longitudeReach = latitudeReach / cos(Math.toRadians(user.latitude))
    return LatLngBounds(
        LatLng(user.latitude - latitudeReach, user.longitude - longitudeReach),
        LatLng(user.latitude + latitudeReach, user.longitude + longitudeReach),
    )
}

/** The user and the [count] nearest resorts, at least [MINIMUM_SPAN_METRES] across. */
private fun framing(resorts: List<Resort>, user: Coordinate, count: Int = 15): LatLngBounds? {
    val nearest = resorts.nearest(count, user)
    if (nearest.isEmpty()) return null
    val halfSpan = MINIMUM_SPAN_METRES / 2 / METRES_PER_DEGREE_OF_LATITUDE
    return LatLngBounds.builder().apply {
        nearest.forEach { include(LatLng(it.latitude, it.longitude)) }
        include(LatLng(user.latitude - halfSpan, user.longitude - halfSpan / cos(Math.toRadians(user.latitude))))
        include(LatLng(user.latitude + halfSpan, user.longitude + halfSpan / cos(Math.toRadians(user.latitude))))
    }.build()
}

private const val MINIMUM_SPAN_METRES = 5_000.0
private const val METRES_PER_DEGREE_OF_LATITUDE = 111_320.0

/**
 * A resort's snow total on the map: the figure on its step's colour, or a grey
 * dot when under a centimetre, ringed in white to stand off the map.
 */
@Composable
private fun SnowPin(pin: PinContent, isSelected: Boolean, isDark: Boolean) {
    val shape = RoundedCornerShape(50)
    // Room for the shadow and the larger selected pin inside the bitmap.
    Box(Modifier.padding(4.dp)) {
        Box(
            Modifier.scale(if (isSelected) 1.25f else 1f)
                .shadow(2.dp, shape)
                .background(pin.band?.color(isDark) ?: MaterialTheme.colorScheme.surface, shape)
                .border(2.dp, Color.White, shape),
        ) {
            when {
                pin.symbol != null -> Text(pin.symbol, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                pin.label != null -> Text(
                    pin.label,
                    color = pin.band?.inkColor(isDark) ?: MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
                else -> Box(Modifier.size(10.dp))
            }
        }
    }
}

/** What a resort's pin shows on the active layer: a coloured figure, a grey dot, or the sky's pictogram. */
private data class PinContent(
    val band: SnowBand?,
    val label: String?,
    val symbol: String?,
    val description: String?,
    /** The label without its unit, for the relief's narrower pins. */
    val figure: String? = null,
)

/** `null` when the layer has nothing for the resort, which keeps a plain pin. */
@Composable
private fun pinContent(resort: Resort, layer: SnowMapLayer?, snow: SnowTotals?, report: SnowDepthReport?, locale: Locale): PinContent? {
    when (layer) {
        null -> return null
        SnowMapLayer.FORECAST, SnowMapLayer.RECENT -> {
            val kind = layer.totalsKind ?: return null
            val band = snow?.band(kind, resort.id) ?: return null
            val total = snow.centimetres(kind, resort.id)
            val label = total?.let { centimetres(it, locale) }
            val figure = total?.let { java.text.NumberFormat.getIntegerInstance(locale).format(it) }
            return PinContent(band, label, null, snowTotalSentence(snow, kind, resort.id), figure)
        }
        SnowMapLayer.DEPTH -> {
            val reading = report?.reading(resort) ?: return null
            val band = reading.mapBand ?: return null
            val figure = reading.mapDepth?.let { depth ->
                java.text.NumberFormat.getIntegerInstance(locale).format(depth.centimetres) + if (depth.isLowerBound) "+" else ""
            }
            val label = figure?.let { stringResource(R.string.depth_figure_cm, it) }
            return PinContent(band, label, null, compactSnowDepth(reading, locale), figure)
        }
        SnowMapLayer.WEATHER -> {
            val current = snow?.currentWeather(resort.id) ?: return null
            return PinContent(null, null, currentWeatherSymbol(current), stringResource(R.string.weather_now, conditionLabel(current.condition)))
        }
    }
}

/** The sky now as an emoji drawn in colour; only clear and partly cloudy skies change at night. */
internal fun currentWeatherSymbol(current: CurrentWeather): String = when {
    current.isDay -> conditionSymbol(current.condition)
    current.condition == WeatherCondition.CLEAR -> "🌙"
    current.condition == WeatherCondition.PARTLY_CLOUDY -> "☁️"
    else -> conditionSymbol(current.condition)
}

/** The layer menu of the top bar: None, the four layers, the active one ticked. */
@Composable
private fun LayerMenu(active: SnowMapLayer?, onChoose: (SnowMapLayer?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.map_layer)
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics { contentDescription = label }) {
            // The emoji ignores the tint: the snowflake while a layer is on, the map otherwise.
            Text(if (active == null) "🗺️" else "❄", style = MaterialTheme.typography.titleLarge)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf<SnowMapLayer?>(null) + SnowMapLayer.entries).forEach { choice ->
                DropdownMenuItem(
                    text = { Text(layerTitle(choice)) },
                    leadingIcon = { RadioButton(selected = choice == active, onClick = null) },
                    onClick = {
                        onChoose(choice)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun layerTitle(layer: SnowMapLayer?) = stringResource(
    when (layer) {
        null -> R.string.layer_none
        SnowMapLayer.FORECAST -> R.string.sort_snow_forecast
        SnowMapLayer.RECENT -> R.string.sort_recent_snow
        SnowMapLayer.DEPTH -> R.string.layer_snow_depth
        SnowMapLayer.WEATHER -> R.string.layer_weather_now
    },
)

private enum class LegendState { LOADING, READY, UNAVAILABLE }

/**
 * The snow layer's panel: which total the pins show, the colour scale, and the
 * Open-Meteo credit every screen drawing a forecast carries.
 */
@Composable
private fun SnowLegend(
    layer: SnowMapLayer,
    state: LegendState,
    modifier: Modifier = Modifier,
) {
    MapPanel(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(layerTitle(layer), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            val captionColor = MaterialTheme.colorScheme.onSurfaceVariant
            val caption = MaterialTheme.typography.bodySmall
            when (state) {
                LegendState.LOADING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.loading_snow_totals), style = caption, color = captionColor)
                }
                LegendState.UNAVAILABLE -> Text(
                    "⚠ " + stringResource(
                        when (layer) {
                            SnowMapLayer.DEPTH -> R.string.snow_depth_unavailable
                            SnowMapLayer.WEATHER -> R.string.weather_unavailable
                            else -> R.string.snow_totals_unavailable
                        },
                    ),
                    style = caption,
                    color = captionColor,
                )
                LegendState.READY -> {
                    Text(
                        when (layer) {
                            SnowMapLayer.RECENT -> stringResource(R.string.period_last_days, SnowTotals.Kind.RECENT.dayCount)
                            SnowMapLayer.FORECAST -> stringResource(R.string.period_next_days, SnowTotals.Kind.FORECAST.dayCount)
                            SnowMapLayer.DEPTH -> stringResource(R.string.legend_off_piste)
                            SnowMapLayer.WEATHER -> stringResource(R.string.legend_right_now)
                        },
                        style = caption,
                        color = captionColor,
                    )
                    layer.scale?.let { Scale(it) }
                    val uriHandler = LocalUriHandler.current
                    if (layer == SnowMapLayer.DEPTH) {
                        TextButton(onClick = { uriHandler.openUri(SnowDepthReport.ATTRIBUTION_URL) }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.snow_depth_by_meteo_france), style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        TextButton(onClick = { uriHandler.openUri(ForecastService.ATTRIBUTION_URL) }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.weather_data_by_open_meteo), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

/** One column per step, sharing the width, the unit once at the end. */
@Composable
private fun Scale(scale: SnowBand.Scale) {
    val isDark = isSystemInDarkTheme()
    val legend = stringResource(R.string.legend)
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.semantics { contentDescription = legend },
    ) {
        SnowBand.entries.forEach { band ->
            val title = band.title(scale)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = title },
            ) {
                Box(Modifier.fillMaxWidth().height(8.dp).background(band.color(isDark), RoundedCornerShape(50)))
                Text(band.shortTitle(scale), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        Text(
            "cm",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
private fun ResortMapCard(
    resort: Resort,
    snow: SnowTotals?,
    layer: SnowMapLayer?,
    snowDepthReport: SnowDepthReport?,
    onOpen: (Resort) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MapPanel(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(resort.name, style = MaterialTheme.typography.titleMedium)
                    val webcams = if (resort.webcams.isEmpty()) {
                        // "Valais · Switzerland" rather than "0 webcams" (iOS #136).
                        countryName(resort, LocalConfiguration.current.locales[0])
                    } else {
                        pluralStringResource(R.plurals.webcam_count, resort.webcams.size, resort.webcams.size)
                    }
                    Text("${resort.region} · $webcams", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val locale = LocalConfiguration.current.locales[0]
                    if (layer == SnowMapLayer.DEPTH) {
                        snowDepthReport?.reading(resort)?.let { reading ->
                            val spoken = spokenSnowDepth(reading, locale)
                            Text(
                                compactSnowDepth(reading, locale),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = spoken },
                            )
                        }
                    } else if (layer == SnowMapLayer.WEATHER) {
                        snow?.currentWeather(resort.id)?.let { current ->
                            Text(
                                currentWeatherSymbol(current) + " " + stringResource(R.string.weather_now, conditionLabel(current.condition)),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    } else if (snow != null) {
                        val forecast = snowTotalSentence(snow, SnowTotals.Kind.FORECAST, resort.id)
                        val recent = snowTotalSentence(snow, SnowTotals.Kind.RECENT, resort.id)
                        if (forecast != null && recent != null) {
                            Column(Modifier.padding(top = 4.dp)) {
                                Text("🌨 $forecast", style = MaterialTheme.typography.bodySmall)
                                Text("❄ $recent", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpen(resort) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.view_resort) + " ›", maxLines = 1)
                }
                val uriHandler = LocalUriHandler.current
                OutlinedButton(onClick = { uriHandler.openUri(directionsURL(resort)) }, modifier = Modifier.weight(1f)) {
                    Text("🚗 " + stringResource(R.string.directions), maxLines = 1)
                }
            }
        }
    }
}

/** Full width on a phone; on a wide window, a card rather than a banner. */
@Composable
private fun MapPanel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.padding(12.dp).widthIn(max = MAP_PANEL_MAX_WIDTH),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
    ) { Box(Modifier.padding(12.dp)) { content() } }
}

private val MAP_PANEL_MAX_WIDTH: Dp = 500.dp

/** Google Maps driving directions to the car park, or the resort centre (`Resort.drivingDestination`). */
internal fun directionsURL(resort: Resort): String {
    val (latitude, longitude) = resort.drivingDestination
    return "https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude&travelmode=driving"
}

/** "12 cm expected in the next 5 days", "No snow in the last 7 days", or `null` when the resort was not fetched. */
@Composable
private fun snowTotalSentence(snow: SnowTotals, kind: SnowTotals.Kind, resortID: String): String? {
    if (snow.amount(kind, resortID) == null) return null
    val locale: Locale = LocalConfiguration.current.locales[0]
    val cm = snow.centimetres(kind, resortID)
    return when {
        cm != null -> snowSentence(kind, centimetres(cm, locale))
        kind == SnowTotals.Kind.RECENT -> stringResource(R.string.no_snow_last_days, kind.dayCount)
        else -> stringResource(R.string.no_snow_next_days, kind.dayCount)
    }
}

// The scale's colours and wording. Port of `SnowBand+Color`: one blue ramp,
// light to deep, turned round in dark mode so the deepest snow stays the most visible.

private fun SnowBand.color(isDark: Boolean): Color = Color(
    when (this) {
        SnowBand.NONE -> 0xFF8E8E93
        SnowBand.LIGHT -> if (isDark) 0xFF1C5CAB else 0xFF6DA7EC
        SnowBand.MODERATE -> if (isDark) 0xFF3987E5 else 0xFF256ABF
        SnowBand.HEAVY -> if (isDark) 0xFF86B6EF else 0xFF184F95
        SnowBand.DEEP -> if (isDark) 0xFFCDE2FB else 0xFF0D366B
    },
)

/** White on the darker steps, dark ink on the paler ones. */
private fun SnowBand.inkColor(isDark: Boolean): Color {
    val white = when (this) {
        SnowBand.NONE -> true
        SnowBand.LIGHT -> isDark
        SnowBand.MODERATE, SnowBand.HEAVY, SnowBand.DEEP -> !isDark
    }
    return if (white) Color.White else Color(0xFF0F1724)
}

/** "0", "1-9", "10-29", "30-49", "50+" (or "0", "1-49" ... "200+" for the depth) under the legend's colours. */
private fun SnowBand.shortTitle(scale: SnowBand.Scale): String {
    val upper = upperBound(scale)
    return when {
        this == SnowBand.NONE -> "0"
        upper == null -> "${lowerBound(scale)}+"
        else -> "${lowerBound(scale)}-$upper"
    }
}

/** "Under 1 cm", "1 to 9 cm", "50 cm or more": read by TalkBack for each step. */
@Composable
private fun SnowBand.title(scale: SnowBand.Scale): String = when (val upper = upperBound(scale)) {
    null -> stringResource(R.string.snow_band_over, lowerBound(scale))
    else -> if (this == SnowBand.NONE) {
        stringResource(R.string.snow_band_under, SnowBand.LIGHT.lowerBound(scale))
    } else {
        stringResource(R.string.snow_band_range, lowerBound(scale), upper)
    }
}
