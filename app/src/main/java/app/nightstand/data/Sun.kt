package app.nightstand.data

import app.nightstand.i18n.T

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise / sunset / sun height, using NOAA's published solar equations. */
object Sun {
    data class Times(
        val sunrise: ZonedDateTime?,
        val sunset: ZonedDateTime?,
        val alwaysUp: Boolean,
        val alwaysDown: Boolean,
    )

    private fun fractionalYear(dayOfYear: Int, hour: Double, leap: Boolean): Double =
        2 * PI / (if (leap) 366 else 365) * (dayOfYear - 1 + (hour - 12) / 24)

    private fun eqTime(g: Double): Double =
        229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))

    private fun declination(g: Double): Double =
        0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)

    fun times(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): Times {
        val g = fractionalYear(date.dayOfYear, 12.0, date.isLeapYear)
        val eq = eqTime(g)
        val decl = declination(g)
        val latR = Math.toRadians(lat)
        val cosH = cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl)) - tan(latR) * tan(decl)
        if (cosH > 1) return Times(null, null, alwaysUp = false, alwaysDown = true)
        if (cosH < -1) return Times(null, null, alwaysUp = true, alwaysDown = false)
        val ha = Math.toDegrees(acos(cosH))
        val riseMinutes = 720 - 4 * (lon + ha) - eq
        val setMinutes = 720 - 4 * (lon - ha) - eq
        val base = date.atStartOfDay(ZoneOffset.UTC)
        fun at(minutes: Double) = base.plusSeconds((minutes * 60).roundToLong()).withZoneSameInstant(zone)
        return Times(at(riseMinutes), at(setMinutes), alwaysUp = false, alwaysDown = false)
    }

    /** Height of the sun above the horizon in degrees. */
    fun elevation(instant: Instant, lat: Double, lon: Double): Double {
        val utc = instant.atZone(ZoneOffset.UTC)
        val hour = utc.hour + utc.minute / 60.0 + utc.second / 3600.0
        val g = fractionalYear(utc.dayOfYear, hour, utc.toLocalDate().isLeapYear)
        val eq = eqTime(g)
        val decl = declination(g)
        val trueSolarMinutes = hour * 60 + eq + 4 * lon
        val ha = Math.toRadians(trueSolarMinutes / 4 - 180)
        val latR = Math.toRadians(lat)
        val cosZenith = sin(latR) * sin(decl) + cos(latR) * cos(decl) * cos(ha)
        return 90 - Math.toDegrees(acos(cosZenith.coerceIn(-1.0, 1.0)))
    }

    /** Latitude / longitude (degrees) where the sun is straight overhead right now. */
    fun subsolarPoint(instant: Instant): Pair<Double, Double> {
        val utc = instant.atZone(ZoneOffset.UTC)
        val hour = utc.hour + utc.minute / 60.0 + utc.second / 3600.0
        val g = fractionalYear(utc.dayOfYear, hour, utc.toLocalDate().isLeapYear)
        val eq = eqTime(g)
        val decl = declination(g)
        var lon = -15.0 * (hour - 12.0 + eq / 60.0)
        lon = ((lon + 540.0) % 360.0) - 180.0
        return Math.toDegrees(decl) to lon
    }

    /** Moon phase: 0 = new moon, 0.5 = full moon. */
    fun moonPhase(instant: Instant): Double {
        val synodic = 29.530588853
        val referenceNewMoon = 947_182_440_000L // 2000-01-06 18:14 UTC
        val days = (instant.toEpochMilli() - referenceNewMoon) / 86_400_000.0
        return (((days % synodic) + synodic) % synodic) / synodic
    }

    fun moonPhaseName(phase: Double): String = T(
        when {
            phase < 0.03 || phase > 0.97 -> "New Moon"
            phase < 0.22 -> "Waxing Crescent"
            phase < 0.28 -> "First Quarter"
            phase < 0.47 -> "Waxing Gibbous"
            phase < 0.53 -> "Full Moon"
            phase < 0.72 -> "Waning Gibbous"
            phase < 0.78 -> "Last Quarter"
            else -> "Waning Crescent"
        }
    )
}
