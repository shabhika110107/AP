## 2.0.0
- Root-cause GPS rework: fix arbitration, stale/timeout detection, GPS-off and approximate-only handling, lifecycle-safe `LocationHub`, foreground navigation service.
- Campus boundary with hysteresis, OS geofence and arrival notification (needs surveyed boundary).
- Production data is empty until real survey data exists; fixture moved to debug builds only.
- Step-free is now opt-in per verified edge.
- Full UI redesign (Plus Jakarta Sans, navy/ivory/gold, bottom nav, sheets, dark mode).
- Verified-photo cards, panorama viewer, survey tool, GPS status screen, building/floor screen.

# Changelog

## 1.0.0 (unreleased build)
- Routing core (A*, alternatives, accessible filter, turn instructions, deviation tracking, fuzzy search) with 21 unit tests.
- Android app: MapLibre campus map, GPS + compass, search, route selection, active navigation with voice, rerouting, indoor floors, QR positioning, favourites/recents, settings, dark mode, large text.
- Dataset is a synthetic **fixture**; real SECE data is pending.
