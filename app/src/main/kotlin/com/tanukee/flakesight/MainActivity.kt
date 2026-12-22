package com.tanukee.flakesight

import android.net.http.HttpResponseCache
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.glance.appwidget.updateAll
import com.tanukee.flakesight.core.DeepLink
import com.tanukee.flakesight.core.neighbours
import com.tanukee.flakesight.core.skiAreaNamesByResort
import android.net.Uri
import android.provider.Settings
import com.tanukee.flakesight.core.Coordinate
import com.tanukee.flakesight.core.FavoriteResort
import com.tanukee.flakesight.core.FavoritesStore
import com.tanukee.flakesight.core.Resort
import com.tanukee.flakesight.core.ResortRepository
import com.tanukee.flakesight.core.matching
import com.tanukee.flakesight.core.ResortSortOrder
import com.tanukee.flakesight.core.SnowDepthReport
import com.tanukee.flakesight.core.SnowDepthStore
import com.tanukee.flakesight.core.SnowTotals
import com.tanukee.flakesight.core.TopResort
import com.tanukee.flakesight.core.ResortListSection
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.icu.text.NumberFormat
import androidx.compose.ui.semantics.clearAndSetSemantics
import java.util.Locale
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.CancellationException
import java.io.IOException
import com.tanukee.flakesight.core.Webcam
import java.io.File

class MainActivity : ComponentActivity() {
    /** On the device only, never sent anywhere (same privacy promise as iOS). */
    private val favoritesStore by lazy { FavoritesStore(File(filesDir, "favorites.json")) }

    /** The last avalanche bulletins' snow depths, kept for offline use. */
    private val snowDepthStore by lazy { SnowDepthStore(File(filesDir, "snow-depth.json")) }

    /**
     * The link the app was opened with, until the browser shows it: a tapped
     * widget's webcam (`skipatrol://webcam/<id>`) or a shared resort
     * (`https://tanukee.com/flake-sight/resort/<id>`).
     */
    private var deepLink by mutableStateOf<String?>(null)

    /** Each time the app comes to the foreground: published resorts appear and withdrawn content disappears within minutes. */
    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            val updated = async { catalogUpdateStore(this@MainActivity).refresh() }
            val disabled = async { disabledContentStore(this@MainActivity).refresh() }
            if (awaitAll(updated, disabled).any { it }) WebcamWidget().updateAll(applicationContext)
        }
        // Powder alerts are also checked when the app opens, in case Android held the background work back.
        PowderAlertWorker.schedule(this)
        lifecycleScope.launch { checkPowderAlerts(this@MainActivity) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLink = intent.dataString
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Lets HttpURLConnection, under WebcamService, honour providers' cache headers,
        // so repeated views do not download large panoramas again.
        if (HttpResponseCache.getInstalled() == null) {
            HttpResponseCache.install(File(cacheDir, "WebcamImages"), 150L * 1024 * 1024)
        }
        // Not again after a rotation, which would reopen a webcam the user has closed.
        if (savedInstanceState == null) deepLink = intent.dataString
        // Ready before the first download, so one near 16:00 is kept; each visit books
        // the next afternoon capture, in case Android dropped it.
        afternoonService(this)
        AfternoonCaptureWorker.schedule(this)
        val windowLayoutInfo = WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this)
        setContent {
            FlakeSightTheme {
                // Rebuilt when a newer update or list of withdrawn content arrives.
                val update by catalogUpdateStore(this).update.collectAsState()
                val disabled by disabledContentStore(this).content.collectAsState()
                val repository = remember(update, disabled) { availableRepository(this) }
                val layoutInfo by windowLayoutInfo.collectAsState(initial = null)
                ResortBrowser(repository, favoritesStore, snowDepthStore, layoutInfo, deepLink) { deepLink = null }
            }
        }
    }
}

/** Width from which the list stays beside the selected resort: an unfolded foldable, a tablet. */
private val TWO_PANE_MIN_WIDTH = 600.dp

/**
 * Root screen. Port of `ResortBrowserView`: a narrow window (phone, folded
 * foldable) stacks the screens over the resort list; a wide one (unfolded,
 * tablet) keeps the list in a left pane beside the selected resort.
 *
 * Both layouts read the same saved IDs, so folding or unfolding keeps the
 * resort and webcam on screen.
 */
@Composable
fun ResortBrowser(
    repository: ResortRepository,
    favoritesStore: FavoritesStore,
    snowDepthStore: SnowDepthStore,
    layoutInfo: WindowLayoutInfo?,
    /** A webcam or resort link to open; [onDeepLinkHandled] clears it. */
    deepLink: String? = null,
    onDeepLinkHandled: () -> Unit = {},
) {
    // Refreshed each time the app opens; a failure keeps the stored report.
    val snowDepthReport by snowDepthStore.report.collectAsState()
    LaunchedEffect(snowDepthStore) { snowDepthStore.refresh() }
    // Saved state rather than a navigation library: the resort, then a webcam or the advanced weather over it.
    var selectedResortID by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedWebcamID by rememberSaveable { mutableStateOf<String?>(null) }
    var isShowingForecast by rememberSaveable { mutableStateOf(false) }
    // Under the resort on a phone, so Back from a resort opened on the map returns to the map.
    var isShowingMap by rememberSaveable { mutableStateOf(false) }
    var isShowingAbout by rememberSaveable { mutableStateOf(false) }
    val resort = selectedResortID?.let(repository::resort)
    val webcam = selectedWebcamID?.let { resort?.webcam(it) }
    val selectResort: (Resort) -> Unit = {
        selectedResortID = it.id
        selectedWebcamID = null
        isShowingForecast = false
    }
    val selectWebcam: (Webcam) -> Unit = { selectedWebcamID = it.id }
    val closeOverResort = {
        selectedWebcamID = null
        isShowingForecast = false
    }
    val isOverResort = webcam != null || isShowingForecast
    LaunchedEffect(deepLink) {
        val link = deepLink ?: return@LaunchedEffect
        val webcamMatch = DeepLink.webcamID(link)?.let(repository::webcam)
        // A resort withdrawn since the link was shared opens nothing.
        val resortMatch = DeepLink.resortID(link)?.let(repository::resort)
        if (webcamMatch != null) {
            selectedResortID = webcamMatch.first.id
            selectedWebcamID = webcamMatch.second.id
        } else if (resortMatch != null) {
            selectedResortID = resortMatch.id
            selectedWebcamID = null
        }
        if (webcamMatch != null || resortMatch != null) {
            isShowingForecast = false
            isShowingMap = false
            isShowingAbout = false
        }
        onDeepLinkHandled()
    }

    val favorites by favoritesStore.favorites.collectAsState()
    val appContext = LocalContext.current.applicationContext
    val featuredStore = remember { featuredWebcamStore(appContext) }
    val featuredWebcamIDs by featuredStore.all.collectAsState()
    // The widget follows the default resort and its featured webcam: redraw it when they change, not on every launch.
    val defaultResortID = favorites.firstOrNull { it.isDefault }?.resortID
    val widgetSource = "$defaultResortID/${defaultResortID?.let(featuredWebcamIDs::get)}"
    var shownWidgetSource by rememberSaveable { mutableStateOf(widgetSource) }
    LaunchedEffect(widgetSource) {
        if (widgetSource != shownWidgetSource) {
            shownWidgetSource = widgetSource
            WebcamWidget().updateAll(appContext)
        }
    }
    // The favourites' webcams without archive get their afternoon images kept.
    LaunchedEffect(favorites) { afternoonService(appContext).setFavoriteResortIDs(favorites.map { it.resortID }) }
    // Remembered between launches under the iOS key, `favoritesOnTop`.
    val settings = LocalContext.current.let { remember { it.getSharedPreferences("settings", Context.MODE_PRIVATE) } }
    var favoritesOnTop by remember { mutableStateOf(settings.getBoolean("favoritesOnTop", true)) }
    var sortOrder by remember { mutableStateOf(ResortSortOrder.fromRawValue(settings.getString("resortSortOrder", null))) }
    val changeSortOrder: (ResortSortOrder) -> Unit = {
        sortOrder = it
        settings.edit().putString("resortSortOrder", it.rawValue).apply()
    }
    // Distance sorting needs a fresh position each time the list opens; refused, the list goes back to names.
    val context = LocalContext.current
    val locationProvider = remember { LocationProvider(context.applicationContext) }
    var isShowingLocationDenied by remember { mutableStateOf(false) }
    val requestSortLocation = rememberLocationRequest(locationProvider, onDenied = {
        if (sortOrder == ResortSortOrder.DISTANCE) {
            changeSortOrder(ResortSortOrder.NAME)
            isShowingLocationDenied = true
        }
    })
    LaunchedEffect(sortOrder) {
        if (sortOrder == ResortSortOrder.DISTANCE) requestSortLocation()
    }
    val sortLocation = if (sortOrder == ResortSortOrder.DISTANCE) locationProvider.location else null
    var searchText by rememberSaveable { mutableStateOf("") }
    // The totals feed every row's recent snow as well as the snow sorts, so they load whatever the sort.
    // On failure the list simply stays alphabetical without figures, as the forecast strip hides itself.
    var snowTotals by remember { mutableStateOf(forecastService.cachedSnowTotals(repository.resorts)) }
    var snowTotalsFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            snowTotals = forecastService.snowTotals(repository.resorts)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            snowTotalsFailed = true
        }
    }
    // The repository changes when content is withdrawn or comes back.
    val visibleResorts = remember(repository, favorites, favoritesOnTop, sortOrder, sortLocation, snowTotals, searchText) {
        repository.sortedResorts(sortOrder, favorites.map { it.resortID }, favoritesOnTop, sortLocation, snowTotals)
            .matching(searchText, repository.skiAreaNamesByResort)
    }
    // The nearest resort with fresh snow and sun, for the banner over the list (iOS #160): none during
    // a search, before the user is located or the snow totals are in, or when no resort qualifies.
    val userLocation = locationProvider.location
    // Up to the radius chosen in About (iOS #176), read again when About closes.
    val topResortRadius = remember(isShowingAbout) { topResortRadius(context) }
    val topResort = remember(repository, snowTotals, userLocation, searchText.isEmpty(), topResortRadius) {
        val totals = snowTotals
        if (searchText.isEmpty() && userLocation != null && totals != null) {
            TopResort.pick(repository.resorts, totals, userLocation, topResortRadius)
        } else {
            null
        }
    }
    // The country listed first (iOS #174): that of the nearest resort when the user is near one, else the
    // device's region. Worked out on the device; the position is not sent anywhere and not asked for this.
    val regionCode = LocalConfiguration.current.locales[0].country
    val userCountry = remember(repository, userLocation, regionCode) {
        ResortListSection.userCountry(repository.resorts, userLocation, regionCode.ifEmpty { null })
    }
    // A change that could not be saved is said, not silently dropped (`FavoritesSaveFailure` on iOS).
    var saveFailure by remember { mutableStateOf<String?>(null) }
    val changeFavorites: (FavoritesStore.() -> Unit) -> Unit = { change ->
        try {
            favoritesStore.change()
        } catch (e: IOException) {
            saveFailure = e.localizedMessage ?: e.toString()
        }
    }
    val changeFeaturedWebcam: (Resort, String?) -> Unit = { resort, webcamID ->
        try {
            if (webcamID == null) featuredStore.clear(resort.id) else featuredStore.feature(webcamID, resort.id)
        } catch (e: IOException) {
            saveFailure = e.localizedMessage ?: e.toString()
        }
    }
    // On a wide window, closes the resort beside the list to show the map there.
    val showMap = {
        selectedResortID = null
        isShowingMap = true
    }
    @Composable
    fun ResortList(selectedResortID: String?, isSidebar: Boolean) = ResortListScreen(
        visibleResorts,
        favorites,
        onSelect = selectResort,
        onToggleFavorite = { resort -> changeFavorites { toggleFavorite(resort.id) } },
        searchText = searchText,
        onSearchTextChange = { searchText = it },
        sortOrder = sortOrder,
        onSortOrderChange = changeSortOrder,
        favoritesOnTop = favoritesOnTop,
        onFavoritesOnTopChange = {
            favoritesOnTop = it
            settings.edit().putBoolean("favoritesOnTop", it).apply()
        },
        snowTotals = snowTotals,
        snowDepthReport = snowDepthReport,
        selectedResortID = selectedResortID,
        onShowMap = showMap,
        onShowAbout = { isShowingAbout = true },
        sortLocation = sortLocation,
        isSidebar = isSidebar,
        topResort = topResort,
        userCountry = userCountry,
    )
    val requestMapLocation = rememberLocationRequest(locationProvider)
    @Composable
    fun Map(onBack: (() -> Unit)?) = ResortMapScreen(
        repository.resorts,
        snowTotals,
        snowTotalsFailed,
        onOpenResort = selectResort,
        onBack = onBack,
        userLocation = locationProvider.location,
        onRequestLocation = requestMapLocation,
        snowDepthReport = snowDepthReport,
    )
    @Composable
    fun ResortPane(resort: Resort, onBack: (() -> Unit)?) = ResortScreen(
        resort,
        favorite = favorites.firstOrNull { it.resortID == resort.id },
        onToggleFavorite = { changeFavorites { toggleFavorite(resort.id) } },
        onSetDefault = { changeFavorites { setDefault(resort.id) } },
        onBack = onBack,
        onSelectWebcam = selectWebcam,
        snowDepth = snowDepthReport?.reading(resort),
        onOpenForecast = { isShowingForecast = true },
        featuredWebcamID = featuredWebcamIDs[resort.id],
        onFeatureWebcam = { changeFeaturedWebcam(resort, it) },
        neighbours = repository.neighbours(resort),
        featuredWebcamIDs = featuredWebcamIDs,
        onOpenResort = selectResort,
        onOpenWebcam = { other, otherWebcam ->
            // Back from the webcam returns to its own resort.
            selectedResortID = other.id
            selectedWebcamID = otherWebcam.id
            isShowingForecast = false
        },
    )

    /** The webcam or the advanced weather, over its resort; Back returns to the resort. */
    @Composable
    fun OverResort(resort: Resort) {
        BackHandler(onBack = closeOverResort)
        if (webcam != null) {
            WebcamScreen(webcam, resort, onBack = closeOverResort, snowDepth = snowDepthReport?.reading(resort))
        } else {
            AdvancedForecastScreen(resort, snowDepthReport?.reading(resort), onBack = closeOverResort)
        }
    }

    if (isShowingLocationDenied) {
        AlertDialog(
            onDismissRequest = { isShowingLocationDenied = false },
            confirmButton = {
                TextButton(onClick = {
                    isShowingLocationDenied = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text(stringResource(R.string.open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { isShowingLocationDenied = false }) { Text(stringResource(R.string.cancel)) }
            },
            title = { Text(stringResource(R.string.location_access_off)) },
            text = { Text(stringResource(R.string.location_access_off_message)) },
        )
    }

    saveFailure?.let { reason ->
        AlertDialog(
            onDismissRequest = { saveFailure = null },
            confirmButton = { TextButton(onClick = { saveFailure = null }) { Text(stringResource(R.string.ok)) } },
            title = { Text(stringResource(R.string.favourites_not_saved)) },
            text = { Text(stringResource(R.string.change_not_saved, reason)) },
        )
    }

    // Over both panes, as the iOS sheet.
    if (isShowingAbout) {
        BackHandler { isShowingAbout = false }
        AboutScreen(repository, favorites.sortedBy { it.addedAt }.map { it.resortID }, onClose = { isShowingAbout = false })
        return
    }

    BoxWithConstraints {
        val windowWidth = maxWidth
        if (windowWidth < TWO_PANE_MIN_WIDTH) {
            when {
                resort == null && isShowingMap -> {
                    BackHandler { isShowingMap = false }
                    Map(onBack = { isShowingMap = false })
                }
                resort == null -> ResortList(selectedResortID = null, isSidebar = false)
                !isOverResort -> {
                    BackHandler { selectedResortID = null }
                    ResortPane(resort, onBack = { selectedResortID = null })
                }
                else -> OverResort(resort)
            }
        } else {
            Row {
                Box(Modifier.width(listPaneWidth(windowWidth, layoutInfo))) {
                    ResortList(selectedResortID, isSidebar = true)
                }
                VerticalDivider()
                Box(Modifier.weight(1f)) {
                    when {
                        // The map until a resort is chosen, as on iPad.
                        resort == null -> Map(onBack = null)
                        // The resort is the pane's root: Back only closes what is over it.
                        !isOverResort -> ResortPane(resort, onBack = null)
                        else -> OverResort(resort)
                    }
                }
            }
        }
    }
}

/**
 * The list pane ends at the hinge of a foldable held like a book, so no screen
 * straddles the fold; otherwise it takes 40% of the width, within reason.
 */
@Composable
private fun listPaneWidth(windowWidth: Dp, layoutInfo: WindowLayoutInfo?): Dp {
    val hinge = layoutInfo?.displayFeatures?.filterIsInstance<FoldingFeature>()
        ?.firstOrNull { it.isSeparating && it.orientation == FoldingFeature.Orientation.VERTICAL }
    return hinge?.let { with(LocalDensity.current) { it.bounds.left.toDp() } }
        ?: (windowWidth * 0.4f).coerceIn(280.dp, 360.dp)
}

private val ROW_GROUP_RADIUS = 24.dp

/** The favourite star's colour: iOS system yellow, as on the iPhone. */
val FavoriteYellow = Color(0xFFFFCC00)

/** Snow blue of the iOS app: #256ABF, #3987E5 in dark mode. */
@Composable
fun FlakeSightTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF3987E5))
    } else {
        lightColorScheme(primary = Color(0xFF256ABF))
    }
    MaterialTheme(colorScheme = colors) {
        // Web pages open over the screen in a Custom Tab rather than leaving for the browser.
        InAppBrowserProvider(content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResortListScreen(
    resorts: List<Resort>,
    favorites: List<FavoriteResort>,
    onSelect: (Resort) -> Unit,
    onToggleFavorite: (Resort) -> Unit = {},
    searchText: String = "",
    onSearchTextChange: (String) -> Unit = {},
    sortOrder: ResortSortOrder = ResortSortOrder.NAME,
    onSortOrderChange: (ResortSortOrder) -> Unit = {},
    favoritesOnTop: Boolean = true,
    onFavoritesOnTopChange: (Boolean) -> Unit = {},
    snowTotals: SnowTotals? = null,
    snowDepthReport: SnowDepthReport? = null,
    selectedResortID: String? = null,
    onShowMap: (() -> Unit)? = null,
    onShowAbout: (() -> Unit)? = null,
    sortLocation: Coordinate? = null,
    /** Beside the selected resort or the map on a wide window, as the iPad and unfolded iPhone sidebar. */
    isSidebar: Boolean = false,
    /** The resort the banner over the list puts forward, `null` for no banner. */
    topResort: TopResort? = null,
    /** The country whose section comes first, `null` for none. */
    userCountry: String? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    // Favourites, then one section per country, the user's first; one block during a search or sorted by distance (iOS #174).
    val sections = remember(resorts, favorites, favoritesOnTop, sortOrder, searchText.isBlank(), userCountry, locale) {
        when {
            resorts.isEmpty() -> emptyList()
            !ResortListSection.groupsByCountry(sortOrder, searchText) -> listOf(ResortListSection(ResortListSection.Kind.All, resorts))
            else -> ResortListSection.byCountry(resorts, favorites.map { it.resortID }, favoritesOnTop, userCountry, locale)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.resorts_title)) },
                actions = {
                    if (onShowMap != null) {
                        // The map is what shows beside the list when no resort is selected.
                        IconButton(onClick = onShowMap, enabled = !isSidebar || selectedResortID != null) {
                            Icon(painterResource(R.drawable.ic_map), contentDescription = stringResource(R.string.map))
                        }
                    }
                    SortMenu(sortOrder, onSortOrderChange, favoritesOnTop, onFavoritesOnTopChange)
                    if (onShowAbout != null) {
                        IconButton(onClick = onShowAbout) {
                            Icon(painterResource(R.drawable.ic_info), contentDescription = stringResource(R.string.about))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            SearchField(searchText, onSearchTextChange)
            if (resorts.isEmpty() && searchText.isNotBlank()) {
                Text(
                    stringResource(R.string.no_search_results, searchText.trim()),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
            if (resorts.isNotEmpty()) {
                // What orders the list, so a figure on the right never reads as something else (iOS #135).
                Text(
                    sortHeading(sortOrder),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
            ResortRows(sections, favorites, onSelect, onToggleFavorite, sortOrder, sortLocation, snowTotals, snowDepthReport, selectedResortID, topResort)
        }
    }
}

/** Searches names, regions and webcam names, ignoring case and accents (`Resort.matches`). */
@Composable
internal fun SearchField(text: String, onTextChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    // A filled pill rather than a boxed form field, like the system search fields.
    TextField(
        value = text,
        onValueChange = onTextChange,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        placeholder = { Text(stringResource(R.string.search_prompt)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onTextChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.clear_search))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Port of the list's Sort menu: the orders, then "Favourites on Top". Distance comes with location. */
@Composable
private fun SortMenu(
    sortOrder: ResortSortOrder,
    onSortOrderChange: (ResortSortOrder) -> Unit,
    favoritesOnTop: Boolean,
    onFavoritesOnTopChange: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.sort))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ResortSortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(stringResource(sortOrderLabel(order))) },
                    leadingIcon = { RadioButton(selected = order == sortOrder, onClick = null) },
                    onClick = {
                        onSortOrderChange(order)
                        expanded = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.favourites_on_top)) },
                trailingIcon = { Checkbox(checked = favoritesOnTop, onCheckedChange = null) },
                onClick = { onFavoritesOnTopChange(!favoritesOnTop) },
            )
        }
    }
}

private fun sortOrderLabel(order: ResortSortOrder) = when (order) {
    ResortSortOrder.NAME -> R.string.sort_name
    ResortSortOrder.DISTANCE -> R.string.sort_distance
    ResortSortOrder.FORECAST_SNOW -> R.string.sort_snow_forecast
    ResortSortOrder.RECENT_SNOW -> R.string.sort_recent_snow
}

/** "Sorted by name", "Sorted by snow expected over the next 5 days": port of `ResortSortOrder.heading`. */
@Composable
private fun sortHeading(order: ResortSortOrder) = when (order) {
    ResortSortOrder.NAME -> stringResource(R.string.sorted_by_name)
    ResortSortOrder.DISTANCE -> stringResource(R.string.sorted_by_distance)
    ResortSortOrder.FORECAST_SNOW -> stringResource(R.string.sorted_by_snow_forecast, SnowTotals.Kind.FORECAST.dayCount)
    ResortSortOrder.RECENT_SNOW -> stringResource(R.string.sorted_by_recent_snow, SnowTotals.Kind.RECENT.dayCount)
}

/** The word under a row's snow figure, so "18 cm" never reads as a distance: port of `ResortSortOrder.figureCaption`. */
@Composable
private fun figureCaption(order: ResortSortOrder) = when (order) {
    ResortSortOrder.NAME, ResortSortOrder.DISTANCE -> null
    ResortSortOrder.FORECAST_SNOW -> stringResource(R.string.figure_expected)
    ResortSortOrder.RECENT_SNOW -> stringResource(R.string.figure_fallen)
}

/** "Switzerland", "Suisse": the country of a resort, in the user's language. */
internal fun countryName(resort: Resort, locale: Locale): String =
    Locale.Builder().setRegion(resort.country).build().getDisplayCountry(locale).ifEmpty { resort.country }

/** "24 cm in the last 7 days" or "12 cm expected in the next 5 days", read in place of a row's figure. */
@Composable
internal fun snowSentence(kind: SnowTotals.Kind, amount: String) = when (kind) {
    SnowTotals.Kind.RECENT -> stringResource(R.string.snow_in_last_days, amount, kind.dayCount)
    SnowTotals.Kind.FORECAST -> stringResource(R.string.snow_expected_next_days, amount, kind.dayCount)
}

@Composable
private fun ResortRows(
    sections: List<ResortListSection>,
    favorites: List<FavoriteResort>,
    onSelect: (Resort) -> Unit,
    onToggleFavorite: (Resort) -> Unit,
    sortOrder: ResortSortOrder,
    sortLocation: Coordinate?,
    snowTotals: SnowTotals?,
    snowDepthReport: SnowDepthReport?,
    selectedResortID: String?,
    topResort: TopResort?,
) {
    val locale = LocalConfiguration.current.locales[0]
    // A new order, or the position arriving, starts from the top; the list would otherwise stay on the row that was visible.
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(sortOrder, sortLocation) { listState.scrollToItem(0) }
    val groupColor = MaterialTheme.colorScheme.surfaceContainer
    val powderAlertResortIDs = rememberPowderAlertResortIDs(favorites, sections.flatMap { it.resorts })
    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 4.dp)) {
        if (topResort != null) {
            item(key = "top-resort") {
                TopResortBanner(
                    topResort,
                    onOpen = { onSelect(topResort.resort) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        for (section in sections) {
            val kind = section.kind
            if (kind != ResortListSection.Kind.All) {
                item(key = "section-$kind", contentType = "section") { SectionTitle(section, locale) }
            }
            // Favourites on top sit in a rounded group of their own, set apart from the other resorts.
            val groupedCount = if (kind == ResortListSection.Kind.Favorites) section.resorts.size else 0
            itemsIndexed(section.resorts, key = { _, resort -> resort.id }) { index, resort ->
            val favorite = favorites.firstOrNull { it.resortID == resort.id }
            val isGrouped = index < groupedCount
            val groupShape = when {
                groupedCount == 1 -> RoundedCornerShape(ROW_GROUP_RADIUS)
                index == 0 -> RoundedCornerShape(topStart = ROW_GROUP_RADIUS, topEnd = ROW_GROUP_RADIUS)
                index == groupedCount - 1 -> RoundedCornerShape(bottomStart = ROW_GROUP_RADIUS, bottomEnd = ROW_GROUP_RADIUS)
                else -> RectangleShape
            }
            // Swiping a row to the right adds it to the favourites or removes it, as the iOS leading swipe action.
            val swipe = rememberSwipeToDismissBoxState()
            val toggleLabel = stringResource(if (favorite == null) R.string.add_to_favourites else R.string.remove_from_favourites)
            SwipeToDismissBox(
                state = swipe,
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = if (index == groupedCount - 1) 16.dp else 0.dp)
                    .then(if (isGrouped) Modifier.background(groupColor, groupShape) else Modifier)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(16.dp)),
                enableDismissFromEndToStart = false,
                // On release past the threshold, then the row slides back.
                onDismiss = {
                    onToggleFavorite(resort)
                    scope.launch { swipe.reset() }
                },
                backgroundContent = {
                    // Drawn only while swiping: at rest its edge would show around the row's rounded corners.
                    if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Box(Modifier.fillMaxSize().background(FavoriteYellow).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterStart) {
                        Icon(
                            painterResource(if (favorite == null) R.drawable.ic_star else R.drawable.ic_star_border),
                            contentDescription = null,
                            tint = Color.Black,
                        )
                    }
                },
            ) {
                ListItem(
                    // Rows without separators, each a rounded card when pressed or selected, as the iOS sidebar.
                    modifier = Modifier
                        .clickable { onSelect(resort) }
                        // The swipe has no TalkBack gesture: the same change as an action on the row.
                        .semantics { customActions = listOf(CustomAccessibilityAction(toggleLabel) { onToggleFavorite(resort); true }) },
                    // Marks the resort shown in the other pane. Opaque so the swipe's yellow shows only beside the row.
                    colors = ListItemDefaults.colors(
                        containerColor = when {
                            resort.id == selectedResortID -> MaterialTheme.colorScheme.secondaryContainer
                            isGrouped -> groupColor
                            else -> MaterialTheme.colorScheme.background
                        },
                    ),
                    supportingContent = {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(resort.region)
                                // The snow fallen lately, unless the list is sorted by it and the figure on the right says it.
                                val recent = snowTotals?.centimetres(SnowTotals.Kind.RECENT, resort.id)
                                if (recent != null && sortOrder != ResortSortOrder.RECENT_SNOW) {
                                    val amount = centimetres(recent, locale)
                                    val sentence = snowSentence(SnowTotals.Kind.RECENT, amount)
                                    Text("· ❄ $amount", modifier = Modifier.semantics { contentDescription = sentence })
                                }
                            }
                            // The bulletin's depth on its own line, so a narrow list keeps its width for the name.
                            snowDepthReport?.reading(resort)?.let { reading ->
                                val spoken = spokenSnowDepth(reading, locale)
                                Text(compactSnowDepth(reading, locale), modifier = Modifier.semantics { contentDescription = spoken })
                            }
                        }
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val kind = sortOrder.snowKind
                            // The figure the list is sorted by.
                            if (kind != null) {
                                snowTotals?.centimetres(kind, resort.id)?.let { cm ->
                                    val amount = centimetres(cm, locale)
                                    val sentence = snowSentence(kind, amount)
                                    val caption = figureCaption(sortOrder)
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        modifier = Modifier.clearAndSetSemantics { contentDescription = sentence },
                                    ) {
                                        Text(amount, fontWeight = FontWeight.SemiBold)
                                        if (caption != null) Text(caption, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            } else if (sortLocation != null) {
                                val distance = roadDistance(resort.distanceFrom(sortLocation), locale)
                                val spoken = stringResource(R.string.as_the_crow_flies, distance)
                                Text(distance, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = spoken })
                            } else {
                                Text(
                                    if (resort.webcams.isEmpty()) {
                                        // "Switzerland" rather than "0 webcams" (iOS #136).
                                        countryName(resort, locale)
                                    } else {
                                        pluralStringResource(R.plurals.webcam_count, resort.webcams.size, resort.webcams.size)
                                    },
                                )
                            }
                            if (favorite != null) {
                                if (favorite.isDefault) Text(stringResource(R.string.default_label))
                                Icon(
                                    painterResource(R.drawable.ic_star),
                                    contentDescription = stringResource(R.string.favourite),
                                    tint = FavoriteYellow,
                                )
                            }
                        }
                    },
                ) {
                    if (resort.id in powderAlertResortIDs) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(resort.name, modifier = Modifier.weight(1f, fill = false))
                            PowderAlertBadge()
                        }
                    } else {
                        Text(resort.name)
                    }
                }
            }
            }
        }
    }
}

/** "Favourites", or the country's name in the user's language with its number of resorts ("France 145"). */
@Composable
private fun SectionTitle(section: ResortListSection, locale: Locale) {
    val kind = section.kind
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
    ) {
        val title = when (kind) {
            is ResortListSection.Kind.Country -> Locale.Builder().setRegion(kind.code).build().getDisplayCountry(locale).ifEmpty { kind.code }
            else -> stringResource(R.string.favourites)
        }
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (kind is ResortListSection.Kind.Country) {
            Text(
                NumberFormat.getInstance(locale).format(section.resorts.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ResortListPreview() {
    FlakeSightTheme { ResortListScreen(ResortRepository.bundled().resorts.take(8), emptyList(), onSelect = {}) }
}
