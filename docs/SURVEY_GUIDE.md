# Campus survey guide (what is needed to replace the fixture)

1. **Outdoor graph nodes**: stand at every gate, entrance, junction, path bend and building door; record latitude/longitude from a phone GPS app (open sky, wait for ±5 m). Give each a short id.
2. **Edges**: list which nodes connect by a real walkable path; note stairs, ramps and gates that close. Mark `accessible` only if verified step-free.
3. **Buildings**: name, floors, footprint corners (optional), lifts/stairs locations per floor.
4. **Indoor nodes per floor**: entrance, corridor junctions, stairs, lifts, each room door. Indoor coordinates may be taken from a floor plan georeferenced to the building footprint.
5. **Places**: official name, common names (aliases), category, node id, floor.
6. **QR anchors**: print a QR containing the `code` string for each anchor in `qr` and fix it at the surveyed spot (entrances, stair landings, corridor ends).

Provide as a spreadsheet (CSV) or photos of floor plans and I will convert them into `campus.json`.
