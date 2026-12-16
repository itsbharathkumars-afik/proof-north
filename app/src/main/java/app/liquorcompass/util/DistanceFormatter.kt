package app.liquorcompass.util

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

enum class DistanceUnit(val label: String) {
    AUTO("Auto"),
    FEET("ft"),
    METERS("m"),
    KILOMETERS("km");

    fun next(): DistanceUnit = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): DistanceUnit = entries.firstOrNull { it.name == key } ?: AUTO
    }
}

data class FormattedDistance(val value: String, val unit: String)

/**
 * Formats a distance for the big readout.
 * AUTO shows meters below 1 km and kilometers above. Larger values are rounded more coarsely
 * so normal GPS jitter doesn't make the last digit flicker.
 */
object DistanceFormatter {
    private const val FEET_PER_METER = 3.280839895

    fun format(meters: Double, unit: DistanceUnit, locale: Locale = Locale.getDefault()): FormattedDistance {
        val m = if (meters.isFinite()) meters.coerceAtLeast(0.0) else 0.0
        return when (unit) {
            DistanceUnit.AUTO -> if (roundMeters(m) < 1000) meters(m, locale) else kilometers(m, locale)
            DistanceUnit.FEET -> feet(m, locale)
            DistanceUnit.METERS -> meters(m, locale)
            DistanceUnit.KILOMETERS -> kilometers(m, locale)
        }
    }

    private fun roundMeters(m: Double): Long =
        if (m < 100) m.roundToLong() else (m / 5).roundToLong() * 5

    private fun meters(m: Double, locale: Locale) =
        FormattedDistance(NumberFormat.getIntegerInstance(locale).format(roundMeters(m)), "m")

    private fun feet(m: Double, locale: Locale): FormattedDistance {
        val ft = m * FEET_PER_METER
        val rounded = if (ft < 300) ft.roundToLong() else (ft / 10).roundToLong() * 10
        return FormattedDistance(NumberFormat.getIntegerInstance(locale).format(rounded), "ft")
    }

    private fun kilometers(m: Double, locale: Locale): FormattedDistance {
        val km = m / 1000.0
        val decimals = when {
            km < 10 -> 2
            km < 100 -> 1
            else -> 0
        }
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }
        return FormattedDistance(nf.format(km), "km")
    }
}
