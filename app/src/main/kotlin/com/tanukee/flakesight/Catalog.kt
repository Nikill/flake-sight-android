package com.tanukee.flakesight

import android.content.Context
import com.tanukee.flakesight.core.CatalogUpdateStore
import com.tanukee.flakesight.core.DisabledContentStore
import com.tanukee.flakesight.core.OpenCounter
import com.tanukee.flakesight.core.ResortRepository
import com.tanukee.flakesight.core.available
import androidx.core.content.edit
import java.io.File
import java.time.Instant

/** The catalogue shipped with the app, read once. */
private val bundled by lazy { ResortRepository.bundled() }

@Volatile
private var disabledContent: DisabledContentStore? = null

@Volatile
private var catalogUpdate: CatalogUpdateStore? = null

/** The withdrawn content last downloaded, kept in the app's files for the widget and the background capture too. */
internal fun disabledContentStore(context: Context): DisabledContentStore = disabledContent ?: synchronized(bundled) {
    disabledContent ?: DisabledContentStore(
        File(context.applicationContext.filesDir, "disabled-content.json"),
        openCounter = openCounter(context.applicationContext),
    ).also { disabledContent = it }
}

/**
 * Counts the opens of the app on the withdrawn content download (decision D37,
 * iOS #171): the date of the last counted download stays in the app's own
 * preferences, nothing identifies the device.
 */
private fun openCounter(context: Context): OpenCounter {
    val preferences = context.getSharedPreferences("openCounter", Context.MODE_PRIVATE)
    val storage = object : OpenCounter.Storage {
        override var lastCount: Instant?
            get() = preferences.getLong(LAST_COUNT_KEY, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(Instant::ofEpochMilli)
            set(value) = preferences.edit(commit = true) {
                if (value == null) remove(LAST_COUNT_KEY) else putLong(LAST_COUNT_KEY, value.toEpochMilli())
            }
    }
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "unknown"
    return OpenCounter(storage, version)
}

private const val LAST_COUNT_KEY = "openCounter.lastCount"

/** The resorts published since this catalogue was copied, kept like the withdrawn content. */
internal fun catalogUpdateStore(context: Context): CatalogUpdateStore = catalogUpdate ?: synchronized(bundled) {
    catalogUpdate ?: CatalogUpdateStore(File(context.applicationContext.filesDir, "catalog-update.json")).also { catalogUpdate = it }
}

/**
 * The bundled catalogue with the last downloaded update applied, then without
 * the content withdrawn remotely. Every surface that shows the catalogue starts
 * from this. Port of `ResortRepository.available()`.
 */
internal fun availableRepository(context: Context): ResortRepository =
    bundled.available(catalogUpdateStore(context).update.value, disabledContentStore(context).content.value)
