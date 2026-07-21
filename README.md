# NC NAV

A functional **Android Auto** navigation app styled after the **Cyberpunk 2077** menu UI.

Navigation is the one Android Auto app category allowed to draw its own map: the host renders
the maneuver card, travel estimate and action strip from templated data, while the app owns the
map surface. NC NAV leans into that split:

- **Car screen** — a `NavigationTemplate` over a custom `SurfaceCallback` renderer
  (`MapRenderer.kt`) that draws the Night City map natively with Canvas: seeded city blocks,
  street grid, district labels, POIs, a glowing animated route, pulsing position chevron,
  blinking destination marker, scanlines, vignette and a periodic glitch jolt. Pan and zoom
  with the usual map gestures; "Re-center" resets the camera. A demo simulator
  (`NavSimulator.kt`) drives the vehicle along the route and feeds live maneuver, distance and
  ETA data into the system chrome and the instrument cluster (`NavigationManager` trip updates).
- **Phone screen** — the original HTML design concept (`concept/index.html`), bundled as an
  asset and shown in a WebView. It shares the same virtual map geometry as the native renderer.

## Project layout

```
concept/index.html                        The HTML/SVG design concept (also the phone UI asset)
app/src/main/java/com/mikemoffit/ncnav/
  MainActivity.kt                         Phone screen (WebView of the concept)
  car/NcNavCarAppService.kt               CarAppService + Session entry point
  car/NavScreen.kt                        NavigationTemplate + trip updates
  car/MapRenderer.kt                      Canvas port of the concept map (the fun part)
  car/NavSimulator.kt                     Simulated route/vehicle state
```

## Build

Open in Android Studio (or run `./gradlew assembleDebug`) with an Android SDK for API 34.
The only direct dependency is `androidx.car.app:app:1.4.0`. Min SDK 26.

## Run it in the car UI

Easiest is Google's **Desktop Head Unit (DHU)**:

1. Install the app on your phone (`./gradlew installDebug`).
2. In the Android Auto app on the phone: enable Developer settings (tap the version row
   10 times), then **Start head unit server**, and allow **Unknown sources** so the sideloaded
   app appears.
3. On your computer: install the DHU from the SDK manager (`extras;google;auto`), then
   `adb forward tcp:5277 tcp:5277` and launch `desktop-head-unit`.
4. NC NAV shows up in the head unit's launcher; opening it starts the demo drive to Afterlife.

In a real car the same developer-mode + unknown-sources setup applies. Distribution through
Play would additionally require the navigation app review track — this project is a concept
and uses `HostValidator.ALLOW_ALL_HOSTS_VALIDATOR`, which should be locked down first.

## Design notes

Everything on the map layer uses the concept's 1280x720 virtual coordinate space, so the SVG
concept and the Canvas renderer stay pixel-comparable: cyber-yellow `#FCEE0A` route and
accents, cyan `#5EF6FF` HUD lines on near-black `#050709`, chamfered panels, mono microtext.
System-drawn chrome (maneuver card, ETA) is themed as far as the API allows via `CarColor`.
