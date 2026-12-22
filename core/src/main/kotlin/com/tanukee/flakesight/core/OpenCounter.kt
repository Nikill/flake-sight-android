package com.tanukee.flakesight.core

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields

/**
 * Lets tanukee.com count the people who open the app each day, week and month,
 * without telling them apart (decision D37). Port of `OpenCounter`.
 *
 * The download of the withdrawn content list ([DisabledContentStore]) carries
 * `d=1` on the device's first download of the day, `w=1` on its first of the
 * ISO week and `m=1` on its first of the month, plus the platform and the app
 * version: `disabled.json?d=1&w=1&p=android&v=1.7`. Later downloads carry only
 * `p` and `v`. Nothing identifies the device: counting the `d=1` requests of a
 * day in the server's log gives the number of people who opened the app that
 * day, and no request can be linked to another.
 *
 * The day, week and month are the device's own, in its time zone. The date of
 * the last counted download is kept on the device ([Storage]), written when the
 * request leaves and put back when it fails before reaching the server, so an
 * open offline is counted at the next one and two refreshes started together
 * count once.
 */
class OpenCounter(
    private val storage: Storage,
    private val appVersion: String,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Instant = Instant::now,
) {
    /** Where the date of the last counted download is kept: the app's own preferences. */
    interface Storage {
        var lastCount: Instant?
    }

    /** A [Storage] in memory, for tests and previews. */
    class MemoryStorage(override var lastCount: Instant? = null) : Storage

    /** One download being counted: the flags it carries, and the last count to put back if it fails. */
    data class Count(
        val firstOfDay: Boolean,
        val firstOfWeek: Boolean,
        val firstOfMonth: Boolean,
        internal val date: Instant,
        internal val previous: Instant?,
    ) {
        internal val isFirstOfAnything: Boolean get() = firstOfDay || firstOfWeek || firstOfMonth
    }

    /** The date of the last counted download, if any. */
    val lastCount: Instant? get() = synchronized(lock) { storage.lastCount }

    /** Starts counting a download: works out its flags and, when it is the first of a day, week or month, records it now. */
    fun begin(): Count = synchronized(lock) {
        val date = now()
        val previous = storage.lastCount
        val zone = zone()
        val today = date.atZone(zone).toLocalDate()
        val last = previous?.atZone(zone)?.toLocalDate()
        val count = Count(
            firstOfDay = last == null || last != today,
            firstOfWeek = last == null ||
                last.get(IsoFields.WEEK_BASED_YEAR) != today.get(IsoFields.WEEK_BASED_YEAR) ||
                last.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) != today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            firstOfMonth = last == null || last.year != today.year || last.month != today.month,
            date = date,
            previous = previous,
        )
        if (count.isFirstOfAnything) storage.lastCount = date
        count
    }

    /** Takes back a count whose request never reached the server, so the next download carries its flags again. Leaves a later count alone. */
    fun cancel(count: Count) {
        if (!count.isFirstOfAnything) return
        synchronized(lock) {
            if (storage.lastCount == count.date) storage.lastCount = count.previous
        }
    }

    /** [url] with the count's parameters added. */
    fun url(url: String, count: Count): String {
        val items = buildList {
            if (count.firstOfDay) add("d" to "1")
            if (count.firstOfWeek) add("w" to "1")
            if (count.firstOfMonth) add("m" to "1")
            add("p" to PLATFORM)
            add("v" to appVersion)
        }
        val query = items.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        return url + (if ('?' in url) "&" else "?") + query
    }

    companion object {
        /** The platform written in `p`. The iOS app sends `ios`. */
        const val PLATFORM = "android"

        /** Serialises the read and write of the last count within the process (the app and the widget can refresh together). */
        private val lock = Any()
    }
}
