# Contributing

- Run `./gradlew :core:test` before every PR; add tests for routing or search changes.
- Campus data changes (`app/src/main/assets/campus.json`) must be surveyed on site. Do not guess coordinates. Mark `meta.status` as `VERIFIED` only when everything in the file was confirmed.
- Mark an edge `accessible: true` only if you physically verified it is step-free.
- Never commit keystores, `keystore.properties`, or credentials.
