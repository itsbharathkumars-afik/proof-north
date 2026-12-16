package app.liquorcompass

import app.liquorcompass.util.DistanceFormatter
import app.liquorcompass.util.DistanceUnit
import app.liquorcompass.util.FormattedDistance
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DistanceFormatterTest {
    private fun f(m: Double, u: DistanceUnit) = DistanceFormatter.format(m, u, Locale.US)

    @Test fun autoUsesMetersBelowOneKm() {
        assertEquals(FormattedDistance("0", "m"), f(0.0, DistanceUnit.AUTO))
        assertEquals(FormattedDistance("42", "m"), f(42.4, DistanceUnit.AUTO))
        assertEquals(FormattedDistance("525", "m"), f(523.0, DistanceUnit.AUTO))
    }

    @Test fun autoSwitchesToKmWhenRoundingReachesOneKm() {
        assertEquals(FormattedDistance("1.00", "km"), f(998.0, DistanceUnit.AUTO))
        assertEquals(FormattedDistance("1.23", "km"), f(1_234.0, DistanceUnit.AUTO))
        assertEquals(FormattedDistance("15.5", "km"), f(15_500.0, DistanceUnit.AUTO))
        assertEquals(FormattedDistance("250", "km"), f(250_000.0, DistanceUnit.AUTO))
    }

    @Test fun fixedUnits() {
        assertEquals(FormattedDistance("33", "ft"), f(10.0, DistanceUnit.FEET))
        assertEquals(FormattedDistance("330", "ft"), f(100.0, DistanceUnit.FEET))
        assertEquals(FormattedDistance("16,400", "ft"), f(5_000.0, DistanceUnit.FEET))
        assertEquals(FormattedDistance("12,345", "m"), f(12_345.0, DistanceUnit.METERS))
        assertEquals(FormattedDistance("0.05", "km"), f(50.0, DistanceUnit.KILOMETERS))
    }

    @Test fun badInputIsClamped() {
        assertEquals(FormattedDistance("0", "m"), f(-5.0, DistanceUnit.METERS))
        assertEquals(FormattedDistance("0", "m"), f(Double.NaN, DistanceUnit.AUTO))
    }

    @Test fun unitCycleAndPersistenceKey() {
        assertEquals(DistanceUnit.FEET, DistanceUnit.AUTO.next())
        assertEquals(DistanceUnit.AUTO, DistanceUnit.KILOMETERS.next())
        assertEquals(DistanceUnit.METERS, DistanceUnit.fromKey("METERS"))
        assertEquals(DistanceUnit.AUTO, DistanceUnit.fromKey("garbage"))
    }
}
