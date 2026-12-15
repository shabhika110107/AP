# AP — AccessPath

Offline-first Android campus navigation for Sri Eshwar College of Engineering, Coimbatore.

> **Data status:** the repository currently ships a clearly labelled **test fixture** (`app/src/main/assets/campus.json`). It is not real SECE data. The app shows a warning banner until the dataset is marked `VERIFIED`. See `FEATURE_STATUS.md`.

## Features
Interactive campus map · live GPS with accuracy indicator and compass · fuzzy search with aliases · alternative walking routes · turn-by-turn and voice guidance · automatic rerouting · indoor floors with stairs/lift routing · QR-assisted indoor positioning · accessible (step-free) routing · favourites, recents, dark mode, large text.

## Build
Requires JDK 17+ and the Android SDK (platform 35).
```
./gradlew :core:test            # unit tests
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug/
./gradlew :app:assembleRelease  # needs keystore.properties (see below)
```
Release signing: create `keystore.properties` in the repo root (git-ignored) with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`. Never commit it.

## Install
Enable "install unknown apps", copy the APK to the phone and open it, or `adb install -r app-release.apk`.

## Campus data
Edit `app/src/main/assets/campus.json`: `nodes` (outdoor and per-floor indoor), `edges` (type PATH/ROAD/CORRIDOR/STAIRS/LIFT/RAMP/ENTRANCE, `accessible`, `blocked`), `places`, `buildings` (footprints, floors, `tourUrl`), `qr` anchors. Set `meta.status` to `VERIFIED` only after on-site confirmation. `Campus.validate()` checks references and connectivity.

## QR codes
Print a QR containing the exact `code` string of an entry in `qr` and place it at the surveyed node.

## Docs
`ARCHITECTURE.md`, `FEATURE_STATUS.md`.

## License
To be chosen by the repository owner.
