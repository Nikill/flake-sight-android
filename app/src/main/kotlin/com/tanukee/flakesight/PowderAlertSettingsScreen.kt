package com.tanukee.flakesight

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tanukee.flakesight.core.PowderAlertSettings
import com.tanukee.flakesight.core.Resort
import kotlinx.coroutines.launch

/**
 * Powder alerts: on or off, how much snow over how long, and which favourites
 * (decision D26). Opened from About. Port of `PowderAlertSettingsView`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowderAlertSettingsScreen(favoriteResorts: List<Resort>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    var settings by remember { mutableStateOf(powderAlertSettings(context)) }
    // Whether Android refuses notifications to the app, read again each time the user comes back.
    var isDenied by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            isDenied = !PowderAlertNotifications.isAuthorized(context)
        }
    }
    val change: (PowderAlertSettings) -> Unit = {
        settings = it
        savePowderAlertSettings(context, it)
        PowderAlertWorker.schedule(context)
    }
    // Turning alerts on asks for permission first, and stays off if refused.
    val turnOn: (Boolean) -> Unit = { granted ->
        isDenied = !granted || !PowderAlertNotifications.isAuthorized(context)
        change(settings.copy(isEnabled = !isDenied))
        if (!isDenied) scope.launch { checkPowderAlerts(context) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), turnOn)
    val setEnabled: (Boolean) -> Unit = { wantsAlerts ->
        when {
            !wantsAlerts -> change(settings.copy(isEnabled = false))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> turnOn(true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.powder_alerts)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            ListItem(
                leadingContent = { Icon(painterResource(R.drawable.ic_snowflake), null) },
                trailingContent = { Switch(checked = settings.isEnabled, onCheckedChange = setEnabled) },
            ) { Text(stringResource(R.string.powder_alerts)) }
            Note(stringResource(R.string.powder_alerts_footer))

            if (isDenied) {
                Note(stringResource(R.string.notifications_off))
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text(stringResource(R.string.open_settings)) }
            }

            if (settings.isEnabled) {
                Heading(stringResource(R.string.alert_me_from))
                Choice(stringResource(R.string.snowfall), PowderAlertSettings.THRESHOLDS, settings.threshold, { centimetres(it, locale) }) {
                    change(settings.copy(threshold = it))
                }
                Choice(
                    stringResource(R.string.within), PowderAlertSettings.Window.entries, settings.window,
                    { stringResource(if (it == PowderAlertSettings.Window.ONE_DAY) R.string.hours_24 else R.string.hours_48) },
                ) { change(settings.copy(window = it)) }

                Heading(stringResource(R.string.favourites))
                for (resort in favoriteResorts) {
                    val isWatched = resort.id !in settings.mutedResortIDs
                    ListItem(
                        trailingContent = {
                            Switch(
                                checked = isWatched,
                                onCheckedChange = { watch ->
                                    change(settings.copy(mutedResortIDs = if (watch) settings.mutedResortIDs - resort.id else settings.mutedResortIDs + resort.id))
                                },
                            )
                        },
                    ) { Text(resort.name) }
                }
                if (favoriteResorts.isEmpty()) Note(stringResource(R.string.add_favourites_for_alerts))
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** A row of choices under its label, as the iOS pickers. */
@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, text: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    icon = {},
                ) { Text(text(option)) }
            }
        }
    }
}
