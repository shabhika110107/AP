# Development log

**v1.0** Core routing, search, tracker, MapLibre UI, QR; emulator-tested.

**v2.0 audit of v1 (user reported GPS failing on a real phone).** Root causes found in code:
1. GPS fixes never expired, so stale positions looked live.
2. No fix arbitration; a coarse network fix could override a good GPS fix.
3. GPS-off was only checked at start.
4. Approximate-only permission was ignored.
5. Location stopped when the screen went off; no foreground service, geofence or notifications.
6. The bundled map was a fixture at fake coordinates, so on the real campus every user appeared far from any path. This alone breaks navigation on a real phone.

Fixes: see CHANGELOG 2.0.0. Fixture data moved to debug-only; production data is empty until real survey data exists.

**Blocked on the user:** real campus data, photos, official tour assets (site returns 403 to automation; not bypassed), physical-device testing.
