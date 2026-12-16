# Proof North (Android)

A compass that points to the nearest liquor store and shows how far away it is. Nothing else. *Proof* for alcohol strength, *North* for the compass.

- **Distance**: Auto (m below 1 km, then km), or fixed ft / m / km. Use the selector, or tap the number to cycle. The choice is saved.
- **Compass**: a real compass card that turns with the phone (N always points north), plus a needle pointing at the store. The needle turns green and the phone vibrates when you face the store (within ±10°). Corrected from magnetic to true north on the device.
- **Offline**: location comes from the built-in GPS through Android's `LocationManager`, with no Google Play services and no network. Stores downloaded while online are saved on the phone, so the nearest store, distance and direction all keep working with no signal.

## How it works

| Piece | File |
|---|---|
| GPS (GPS + network providers, picks the best fix) | `sensors/LocationTracker.kt` |
| Compass (rotation-vector sensor, accel+mag fallback, works flat or upright) | `sensors/CompassSensor.kt` |
| Store lookup: OpenStreetMap `shop=alcohol`/`shop=wine` through the Overpass API, no key needed | `data/OverpassClient.kt` |
| Offline cache (JSON in app storage) and "is this really the nearest?" coverage check | `data/StoreRepository.kt`, `data/Store.kt` |
| Distance formatting | `util/DistanceFormatter.kt` |
| UI (Jetpack Compose) | `ui/CompassScreen.kt`, `ui/CompassDial.kt` |

Store search: 10 km around you, widening to 30 km and then 80 km if nothing is found. It re-downloads when you move outside the saved area or the data is more than 7 days old. Offline, if you are outside the saved area, the app warns that a closer store might exist.

## Build

Requires JDK 17 and Android SDK 35 (or just Android Studio). Point `local.properties` at your SDK: `sdk.dir=C\:\\path\\to\\Android\\Sdk`.

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
.\gradlew.bat testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Or open the folder in Android Studio and press Run.

> If the JDK fails with "Unable to establish loopback connection" on Windows, set
> `$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=<a writable folder>"` and retry.

## Install on a phone

Copy `app-debug.apk` to the phone and open it (allow "install unknown apps"), or use USB debugging:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Data

Store data © OpenStreetMap contributors, ODbL. Coverage depends on what is mapped in OSM for your area.
