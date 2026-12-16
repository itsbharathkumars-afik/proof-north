package app.liquorcompass.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Location straight from the platform LocationManager. The GPS provider needs no network
 * and no Google Play services, so this works fully offline.
 */
class LocationTracker(private val context: Context) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun hasPermission(): Boolean =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    fun isLocationEnabled(): Boolean = LocationManagerCompat.isLocationEnabled(lm)

    @SuppressLint("MissingPermission")
    fun updates(): Flow<Location> = callbackFlow {
        var best: Location? = null
        fun offer(loc: Location) {
            if (isBetter(loc, best)) {
                best = loc
                trySend(loc)
            }
        }

        // An explicit object (not a lambda): on Android < 11 the other callbacks are abstract.
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = offer(location)
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in lm.allProviders }

        // Show something right away if the last fix is reasonably fresh.
        providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { ageMs(it) < LAST_KNOWN_MAX_AGE_MS }
            .maxByOrNull { it.elapsedRealtimeNanos }
            ?.let(::offer)

        for (p in providers) {
            runCatching { lm.requestLocationUpdates(p, 1_000L, 0f, listener, Looper.getMainLooper()) }
        }
        awaitClose { lm.removeUpdates(listener) }
    }

    private fun ageMs(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000

    /** Prefer newer fixes, but don't let a coarse network fix replace a recent precise GPS one. */
    private fun isBetter(new: Location, current: Location?): Boolean {
        if (current == null) return true
        val dtMs = (new.elapsedRealtimeNanos - current.elapsedRealtimeNanos) / 1_000_000
        if (dtMs > 10_000) return true
        if (dtMs < -10_000) return false
        val accDelta = new.accuracy - current.accuracy
        if (accDelta <= 0f) return true
        return dtMs > 0 && (new.provider == current.provider || accDelta < 50f)
    }

    private companion object {
        const val LAST_KNOWN_MAX_AGE_MS = 30 * 60 * 1000L
    }
}
