package app.nightstand.data

import app.nightstand.i18n.T

data class City(val name: String, val zone: String, val lat: Double, val lon: Double) {
    /** The name to show: stored in English so settings survive a language change. */
    val label: String get() = T(name)
}

object Cities {
    val all: List<City> = listOf(
        City("Honolulu", "Pacific/Honolulu", 21.31, -157.86),
        City("Anchorage", "America/Anchorage", 61.22, -149.90),
        City("Los Angeles", "America/Los_Angeles", 34.05, -118.24),
        City("San Francisco", "America/Los_Angeles", 37.77, -122.42),
        City("Denver", "America/Denver", 39.74, -104.99),
        City("Chicago", "America/Chicago", 41.88, -87.63),
        City("Mexico City", "America/Mexico_City", 19.43, -99.13),
        City("Toronto", "America/Toronto", 43.65, -79.38),
        City("New York", "America/New_York", 40.71, -74.01),
        City("São Paulo", "America/Sao_Paulo", -23.55, -46.63),
        City("Buenos Aires", "America/Argentina/Buenos_Aires", -34.60, -58.38),
        City("Reykjavík", "Atlantic/Reykjavik", 64.15, -21.94),
        City("London", "Europe/London", 51.51, -0.13),
        City("Lisbon", "Europe/Lisbon", 38.72, -9.14),
        City("Madrid", "Europe/Madrid", 40.42, -3.70),
        City("Paris", "Europe/Paris", 48.86, 2.35),
        City("Berlin", "Europe/Berlin", 52.52, 13.40),
        City("Rome", "Europe/Rome", 41.90, 12.50),
        City("Stockholm", "Europe/Stockholm", 59.33, 18.07),
        City("Athens", "Europe/Athens", 37.98, 23.73),
        City("Istanbul", "Europe/Istanbul", 41.01, 28.98),
        City("Moscow", "Europe/Moscow", 55.76, 37.62),
        City("Cairo", "Africa/Cairo", 30.04, 31.24),
        City("Lagos", "Africa/Lagos", 6.52, 3.38),
        City("Nairobi", "Africa/Nairobi", -1.29, 36.82),
        City("Johannesburg", "Africa/Johannesburg", -26.20, 28.05),
        City("Riyadh", "Asia/Riyadh", 24.71, 46.68),
        City("Dubai", "Asia/Dubai", 25.20, 55.27),
        City("Tehran", "Asia/Tehran", 35.69, 51.39),
        City("Karachi", "Asia/Karachi", 24.86, 67.01),
        City("Delhi", "Asia/Kolkata", 28.61, 77.21),
        City("Mumbai", "Asia/Kolkata", 19.08, 72.88),
        City("Colombo", "Asia/Colombo", 6.93, 79.86),
        City("Kathmandu", "Asia/Kathmandu", 27.72, 85.32),
        City("Dhaka", "Asia/Dhaka", 23.81, 90.41),
        City("Bangkok", "Asia/Bangkok", 13.76, 100.50),
        City("Jakarta", "Asia/Jakarta", -6.21, 106.85),
        City("Kuala Lumpur", "Asia/Kuala_Lumpur", 3.14, 101.69),
        City("Singapore", "Asia/Singapore", 1.35, 103.82),
        City("Hong Kong", "Asia/Hong_Kong", 22.32, 114.17),
        City("Manila", "Asia/Manila", 14.60, 120.98),
        City("Taipei", "Asia/Taipei", 25.03, 121.57),
        City("Shanghai", "Asia/Shanghai", 31.23, 121.47),
        City("Beijing", "Asia/Shanghai", 39.90, 116.41),
        City("Seoul", "Asia/Seoul", 37.57, 126.98),
        City("Tokyo", "Asia/Tokyo", 35.68, 139.69),
        City("Perth", "Australia/Perth", -31.95, 115.86),
        City("Melbourne", "Australia/Melbourne", -37.81, 144.96),
        City("Sydney", "Australia/Sydney", -33.87, 151.21),
        City("Auckland", "Pacific/Auckland", -36.85, 174.76),
    )

    fun byName(name: String): City? = all.firstOrNull { it.name == name }

    /** "Search" matching in the picker, so typing 伦敦 finds London. */
    fun search(query: String): List<City> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return all.filter { it.name.contains(q, ignoreCase = true) || it.label.contains(q) }
    }
}
