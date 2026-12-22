package com.tanukee.flakesight.core

/**
 * What a catalogued resort must satisfy, whether it ships in the bundled
 * catalogue or arrives in a [CatalogUpdate]. `CatalogTests` runs these rules on
 * the bundled file; the update is checked against them on the device, and a
 * resort that breaks one is ignored rather than shown with a typo. Port of
 * `CatalogRules`.
 */
object CatalogRules {
    /**
     * For resorts in France: the French Alps (Drôme's Vercors included), the French Pyrenees, the
     * Jura, the Vosges and the Massif Central (decision D18). Catches swapped
     * or mistyped coordinates.
     */
    val mountainRanges: List<Triple<String, ClosedFloatingPointRange<Double>, ClosedFloatingPointRange<Double>>> = listOf(
        Triple("French Alps", 43.7..46.5, 5.0..7.7),
        Triple("French Pyrenees", 42.3..43.2, -1.8..3.2),
        Triple("Jura", 46.2..47.1, 5.7..6.6),
        Triple("Vosges", 47.6..48.5, 6.7..7.4),
        Triple("Massif Central", 44.0..45.9, 2.4..4.5),
    )

    /** Départements of the Alps and the Pyrenees, all inside Météo-France's avalanche bulletin massifs. */
    val regionsWithBulletin: Set<String> = setOf(
        "Alpes-Maritimes", "Alpes-de-Haute-Provence", "Drôme", "Haute-Savoie", "Hautes-Alpes", "Isère", "Savoie",
        "Ariège", "Aude", "Haute-Garonne", "Hautes-Pyrénées", "Pyrénées-Atlantiques", "Pyrénées-Orientales",
    )

    /** Départements outside every Météo-France avalanche bulletin massif. */
    val regionsWithoutBulletin: Set<String> = setOf(
        "Ain", "Doubs", "Jura",
        "Vosges", "Haut-Rhin", "Bas-Rhin", "Territoire de Belfort", "Haute-Saône",
        "Puy-de-Dôme", "Cantal", "Loire", "Haute-Loire", "Ardèche", "Aveyron", "Lozère", "Gard",
    )

    /**
     * Countries outside France (decision D28): the neighbours first, then the
     * United States. Their resorts go without a webcam at first, and without snow
     * depth or avalanche level, since the bulletins the app reads are
     * Météo-France's.
     */
    val foreignCountries: Map<String, ForeignCountry> = mapOf(
        "CH" to ForeignCountry(
            ranges = listOf(Triple("Switzerland", 45.8..47.9, 5.9..10.5)),
            timeZones = setOf("Europe/Zurich"),
            regions = setOf(
                "Valais", "Vaud", "Fribourg", "Berne", "Lucerne", "Obwald", "Nidwald", "Uri", "Schwytz", "Glaris",
                "Saint-Gall", "Appenzell Rhodes-Intérieures", "Grisons", "Tessin", "Neuchâtel",
            ),
        ),
        "IT" to ForeignCountry(
            ranges = listOf(Triple("Italian Alps", 44.0..47.1, 6.6..13.9), Triple("Apennines", 37.5..44.5, 9.5..16.7)),
            timeZones = setOf("Europe/Rome"),
            regions = setOf(
                "Vallée d'Aoste", "Piémont", "Lombardie", "Trentin", "Haut-Adige", "Vénétie", "Frioul-Vénétie Julienne",
                "Ligurie", "Émilie-Romagne", "Toscane", "Abruzzes", "Latium", "Molise", "Calabre", "Sicile",
            ),
        ),
        "AT" to ForeignCountry(
            ranges = listOf(Triple("Austria", 46.3..48.5, 9.5..16.5)),
            timeZones = setOf("Europe/Vienna"),
            regions = setOf("Vorarlberg", "Tyrol", "Salzbourg", "Carinthie", "Styrie", "Haute-Autriche", "Basse-Autriche"),
        ),
        "AD" to ForeignCountry(
            ranges = listOf(Triple("Andorra", 42.4..42.7, 1.4..1.8)),
            timeZones = setOf("Europe/Andorra"),
            regions = setOf("Canillo", "Encamp", "Ordino", "La Massana", "Andorre-la-Vieille", "Escaldes-Engordany", "Sant Julià de Lòria"),
        ),
        "ES" to ForeignCountry(
            ranges = listOf(
                Triple("Spanish Pyrenees", 42.0..43.1, -1.5..3.2),
                Triple("Cantabrian Mountains", 42.6..43.4, -7.2..-3.3),
                Triple("Iberian and Central Systems", 39.9..42.4, -6.3..-0.3),
                Triple("Sierra Nevada", 36.9..37.3, -3.7..-3.1),
            ),
            timeZones = setOf("Europe/Madrid"),
            regions = setOf(
                "Catalogne", "Aragon", "Navarre", "Andalousie", "Asturies", "Cantabrie", "Castille-et-León",
                "Communauté de Madrid", "La Rioja", "Communauté valencienne",
            ),
        ),
        "US" to ForeignCountry(
            ranges = listOf(
                Triple("Contiguous United States", 31.0..49.1, -124.8..-67.0),
                Triple("Alaska", 54.0..71.5, -170.0..-129.0),
            ),
            timeZones = setOf(
                "America/Los_Angeles", "America/Denver", "America/Boise", "America/Phoenix", "America/Chicago",
                "America/New_York", "America/Detroit", "America/Anchorage",
            ),
            regions = setOf(
                "Alaska", "Arizona", "Californie", "Colorado", "Idaho", "Maine", "Massachusetts", "Michigan", "Minnesota",
                "Montana", "Nevada", "New Hampshire", "New York", "Nouveau-Mexique", "Oregon", "Pennsylvanie",
                "Utah", "Vermont", "Virginie-Occidentale", "Washington", "Wisconsin", "Wyoming", "Caroline du Nord",
            ),
        ),
        "JP" to ForeignCountry(
            ranges = listOf(Triple("Hokkaidō", 41.3..45.6, 139.3..145.9), Triple("Honshū", 34.5..41.6, 132.0..142.1)),
            timeZones = setOf("Asia/Tokyo"),
            regions = setOf(
                "Hokkaidō", "Aomori", "Iwate", "Akita", "Yamagata", "Miyagi", "Fukushima", "Niigata", "Gunma", "Tochigi",
                "Nagano", "Gifu", "Yamanashi", "Toyama", "Ishikawa", "Fukui", "Hyōgo", "Tottori", "Hiroshima",
            ),
        ),
    )

    /** Every country the catalogue may hold. */
    val countries: Set<String>
        get() = foreignCountries.keys + "FR"

    /** Resorts catalogued before the webcam cap, which keep their views. */
    internal val resortsAboveTheCap: Set<String> = setOf("les-saisies", "les-7-laux")

    /**
     * Everything wrong with the catalogue's ski areas, in words; empty when they
     * are fit to show. Each area has a unique ID, a name and at least two member
     * resorts, all catalogued, and a resort belongs to one area at most, so its
     * screen has one neighbours section.
     */
    fun problems(skiAreas: List<SkiArea>, resorts: List<Resort>): List<String> {
        val problems = mutableListOf<String>()
        val resortIDs = resorts.map { it.id }.toSet()
        val areaIDs = mutableSetOf<String>()
        val areaOfResort = mutableMapOf<String, String>()
        for (area in skiAreas) {
            fun check(condition: Boolean, problem: () -> String) {
                if (!condition) problems += "ski area ${area.id}: ${problem()}"
            }
            check(areaIDs.add(area.id)) { "duplicate ID" }
            check(area.name.isNotBlank()) { "no name" }
            check(area.resortIDs.toSet().size == area.resortIDs.size) { "a resort is listed twice" }
            check(area.resortIDs.toSet().size >= 2) { "fewer than two resorts" }
            for (id in area.resortIDs) {
                check(id in resortIDs) { "unknown resort $id" }
                val other = areaOfResort[id]
                if (other != null && other != area.id) check(false) { "$id is already in $other" }
                areaOfResort[id] = area.id
            }
        }
        return problems
    }

    /** Everything wrong with [resort], in words; empty when it is fit to show. */
    fun problems(resort: Resort): List<String> {
        val problems = mutableListOf<String>()
        fun check(condition: Boolean, problem: () -> String) {
            if (!condition) problems += "${resort.id}: ${problem()}"
        }

        val foreign = CatalogRules.foreignCountries[resort.country]
        if (resort.country == "FR") {
            check(mountainRanges.any { (_, latitude, longitude) -> resort.latitude in latitude && resort.longitude in longitude }) {
                "outside the French mountains"
            }
            check(resort.region in regionsWithBulletin || resort.region in regionsWithoutBulletin) { "region ${resort.region}" }
            check(resort.timeZoneIdentifier == "Europe/Paris") { "time zone ${resort.timeZoneIdentifier}" }

            // The massif picks the bulletin the snow depth is read from, so a typo
            // would give a resort another valley's snow. The Jura box overlaps the
            // Alps one, so the rule follows the département.
            resort.avalancheMassif?.let { massif ->
                val alps = 1..23
                val pyrenees = 64..74
                check(resort.region !in regionsWithoutBulletin) { "massif $massif outside every bulletin massif" }
                val inPyrenees = resort.latitude < 43.3
                check(if (inPyrenees) massif in pyrenees else massif in alps) { "massif $massif is in the other range" }
            }
        } else if (foreign != null) {
            check(foreign.ranges.any { (_, latitude, longitude) -> resort.latitude in latitude && resort.longitude in longitude }) {
                "outside the mountains of ${resort.country}"
            }
            check(resort.region in foreign.regions) { "region ${resort.region}" }
            check(resort.timeZoneIdentifier in foreign.timeZones) { "time zone ${resort.timeZoneIdentifier}" }
            // Météo-France's massifs stop at the border.
            check(resort.avalancheMassif == null) { "massif outside France" }
        } else {
            problems += "${resort.id}: country ${resort.country}"
        }

        // Altitudes feed the forecast request.
        // Hokkaidō's bases start near the sea (Kamui Ski Links at 150 m), hence the low bound.
        resort.villageAltitude?.let { check(it in 100..4900) { "village altitude $it" } }
        resort.summitAltitude?.let { check(it in 100..4900) { "summit altitude $it" } }
        val village = resort.villageAltitude
        val summit = resort.summitAltitude
        if (village != null && summit != null) check(summit > village) { "summit below village" }

        // Season dates are typed by hand; a swapped day and month or a wrong
        // year would announce an opening in the summer. Day ranges are
        // guaranteed by `LocalDate`, which refuses an impossible day.
        resort.season?.let { season ->
            val opening = season.opening
            check(opening.monthValue >= 10 || opening.monthValue == 1) { "opens in month ${opening.monthValue}" }
            season.closing?.let { closing ->
                check(closing.monthValue in 3..6) { "closes in month ${closing.monthValue}" }
                val seasonYear = if (opening.monthValue == 1) opening.year else opening.year + 1
                check(closing.year == seasonYear) { "closes in ${closing.year}" }
            }
            check(season.sourceURL.startsWith("https://")) { "season source is not https" }
        }

        // Drivers are sent to the car park.
        resort.parking?.let { parking ->
            val distance = resort.distanceFrom(parking.latitude, parking.longitude)
            check(distance <= 3000) { "car park is ${distance.toInt()} m from the resort centre" }
            check(parking.name?.isNotEmpty() ?: true) { "car park has an empty name" }
        }

        resort.liveVideoURL?.let { url ->
            val uri = runCatching { java.net.URI(url) }.getOrNull()
            check(uri?.scheme == "https" && uri.host == "www.youtube.com") { "live video $url" }
            check(uri?.path?.let { it.startsWith("/@") && it.endsWith("/live") } == true) { "live video $url" }
        }

        // Links only, a few at most, each named.
        resort.localForecasts?.let { forecasts ->
            check(forecasts.isNotEmpty() && forecasts.size <= 3) { "${forecasts.size} local forecasts" }
            check(forecasts.map { it.url }.toSet().size == forecasts.size) { "duplicate local forecast" }
            for (forecast in forecasts) {
                val uri = runCatching { java.net.URI(forecast.url) }.getOrNull()
                check(uri?.scheme == "https" && uri.host != null) { "local forecast ${forecast.url}" }
                check(forecast.name.isNotBlank()) { "local forecast has no name" }
            }
        }

        // Shown with its credit; the licence must allow reuse without asking.
        resort.photo?.let { photo ->
            val image = runCatching { java.net.URI(photo.imageURL) }.getOrNull()
            val source = runCatching { java.net.URI(photo.sourceURL) }.getOrNull()
            val deed = photo.licenseURL?.let { runCatching { java.net.URI(it) }.getOrNull() }
            check(photo.hasAllowedLicense) { "photo licence ${photo.license}" }
            check(image?.scheme == "https" && image.host == "upload.wikimedia.org") { "photo ${photo.imageURL}" }
            check(source?.scheme == "https" && source.host == "commons.wikimedia.org") { "photo source ${photo.sourceURL}" }
            check(photo.author.isNotBlank()) { "photo has no author" }
            check(photo.license == "Public domain" || deed?.scheme == "https") { "photo licence has no deed" }
        }

        check(resort.webcams.map { it.id }.toSet().size == resort.webcams.size) { "duplicate webcam IDs" }
        for (webcam in resort.webcams) {
            check(webcam.resortID == resort.id) { "${webcam.id} belongs to ${webcam.resortID}" }
            check(webcam.id.startsWith("${resort.id}.")) { "${webcam.id} is not prefixed by the resort" }
            check(webcam.provider != WebcamProviderType.UNKNOWN) { "${webcam.id} has an unknown provider" }
            if (webcam.provider == WebcamProviderType.WEBCAM_HD) {
                check(webcam.snapshotURL != null && webcam.thumbnailURL != null) { "${webcam.id} lacks its Webcam HD images" }
            }
        }
        if (resort.id !in resortsAboveTheCap) {
            check(ownViews(resort) <= 4) { "too many webcams of its own" }
            check(resort.webcams.size <= 8) { "too many webcams" }
        }
        return problems
    }

    /**
     * Four views of the resort's own, plus up to two per attached village
     * ("Vaujany - Sommet 2800" on Alpe d'Huez), eight at most. A village view is
     * one whose name starts with one of the resort's alternate names followed by
     * " - ". Beyond two, a village's views count as the resort's own: a sector
     * named the same way ("La Mongie - Village" on Grand Tourmalet) is part of
     * the resort, not an attached village.
     */
    internal fun ownViews(resort: Resort): Int {
        val villages = resort.alternateNames.orEmpty()
        val villageOfEachView = resort.webcams.mapNotNull { webcam ->
            villages.firstOrNull { webcam.name.searchFolded().startsWith(it.searchFolded() + " - ") }
        }
        val villageViews = villageOfEachView.groupingBy { it.searchFolded() }.eachCount().values.sumOf { minOf(it, 2) }
        return resort.webcams.size - villageViews
    }
}

/** What a resort outside France must satisfy in its country. Port of `ForeignCountry`. */
data class ForeignCountry(
    /**
     * Where its resorts lie, generously: catches swapped or mistyped coordinates,
     * not a resort a few kilometres over a border.
     */
    val ranges: List<Triple<String, ClosedFloatingPointRange<Double>, ClosedFloatingPointRange<Double>>>,
    /** The IANA zones its resorts may use. */
    val timeZones: Set<String>,
    /** Cantons, regions, states or parishes as French speakers write them: "Valais", "Tyrol", "Colorado". */
    val regions: Set<String>,
)
