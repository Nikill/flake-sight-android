package com.tanukee.flakesight.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * What the image shared from a resort or a webcam says (decision D23): the
 * resort and webcam names, when the camera took the picture, the bulletin's
 * snow depth and the snow expected, and the image's credit. Port of
 * `ShareCard`; the app writes the sentences from these values.
 *
 * The image is read later and elsewhere, so every time is a date and an hour,
 * never "5 min ago" or "today". Under a past day's image the snow figures are
 * left out: today's depth under an image from three days ago would describe
 * something the picture does not show.
 */
data class ShareCard(
    val resortName: String,
    val webcamName: String,
    /** The capture time on the resort's clock; `null` reads "Time unknown". */
    val capturedAt: ZonedDateTime?,
    /** Whether the capture date needs its year: the picture is from another year. */
    val captureShowsYear: Boolean,
    /** The bulletin's depths; `null` without a bulletin or under a past image. */
    val snowDepth: SnowDepthReading?,
    /** The snow expected, said with a date; `null` when none is, without a forecast, or under a past image. */
    val snowSummary: SnowSummary?,
    /** The day the forecast was fetched, in the resort's time zone, with [snowSummary]. */
    val forecastFetchedOn: LocalDate?,
    /** "© Les Saisies · via Webcam HD", or "via Skaping" without an owner. */
    val owner: String?,
    val providerName: String,
) {
    /** "Flake Sight - Les Saisies - Bisanne 1500.jpg", without the characters a file name cannot hold. */
    val fileName: String
        get() {
            val name = listOf(APP_NAME, resortName, webcamName).joinToString(" - ")
            return name.map { if (it in FORBIDDEN) ' ' else it }.joinToString("") + ".jpg"
        }

    companion object {
        /** The app's name, written small at the bottom of the image. */
        const val APP_NAME = "Flake Sight"

        private const val FORBIDDEN = "/\\:?*\"<>|"

        fun of(
            resort: Resort,
            webcam: Webcam,
            capturedAt: Instant?,
            attribution: WebcamAttribution,
            snowDepth: SnowDepthReading?,
            forecast: ResortForecast?,
            isPastImage: Boolean,
            now: Instant = Instant.now(),
        ): ShareCard {
            val zone = resort.timeZone
            val captured = capturedAt?.atZone(zone)
            val summary = forecast?.takeIf { !isPastImage && it.resortID == resort.id }?.snowSummary()
            return ShareCard(
                resortName = resort.name,
                webcamName = webcam.name,
                capturedAt = captured,
                captureShowsYear = captured != null && captured.year != now.atZone(zone).year,
                snowDepth = snowDepth?.takeIf { !isPastImage && it.levels.isNotEmpty() },
                snowSummary = summary,
                forecastFetchedOn = summary?.let { forecast.fetchedAt.atZone(zone).toLocalDate() },
                owner = attribution.owner,
                providerName = attribution.providerName,
            )
        }
    }
}
