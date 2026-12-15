# Feature status (v2.0.0)

Statuses: Not started · In progress · Blocked · Implemented · Tested (unit/emulator) · Verified (physical device, real campus data).
**Nothing is marked Verified yet.** No physical-device test has been performed by the developer.

| Feature | Status | Notes |
|---|---|---|
| Graph routing (A*), alternatives, step-free filter | Tested (unit) | Unverified edges default to NOT accessible |
| Turn-by-turn instructions, off-route detection, reroute | Tested (unit + emulator injection) | Reroute suppressed while stationary |
| Fix arbitration (stale, weak, coarse vs GPS), GPS states | Tested (unit) | `FixPolicy` |
| Campus boundary OUTSIDE/INSIDE with hysteresis | Tested (unit) | Never claims inside on accuracy worse than 50 m |
| Real device GPS (fused provider, LocationManager fallback) | Implemented | Emulator injection only; **not verified on a phone** |
| OS geofence + arrival notification (background) | Implemented | Needs a surveyed boundary and a real phone entering campus; **not tested** |
| Foreground navigation service | Implemented | Not tested on hardware |
| Redesigned UI (theme, bottom nav, sheets, dark mode, large text) | Tested (emulator) | Onboarding, Explore, outside/inside states checked on emulator |
| GPS status screen with fixes for each failure | Implemented | |
| Real photo cards, panorama pan viewer | Implemented | No photos supplied yet; nothing shown until real media is added |
| QR indoor positioning, floor selector, building screen | Implemented | Needs printed QR codes and indoor data |
| Voice guidance | Implemented | Not audio-verified |
| Survey tool (records averaged real GPS points) | Implemented | Used to build the verified dataset |
| 360° tour | Blocked | Official site returned HTTP 403 to automation (not bypassed). Needs assets from the college/user |
| **Real SECE campus data** | **Blocked** | Production dataset is intentionally empty. Needs boundary, paths, entrances, floors, rooms |
| Offline use | Implemented | Campus layers and photos are packaged; OSM background is optional and needs internet |
| BLE indoor positioning | Not started | Architecture leaves room (`PosSource`) |

## Not exercised at all
Voice audio, QR camera scan, indoor floor switching, dark mode screens, background geofence entry, notification permission flows, weak GPS on a real device, walking route following.

## Fixture vs production
Debug builds bundle a clearly-labelled fake campus (`app/src/debug/assets`). Release builds contain no fake data.
