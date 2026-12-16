package app.liquorcompass.ui

import android.app.Application
import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.SensorManager
import android.location.Location
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.liquorcompass.data.Store
import app.liquorcompass.data.StoreCache
import app.liquorcompass.data.StoreRepository
import app.liquorcompass.data.covers
import app.liquorcompass.data.nearestTo
import app.liquorcompass.sensors.CompassReading
import app.liquorcompass.sensors.CompassSensor
import app.liquorcompass.sensors.LocationTracker
import app.liquorcompass.sensors.NetworkMonitor
import app.liquorcompass.util.DistanceUnit
import app.liquorcompass.util.Geo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val permissionGranted: Boolean = false,
    val locationEnabled: Boolean = true,
    val hasFix: Boolean = false,
    val accuracyM: Float? = null,
    /** Device heading relative to TRUE north. */
    val headingDeg: Float? = null,
    val compassAvailable: Boolean = true,
    val needsCalibration: Boolean = false,
    val store: Store? = null,
    val distanceM: Double? = null,
    /** True bearing from the user to the store. */
    val bearingDeg: Float? = null,
    val unit: DistanceUnit = DistanceUnit.AUTO,
    val online: Boolean = true,
    val loading: Boolean = false,
    val message: String? = null,
    val cachedCount: Int = 0,
    val cacheLoaded: Boolean = false,
    /** Offline outside the downloaded area: a closer store might exist. */
    val mayNotBeNearest: Boolean = false,
    /** Searched the maximum radius around here and found nothing. */
    val searchedEmpty: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CompassViewModel(app: Application) : AndroidViewModel(app) {
    private val tracker = LocationTracker(app)
    private val compass = CompassSensor(app)
    private val network = NetworkMonitor(app)
    private val repo = StoreRepository(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val permissionGranted = MutableStateFlow(tracker.hasPermission())
    private val locationEnabled = MutableStateFlow(tracker.isLocationEnabled())
    private val unit = MutableStateFlow(DistanceUnit.fromKey(prefs.getString(KEY_UNIT, null)))
    private val fetchStatus = MutableStateFlow(FetchStatus())
    private val online = MutableStateFlow(network.isOnlineNow())

    private var lastLocation: Location? = null
    private var refreshJob: Job? = null
    private var lastAttemptAt = 0L
    private var lastAttemptFailed = false

    private data class FetchStatus(val loading: Boolean = false, val message: String? = null)

    private data class Position(
        val location: Location?,
        val declination: Float,
        val store: Store?,
        val distanceM: Double?,
        val bearingDeg: Float?,
        val covered: Boolean,
        val cachedCount: Int,
        val cacheLoaded: Boolean,
    )

    private data class Env(
        val permission: Boolean,
        val locationOn: Boolean,
        val unit: DistanceUnit,
        val fetch: FetchStatus,
        val online: Boolean,
    )

    private val locationFlow: Flow<Location?> = permissionGranted
        .flatMapLatest { granted -> if (granted) tracker.updates() else flowOf(null) }
        .onEach { loc ->
            lastLocation = loc
            if (loc != null) maybeRefresh(loc, force = false)
        }

    private val onlineFlow: Flow<Boolean> = network.onlineUpdates()
        .onEach { isOnline ->
            online.value = isOnline
            if (isOnline) lastLocation?.let { maybeRefresh(it, force = false) }
        }

    // Recomputed once per GPS fix, not on every compass tick.
    private val positionFlow: Flow<Position> =
        combine(locationFlow.onStart { emit(null) }, repo.cache, repo.loaded, ::buildPosition)

    private val headingFlow: Flow<CompassReading?> = compass.readings()

    private val envFlow: Flow<Env> = combine(
        permissionGranted, locationEnabled, unit, fetchStatus, onlineFlow.onStart { emit(online.value) }, ::Env,
    )

    val uiState: StateFlow<UiState> =
        combine(positionFlow, headingFlow.onStart { emit(null) }, envFlow, ::toUi)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                UiState(permissionGranted = permissionGranted.value, unit = unit.value),
            )

    init {
        viewModelScope.launch {
            repo.load()
            lastLocation?.let { maybeRefresh(it, force = false) }
        }
    }

    fun onResume() {
        permissionGranted.value = tracker.hasPermission()
        locationEnabled.value = tracker.isLocationEnabled()
    }

    fun onPermissionResult(granted: Boolean) {
        permissionGranted.value = granted || tracker.hasPermission()
        locationEnabled.value = tracker.isLocationEnabled()
    }

    fun setUnit(newUnit: DistanceUnit) {
        unit.value = newUnit
        prefs.edit().putString(KEY_UNIT, newUnit.name).apply()
    }

    fun cycleUnit() = setUnit(unit.value.next())

    fun refresh() {
        val loc = lastLocation
        if (loc == null) {
            fetchStatus.update { it.copy(message = "Waiting for a GPS fix…") }
            return
        }
        maybeRefresh(loc, force = true)
    }

    private fun maybeRefresh(loc: Location, force: Boolean) {
        if (refreshJob?.isActive == true || !repo.loaded.value) return
        if (!online.value) {
            if (force) fetchStatus.update { it.copy(message = "You're offline. Showing saved stores.") }
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!force) {
            val cooldown = if (lastAttemptFailed) RETRY_AFTER_FAILURE_MS else MIN_REFRESH_INTERVAL_MS
            if (lastAttemptAt != 0L && now - lastAttemptAt < cooldown) return
            if (repo.isUpToDateFor(loc.latitude, loc.longitude)) return
        }
        lastAttemptAt = now
        refreshJob = viewModelScope.launch {
            fetchStatus.value = FetchStatus(loading = true)
            fetchStatus.value = try {
                repo.refreshAround(loc.latitude, loc.longitude)
                lastAttemptFailed = false
                FetchStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastAttemptFailed = true
                FetchStatus(message = "Couldn't update stores. Using saved data.")
            }
        }
    }

    private fun buildPosition(loc: Location?, cache: StoreCache, loaded: Boolean): Position {
        if (loc == null) return Position(null, 0f, null, null, null, false, cache.stores.size, loaded)
        val nearest = cache.nearestTo(loc.latitude, loc.longitude)
        val covered = cache.covers(loc.latitude, loc.longitude, nearest?.second, StoreRepository.MAX_RADIUS_M)
        // Converts the magnetometer's magnetic heading to true north, from an on-device model (no network).
        val declination = GeomagneticField(
            loc.latitude.toFloat(),
            loc.longitude.toFloat(),
            if (loc.hasAltitude()) loc.altitude.toFloat() else 0f,
            System.currentTimeMillis(),
        ).declination
        val bearing = nearest?.let { (s, _) ->
            Geo.initialBearing(loc.latitude, loc.longitude, s.lat, s.lon).toFloat()
        }
        return Position(loc, declination, nearest?.first, nearest?.second, bearing, covered, cache.stores.size, loaded)
    }

    private fun toUi(pos: Position, reading: CompassReading?, env: Env): UiState {
        val loc = pos.location
        val heading = when {
            reading != null -> Geo.normalize(reading.azimuth + pos.declination)
            // No magnetometer: fall back to GPS course while walking.
            loc != null && loc.hasBearing() && loc.hasSpeed() && loc.speed > 1f -> loc.bearing
            else -> null
        }
        return UiState(
            permissionGranted = env.permission,
            locationEnabled = env.locationOn,
            hasFix = loc != null,
            accuracyM = loc?.takeIf { it.hasAccuracy() }?.accuracy,
            headingDeg = heading,
            compassAvailable = compass.isAvailable,
            needsCalibration = reading != null && reading.accuracy in 0..SensorManager.SENSOR_STATUS_ACCURACY_LOW,
            store = pos.store,
            distanceM = pos.distanceM,
            bearingDeg = pos.bearingDeg,
            unit = env.unit,
            online = env.online,
            loading = env.fetch.loading,
            message = env.fetch.message,
            cachedCount = pos.cachedCount,
            cacheLoaded = pos.cacheLoaded,
            mayNotBeNearest = pos.store != null && !pos.covered,
            searchedEmpty = loc != null && pos.store == null && pos.covered,
        )
    }

    private companion object {
        const val KEY_UNIT = "distance_unit"
        const val MIN_REFRESH_INTERVAL_MS = 60_000L
        const val RETRY_AFTER_FAILURE_MS = 30_000L
    }
}
