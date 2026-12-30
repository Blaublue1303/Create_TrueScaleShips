# Create: True Scale Ships

Client-side NeoForge mod for Minecraft 1.21.1. It shows the vehicles of **Create Aeronautics: Automated Logistics** on **JourneyMap** or **Xaero's World Map and Minimap** in their real size, shape and rotation, like Create's trains, instead of one fixed-size icon.

- Fullscreen map: a top-down picture of the ship, scaled with the map, with name and a tooltip (speed, direction, height, distance, size).
- Minimap: the real shape as coloured outline (JourneyMap) or as picture (Xaero).
- Ship list: a button on the map opens a list of all ships; a click moves the map there and follows the ship, the eye (or a right-click) hides it. Sorted by name or distance.
- A click on a ship on the map follows it as well. A golden trail shows where it came from.
- Arrival: the tooltip of a moving ship shows its next station, the way left and about how long it takes. Automated Logistics does not send this to clients, so it is estimated from the recorded routes you can see and the ship's speed.
- Routes: the recorded routes of Automated Logistics on the fullscreen map, switched with a button at the top left of the map (next to Create's train map button). Shown are the routes Automated Logistics lets you see in its logistics terminal preview (your own, and your team's depending on its settings). With stations, direction arrows and one colour per ship.
- Ships you are far away from keep the shape they had when you last saw them; the position comes from the server.

Client only, servers do not need it. Made with AI assistance (Claude by Anthropic).

## Requirements

| Mod | Versions |
|---|---|
| NeoForge | 21.1.219 or newer |
| Create Aeronautics: Automated Logistics | 0.6.0 or newer |
| Sable | 2.0.0 or newer |
| one map mod: JourneyMap | 6.0.0 or newer (1.21.1) |
| or Xaero's World Map and/or Xaero's Minimap | tested with 1.47.0 and 26.6.0 |

With FTB Chunks, Automated Logistics keeps showing its own icons.

## Settings

On the fullscreen map with the wrench button (changes show at once), or in the mod list with a preview. The menus use the textures of the installed Create.

All values, as in `config/truescale_ships-client.toml`:

| Setting | Default | |
|---|---|---|
| `ships.sizeScale` | 1.25 | Ships are drawn this much bigger than they really are, 1.0 = exact |
| `ships.outlineWidth` | 1.5 | Border around each ship in pixels, 0 = none |
| `ships.outlineColor` | #1A1A1A | Border colour |
| `ships.showOnMinimap` | true | Outlines on the minimap; false = the normal icons of Automated Logistics |
| `ships.minPixels` | 3 | Ships smaller than this on a zoomed-out map become a dot of this size, 0 = always exact |
| `ships.unknownIconSize` | 14 | Icon size for ships this client has never been close to |
| `ships.showDirection` | true | Arrow in the direction of travel next to moving ships |
| `ships.showListButton` | true | Button for the ship list on the fullscreen map |
| `ships.listSort` | NAME | Order of the ship list, NAME or DISTANCE (same as a click on its top row) |
| `ships.clickToFollow` | true | A click on a ship on the fullscreen map follows it |
| `ships.trail` | SELECTED | SELECTED = trail of the ship you point at or follow, ALL = of every ship, OFF = none |
| `ships.trailMinutes` | 5 | Minutes of travel the trail shows |
| `ships.hiddenShips` | [] | Ids of the ships hidden with a right-click in the ship list |
| `names.names` | ABOVE | ABOVE the ship, INSIDE the ship, or only on HOVER |
| `names.nameScale` | 0.75 | Text size of the names (minimaps cannot go below 1.0) |
| `routes.showRoutes` | true | Routes on the fullscreen map (same as the button on the map) |
| `routes.routeColors` | PER_SHIP | PER_SHIP = one colour per ship, SINGLE = all routes use `routeColor` |
| `routes.routeColor` | #7CC4FF | Route colour with SINGLE |
| `routes.routeWidth` | 2.0 | Route line width in pixels |
| `routes.routeOpacity` | 1.0 | 1.0 = solid, lower = see-through |
| `routes.routeArrows` | true | Arrows along the routes |
| `routes.stationNames` | true | Station names where there is room |

Remembered shapes are stored in `<instance>/truescale_ships/<transponder id>.nbt`. Deleting the folder is safe.

## Building

```
./gradlew build
```

The jar is in `build/libs/`. In-game test (needs a display, CI uses xvfb):

```
./gradlew runClientTest -Pingame               # JourneyMap
./gradlew runClientTest -Pingame -Pmap=xaero   # Xaero's maps
```

It creates a flat world, builds an 11x5 ship with a transponder, and checks marker, scan, size, rotation, minimap, fullscreen map (screen pixels and tooltip), hidden icons, a route with its tooltip, stations and the on/off button, the ship list, hiding and following a ship, a moving ship (speed, arrival, trail), and the remembered shape. Result in `run-clienttest/truescale-selftest.txt`, screenshots in `run-clienttest/screenshots/`.

## License

MIT, see `LICENSE`.
