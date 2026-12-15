# Feature status

Statuses: Not started · In progress · Blocked · Implemented · Tested · Verified (on a physical device with real campus data)

| Feature | Status | Notes |
|---|---|---|
| Graph routing (A*), alternatives, accessible filter | Tested | Unit tests in `:core` |
| Turn-by-turn instruction generation | Tested | Unit tests |
| Deviation detection / reroute logic | Tested | Unit tests; reroute wiring emulator-tested only |
| Fuzzy search with aliases | Tested | Unit tests |
| Campus data validation | Tested | `Campus.validate()` |
| Interactive map (MapLibre, offline layers) | Implemented | Emulator check pending |
| GPS tracking, accuracy indicator, compass | Implemented | Needs physical device |
| Voice guidance (TTS), mute, repeat | Implemented | Needs device audio check |
| QR indoor positioning | Implemented | Needs printed QR codes at surveyed spots |
| Floor-wise maps / indoor routing | Implemented | Works on fixture only |
| Favourites, recents, settings, dark mode | Implemented | |
| 360° tour | Blocked | `campustour.sece.ac.in` returned HTTP 403 to automated fetch; opens externally via per-building `tourUrl` |
| **Real SECE campus data** | **Blocked** | Needs building/entrance coordinates, path survey, floor plans |
| Offline map | Implemented | Campus layers fully offline; OSM background needs internet and is optional |
| Physical-device GPS verification | Blocked | Needs a phone on campus |
