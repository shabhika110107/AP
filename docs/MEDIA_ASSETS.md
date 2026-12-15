# Media assets (photos and 360° scenes)

AccessPath shows **real campus photographs only**. There are no stock images and no generated placeholders.
Media is linked to the verified graph, so a photo appears exactly where it was taken.

## Where files go

```
app/src/main/assets/media/
  entrances/   main-gate.jpg, block-a-entrance.jpg
  stairs/      block-a-stairs-g.jpg
  lifts/       block-a-lift-g.jpg
  corridors/   block-a-g-corridor-1.jpg
  panoramas/   canteen.jpg           (equirectangular or wide strip)
```

Paths in `campus.json` are relative to `assets/media/`, for example `"asset": "entrances/main-gate.jpg"`.

## Linking in `campus.json`

```json
"media": [
  { "id": "m1", "nodeId": "gate", "kind": "ENTRANCE", "asset": "entrances/main-gate.jpg",
    "caption": "Main gate, facing the road", "verified": true, "facing": 90.0 }
],
"tour": [
  { "id": "t1", "title": "Canteen", "asset": "panoramas/canteen.jpg", "nodeId": "cafe", "verified": true }
]
```

- `nodeId` must exist in `nodes`. `Campus.validate()` reports dangling references.
- `kind`: ENTRANCE, STAIRS, LIFT, CORRIDOR, JUNCTION, DESTINATION, LANDMARK, PANORAMA.
- `facing` is the compass bearing the photographer faced (optional).
- Only items with `"verified": true` are ever shown. Unverified items stay hidden.

## Photo guidelines

- Landscape, about 1600 px wide, JPEG quality ~80 (the app downsamples on load).
- One photo per decision point: entrances, each staircase and lift, corridor junctions, destination doors.
- Take it from the walker's eye height, facing the direction of travel.
- Only include media you have the right to ship. The official SECE 360° tour (campustour.sece.ac.in) blocks automated access; its content is **not** copied unless the college provides it.

## Where it appears

- Destination details: hero photo for the place's node.
- Active navigation: a card for the current step's node, so people can recognise what they are approaching.
- Tour tab: panoramas from `tour`, with a draggable flat viewer (not a 3D sphere).
