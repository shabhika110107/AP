# Feature status

Statuses: Not started · In progress · Blocked · Implemented · Tested · Verified (on a physical device with real campus data)

| Feature | Status | Notes |
|---|---|---|
| Graph routing (A*), alternatives, accessible filter | Tested | Unit tests in `:core` |
| Turn-by-turn instruction generation | Tested | Unit tests |
| Deviation detection / reroute logic | Tested (emulator) | Unit tests plus emulator GPS injection: off-route fixes produced a new route |
| Fuzzy search with aliases | Tested | Unit tests |
| Campus data validation | Tested | `Campus.validate()` |
| Interactive map (MapLibre, offline layers) | Tested (emulator) | Renders layers, routes, user dot; debug and signed release builds |
| GPS tracking, accuracy indicator | Tested (emulator) | Real LocationManager fixes via emulator; compass and physical device untested |
| Voice guidance (TTS), mute, repeat | Implemented | Needs device audio check |
| QR indoor positioning | Implemented | Needs printed QR codes at surveyed spots |
| Floor-wise maps / indoor routing | Implemented | Works on fixture only |
| Favourites, recents, settings, dark mode | Implemented | |
| 360° tour | Blocked | `campustour.sece.ac.in` returned HTTP 403 to automated fetch; opens externally via per-building `tourUrl` |
| **Real SECE campus data** | **Blocked** | Needs building/entrance coordinates, path survey, floor plans |
| Offline map | Implemented | Campus layers fully offline; OSM background needs internet and is optional |
| Physical-device GPS verification | Blocked | Needs a phone on campus |

## Emulator test log (Pixel 6 API 35, 2 GB, software GPU)
Onboarding, map, GPS chip, off-campus guard, category chip, details, route + alternatives sheet, navigation banner, progress updates, arrival wording, reroute after noisy off-route fixes, signed release APK launch and route calculation. **Not exercised:** voice audio, QR camera scan, indoor floor switching in the UI, dark mode, accessible toggle UI, 360 link.
