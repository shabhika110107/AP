# AP (AccessPath) — Architecture

## Decisions

| Concern | Choice | Why |
|---|---|---|
| App | Native Android, Kotlin, Jetpack Compose (Material 3) | Direct control of GPS, sensors, TTS and camera; best offline behaviour |
| Map | MapLibre Native + our own GeoJSON layers | No API key or per-use cost; works offline; Google Maps rejected (cost, key, no indoor control) |
| Basemap | Optional OpenStreetMap raster (online), off = pure offline vector layers | OSM tiles need internet and attribution; our campus layers never depend on them |
| Routing | On-device A* over a campus graph, in the pure-JVM `:core` module | Offline, unit-testable, no server |
| Alternatives | Iterative edge penalisation, rejects routes >70% overlapping or >1.6× longer | Cheap, gives genuinely different routes |
| Data | One `campus.json` (nodes, edges, places, buildings, QR anchors) with a `status` field | Single source of truth; `validate()` checks structure and connectivity |
| Search | Local ranked search with aliases and Levenshtein typo tolerance | Offline, instant, campus-sized data |
| Indoor positioning | QR anchors at surveyed nodes (ML Kit bundled model, offline) + manual step confirmation | GPS cannot resolve rooms; QR needs no hardware. BLE/Wi-Fi can be added later behind `onQr`-style position setters |
| Backend | None | Nothing needs a server; feedback goes to GitHub issues |
| Voice | Android TextToSpeech | Offline, built in |
| Location | Android `LocationManager` (GPS + network) | Works without Google Play services |

## Modules

- `:core` (pure Kotlin, JUnit tested): `Geo`, `Graph`, `Router`, `Instructions`, `NavigationTracker`, `Search`, `Campus`.
- `:app` (Android): `AppViewModel` (state, navigation loop), `CampusMap` (MapLibre layers), `Ui.kt`/`Screens.kt` (Compose), `Platform.kt` (GPS, compass, TTS, prefs).

## Data truthfulness

`meta.status` is `VERIFIED`, `UNVERIFIED` or `FIXTURE`. Anything other than `VERIFIED` shows a warning banner and is stated on the About screen. The bundled `campus.json` is a **synthetic fixture**; it contains no real SECE coordinates. Accessibility is a per-edge flag and a route is only called accessible if every edge is flagged accessible (stairs are always excluded).

## Navigation behaviour

- Off-route needs 3 consecutive fixes beyond `max(25 m, 2×accuracy)`; one noisy fix never reroutes.
- Rerouting recomputes from the nearest outdoor node. Blocked paths are remembered per session.
- Indoors, GPS fixes with poor accuracy do not override a QR position. Progress is by QR scan or the Next step button.

## Not done / dependent on external data

See `FEATURE_STATUS.md`.
