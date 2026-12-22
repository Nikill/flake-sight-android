package com.tanukee.flakesight

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanukee.flakesight.core.FavoriteResort
import com.tanukee.flakesight.core.Resort
import android.net.Uri
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanukee.flakesight.core.DeepLink
import com.tanukee.flakesight.core.PowderAlert
import com.tanukee.flakesight.core.PowderAlertLog
import com.tanukee.flakesight.core.PowderAlertSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * Powder alerts (decision D26): a notification when a favourite resort's
 * forecast reaches the threshold the user chose, once per snowy spell. Local
 * notifications, no server: the phone checks the forecasts it already asks
 * Open-Meteo for, every three hours in the background, after the afternoon
 * capture and when the app opens. Port of `AppServices.checkPowderAlerts`,
 * `PowderAlertNotifications` and `PowderAlertTask`.
 */

/** The preferences file the iOS keys live in, shared with the other settings. */
internal fun settingsPreferences(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

internal fun powderAlertSettings(context: Context): PowderAlertSettings {
    val preferences = settingsPreferences(context)
    return PowderAlertSettings.fromStored(
        isEnabled = preferences.getBoolean(PowderAlertSettings.IS_ENABLED_KEY, false),
        threshold = preferences.getInt(PowderAlertSettings.THRESHOLD_KEY, 0),
        window = preferences.getInt(PowderAlertSettings.WINDOW_KEY, 0),
        mutedResortIDs = preferences.getStringSet(PowderAlertSettings.MUTED_RESORT_IDS_KEY, null),
    )
}

internal fun savePowderAlertSettings(context: Context, settings: PowderAlertSettings) {
    settingsPreferences(context).edit()
        .putBoolean(PowderAlertSettings.IS_ENABLED_KEY, settings.isEnabled)
        .putInt(PowderAlertSettings.THRESHOLD_KEY, settings.threshold)
        .putInt(PowderAlertSettings.WINDOW_KEY, settings.window.dayCount)
        .putStringSet(PowderAlertSettings.MUTED_RESORT_IDS_KEY, settings.mutedResortIDs)
        .apply()
}

/** One check at a time: the app opening and a background run can meet. */
private val powderAlertCheck = Mutex()

/**
 * Checks the watched favourites' forecasts and posts an alert for each new
 * spell. Does nothing while alerts are off or notifications refused.
 */
internal suspend fun checkPowderAlerts(context: Context) = powderAlertCheck.withLock {
    val appContext = context.applicationContext
    val settings = powderAlertSettings(appContext)
    if (!settings.isEnabled || !PowderAlertNotifications.isAuthorized(appContext)) return@withLock
    val preferences = settingsPreferences(appContext)
    var log = PowderAlertLog.decoded(preferences.getString(PowderAlertLog.PREFERENCES_KEY, null)).pruned(Instant.now())
    val repository = availableRepository(appContext)
    val favorites = favoritesStore(appContext).favorites.value.sortedBy { it.addedAt }.map { it.resortID }
    for (resort in settings.watchedResortIDs(favorites).mapNotNull(repository::resort)) {
        val forecast = try {
            forecastService.forecast(resort)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            continue
        }
        val alert = PowderAlert.detect(forecast, resort, settings) ?: continue
        // A spell that could not be announced is tried again next time.
        if (log.isNew(alert) && !PowderAlertNotifications.post(appContext, alert, resort.timeZone)) continue
        // Also for a spell already announced: it takes in the days the forecast added, so it stays one spell as it moves on.
        log = log.recording(alert)
    }
    preferences.edit().putString(PowderAlertLog.PREFERENCES_KEY, log.encoded()).apply()
}

/** Posts powder alerts; tapping one opens its resort through the resort link. */
internal object PowderAlertNotifications {
    private const val CHANNEL_ID = "powder-alerts"

    /** Whether the user lets the app notify. */
    fun isAuthorized(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && manager.areNotificationsEnabled()
    }

    /** Posts the alert now, one per resort, so a newer alert replaces an older one still shown. Returns whether it was posted. */
    fun post(context: Context, alert: PowderAlert, zone: ZoneId): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.powder_alerts), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.powder_alerts_channel_description)
            },
        )
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(DeepLink.resortURL(alert.resortID)), context, MainActivity::class.java)
        val tap = PendingIntent.getActivity(
            context, alert.resortID.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val locale = context.resources.configuration.locales[0]
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_snowflake)
            .setContentTitle(alert.title)
            .setContentText(powderAlertBody(context, alert, Instant.now(), zone, locale))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setGroup(CHANNEL_ID)
            .build()
        return runCatching { manager.notify("powder-alert.${alert.resortID}", 0, notification) }.isSuccess
    }
}

/** "+20 cm expected at the summit by Thursday", "+12 cm expected by tomorrow", "+15 cm expected at the summit today". */
internal fun powderAlertBody(context: Context, alert: PowderAlert, now: Instant, zone: ZoneId, locale: Locale): String {
    val quantity = "+" + centimetres(alert.centimetres, locale)
    val daysAhead = alert.daysAhead(now, zone)
    return when {
        daysAhead <= 0 -> context.getString(if (alert.isSummit) R.string.powder_expected_summit_today else R.string.powder_expected_today, quantity)
        daysAhead == 1L -> context.getString(if (alert.isSummit) R.string.powder_expected_summit_tomorrow else R.string.powder_expected_tomorrow, quantity)
        else -> {
            val weekday = alert.episode.lastDay.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            context.getString(if (alert.isSummit) R.string.powder_expected_summit_by else R.string.powder_expected_by, quantity, weekday)
        }
    }
}

/**
 * Checks the forecasts every three hours while alerts are on. Android decides
 * when the work really runs, often later. Port of `PowderAlertTask`.
 */
class PowderAlertWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        checkPowderAlerts(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "powder-alerts"

        /** The forecast changes hourly, but a big fall shows days ahead: three hours catch it. */
        private val INTERVAL: Duration = Duration.ofHours(3)

        /** Books the check while alerts are on, cancels it when they are off. */
        fun schedule(context: Context) {
            val work = WorkManager.getInstance(context)
            if (!powderAlertSettings(context).isEnabled) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<PowderAlertWorker>(INTERVAL)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/**
 * The favourites whose powder alert announced a spell not over yet, for the
 * badge in the resort list. Read from the spells already announced, so nothing
 * new is fetched; follows the preferences as each check rewrites them.
 */
@Composable
internal fun rememberPowderAlertResortIDs(favorites: List<FavoriteResort>, resorts: List<Resort>): Set<String> {
    val context = LocalContext.current
    val preferences = remember { settingsPreferences(context) }
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(version, favorites, resorts) {
        val zones = resorts.associate { it.id to it.timeZone }
        PowderAlertLog.decoded(preferences.getString(PowderAlertLog.PREFERENCES_KEY, null)).activeResortIDs(
            Instant.now(),
            powderAlertSettings(context),
            favorites.map { it.resortID },
        ) { id -> zones[id] ?: ZoneId.of("Europe/Paris") }
    }
}

/** "Powder" and a snowflake, white on a blue capsule, read "Powder alert" by TalkBack. Port of `PowderAlertBadge`. */
@Composable
internal fun PowderAlertBadge() {
    val spoken = stringResource(R.string.powder_alert)
    Text(
        "❄ " + stringResource(R.string.powder_badge),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = androidx.compose.ui.graphics.Color.White,
        maxLines = 1,
        modifier = Modifier
            .background(PowderBlue, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clearAndSetSemantics { contentDescription = spoken },
    )
}

private val PowderBlue = androidx.compose.ui.graphics.Color(0xFF0A84FF)
