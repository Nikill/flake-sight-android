package com.tanukee.flakesight.core

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of `OpenCounterTests.swift`. The last count is kept in a [OpenCounter.Storage]
 * the app backs with its preferences, here in memory; the platform is `android`.
 */
class OpenCounterTests {
    private val paris = ZoneId.of("Europe/Paris")
    private val storage = OpenCounter.MemoryStorage()
    private var clock: Instant = Instant.EPOCH
    private val counter = OpenCounter(storage, appVersion = "1.7", zone = { paris }, now = { clock })

    /** `2026-12-19T10:00` read in Paris time. */
    private fun date(text: String): Instant = LocalDateTime.parse(text).atZone(paris).toInstant()

    private fun setNow(text: String) {
        clock = date(text)
    }

    private fun flags(count: OpenCounter.Count): String =
        (if (count.firstOfDay) "d" else "") + (if (count.firstOfWeek) "w" else "") + (if (count.firstOfMonth) "m" else "")

    @Test
    fun firstOpenEverIsFirstOfDayWeekAndMonth() {
        setNow("2026-12-19T10:00")
        val count = counter.begin()
        assertEquals("dwm", flags(count))
        assertEquals(
            "https://tanukee.com/flake-sight/disabled.json?d=1&w=1&m=1&p=android&v=1.7",
            counter.url("https://tanukee.com/flake-sight/disabled.json", count),
        )
    }

    @Test
    fun laterOpensOfTheDayCarryOnlyPlatformAndVersion() {
        setNow("2026-12-19T10:00")
        counter.begin()
        setNow("2026-12-19T22:30")
        val count = counter.begin()
        assertEquals("", flags(count))
        assertEquals("https://tanukee.com/flake-sight/disabled.json?p=android&v=1.7", counter.url("https://tanukee.com/flake-sight/disabled.json", count))
        assertEquals(date("2026-12-19T10:00"), counter.lastCount)
    }

    @Test
    fun newDayWeekAndMonthFollowTheCalendar() {
        // Saturday, then Sunday of the same ISO week.
        setNow("2026-12-19T10:00")
        counter.begin()
        setNow("2026-12-20T09:00")
        assertEquals("d", flags(counter.begin()))
        // Monday starts the ISO week.
        setNow("2026-12-21T09:00")
        assertEquals("dw", flags(counter.begin()))
        // 1 January 2027 is a Friday of the week that began on 28 December.
        setNow("2026-12-31T09:00")
        counter.begin()
        setNow("2027-01-01T09:00")
        assertEquals("dm", flags(counter.begin()))
    }

    @Test
    fun dayChangesAtLocalMidnight() {
        // 22:30 and 23:30 UTC on the same UTC day, either side of midnight in Paris.
        setNow("2026-12-19T23:30")
        counter.begin()
        setNow("2026-12-20T00:30")
        assertTrue(counter.begin().firstOfDay)
    }

    @Test
    fun cancelledCountIsSentAgain() {
        setNow("2026-12-19T10:00")
        counter.begin()
        setNow("2026-12-20T09:00")
        val failed = counter.begin()
        counter.cancel(failed)
        assertEquals(date("2026-12-19T10:00"), counter.lastCount)
        setNow("2026-12-20T09:05")
        assertTrue(counter.begin().firstOfDay)
    }

    @Test
    fun cancellingTheVeryFirstCountForgetsIt() {
        setNow("2026-12-19T10:00")
        counter.cancel(counter.begin())
        assertNull(counter.lastCount)
        assertEquals("dwm", flags(counter.begin()))
    }

    @Test
    fun twoRefreshesTogetherCountOnce() {
        setNow("2026-12-19T10:00")
        val first = counter.begin()
        val second = counter.begin()
        assertTrue(first.firstOfDay)
        assertFalse(second.firstOfDay)
        // The second one failing takes nothing back.
        counter.cancel(second)
        assertEquals(date("2026-12-19T10:00"), counter.lastCount)
    }

    @Test
    fun loaderSendsTheFlagsAndKeepsThemWhenTheServerAnswered() = runBlocking<Unit> {
        setNow("2026-12-19T10:00")
        val file = Files.createTempFile("OpenCounterTests", ".json").toFile().apply { delete() }
        val counted = "$BASE?d=1&w=1&m=1&p=android&v=1.7"
        val http = StubHttpClient(mapOf(counted to HttpResponse(200, emptyMap(), """{"version":1,"disabledProviders":["viewsurf"]}""".encodeToByteArray())))
        val store = DisabledContentStore(file, http, BASE, counter)

        assertTrue(store.refresh())
        assertEquals(1, http.requestCount(counted))
        assertEquals(DisabledContent(providers = setOf("viewsurf")), store.content.value)
        assertEquals(date("2026-12-19T10:00"), counter.lastCount)
        file.delete()
    }

    @Test
    fun loaderTakesTheCountBackWhenTheRequestFails() = runBlocking<Unit> {
        setNow("2026-12-19T10:00")
        val file = Files.createTempFile("OpenCounterTests", ".json").toFile().apply { delete() }
        val counted = "$BASE?d=1&w=1&m=1&p=android&v=1.7"
        val http = StubHttpClient(mapOf(counted to HttpResponse(503, emptyMap(), "Unavailable".encodeToByteArray())))
        val store = DisabledContentStore(file, http, BASE, counter)

        assertFalse(store.refresh())
        assertNull(counter.lastCount)
        file.delete()
    }

    private companion object {
        const val BASE = "https://example.com/disabled.json"
    }
}
