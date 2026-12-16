package app.liquorcompass.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liquorcompass.data.StoreRepository
import app.liquorcompass.ui.theme.AlignGreen
import app.liquorcompass.ui.theme.Amber
import app.liquorcompass.util.DistanceFormatter
import app.liquorcompass.util.DistanceUnit
import app.liquorcompass.util.Geo
import kotlin.math.abs
import kotlin.math.roundToInt

/** Facing within this many degrees of the store counts as "on target". */
private const val ALIGN_TOLERANCE_DEG = 10f

@Composable
fun CompassScreen(viewModel: CompassViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result -> viewModel.onPermissionResult(result.values.any { it }) }
    val requestPermission = {
        permissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        )
    }

    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    var askedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.permissionGranted) {
        if (!state.permissionGranted && !askedOnce) {
            askedOnce = true
            requestPermission()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StatusBar(state, onRefresh = viewModel::refresh)
            val body = Modifier.weight(1f).fillMaxWidth()
            when {
                !state.permissionGranted -> Prompt(
                    title = "Location needed",
                    text = "Liquor Compass uses your phone's built-in GPS to point you to the nearest " +
                        "liquor store. Your position is only sent to OpenStreetMap's Overpass service " +
                        "to look up nearby stores.",
                    primary = "Allow location" to requestPermission,
                    secondary = "Open app settings" to {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    },
                    modifier = body,
                )
                !state.locationEnabled -> Prompt(
                    title = "Location is turned off",
                    text = "Turn on location so the GPS can find you. No internet is needed for this.",
                    primary = "Turn on location" to {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    },
                    secondary = null,
                    modifier = body,
                )
                else -> CompassContent(
                    state = state,
                    onUnitSelected = viewModel::setUnit,
                    onCycleUnit = viewModel::cycleUnit,
                    modifier = body,
                )
            }
        }
    }
}

@Composable
private fun StatusBar(state: UiState, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StatusPill(
            dot = if (state.online) AlignGreen else Amber,
            text = if (state.online) "Online" else "Offline · GPS only",
        )
        state.accuracyM?.let { acc ->
            Spacer(Modifier.width(8.dp))
            val accText = if (state.unit == DistanceUnit.FEET) {
                "±${(acc * 3.28084f).roundToInt()} ft"
            } else {
                "±${acc.roundToInt()} m"
            }
            StatusPill(
                dot = when {
                    acc <= 15f -> AlignGreen
                    acc <= 50f -> Amber
                    else -> Color(0xFFE5484D)
                },
                text = "GPS $accText",
            )
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (state.loading) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else if (state.permissionGranted) {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh stores")
                }
            }
        }
    }
}

@Composable
private fun StatusPill(dot: Color, text: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CompassContent(
    state: UiState,
    onUnitSelected: (DistanceUnit) -> Unit,
    onCycleUnit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heading = state.headingDeg
    val target = state.bearingDeg
    val aligned = heading != null && target != null && abs(Geo.angleDiff(target, heading)) < ALIGN_TOLERANCE_DEG

    val haptic = LocalHapticFeedback.current
    LaunchedEffect(aligned) {
        if (aligned) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        state.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Text(
            text = heading?.let { "${it.roundToInt() % 360}° ${Geo.cardinal(it)}" } ?: "--°",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )

        CompassDial(
            headingDeg = heading ?: 0f,
            targetBearingDeg = target,
            aligned = aligned,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .weight(1f, fill = false)
                .aspectRatio(1f),
        )

        when {
            !state.compassAvailable -> Hint("This phone has no compass sensor. Walk a few steps and the direction comes from GPS.")
            state.needsCalibration -> Hint("Compass accuracy is low. Wave your phone in a figure-8 to calibrate.")
        }

        DistanceReadout(state, onCycleUnit)

        UnitSelector(state.unit, onUnitSelected)
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = Amber,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

@Composable
private fun DistanceReadout(state: UiState, onCycleUnit: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val store = state.store
        val distance = state.distanceM
        if (store != null && distance != null) {
            val d = DistanceFormatter.format(distance, state.unit)
            Row(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClickLabel = "Change distance unit", onClick = onCycleUnit)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    d.value,
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    d.unit,
                    fontSize = 26.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Text(
                store.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            store.address?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.mayNotBeNearest) {
                Spacer(Modifier.height(4.dp))
                Hint(
                    if (state.online) "Checking for closer stores…"
                    else "Offline: a closer store may exist outside your saved area.",
                )
            }
        } else {
            val (title, detail) = emptyMessage(state)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            detail?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun emptyMessage(s: UiState): Pair<String, String?> = when {
    !s.hasFix -> "Getting GPS fix…" to "Works without internet. Outdoors with a clear sky is fastest."
    !s.cacheLoaded -> "Loading saved stores…" to null
    s.loading -> "Finding liquor stores…" to null
    s.searchedEmpty ->
        "No liquor stores within ${StoreRepository.MAX_RADIUS_M / 1000} km" to "Store data comes from OpenStreetMap."
    !s.online && s.cachedCount == 0 ->
        "No saved stores yet" to "Connect to the internet once and nearby stores are saved for offline use."
    !s.online -> "No saved stores nearby" to "Connect to the internet to download stores for this area."
    else -> "No stores found yet" to "Tap refresh to search again."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitSelector(selected: DistanceUnit, onSelect: (DistanceUnit) -> Unit) {
    val options = DistanceUnit.entries
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, unit ->
            SegmentedButton(
                selected = unit == selected,
                onClick = { onSelect(unit) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(unit.label)
            }
        }
    }
}

@Composable
private fun Prompt(
    title: String,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Amber, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = primary.second) { Text(primary.first) }
        secondary?.let { (label, action) ->
            TextButton(onClick = action) { Text(label) }
        }
    }
}
