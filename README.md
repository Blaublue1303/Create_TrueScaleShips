# Create: True Scale Ships

Client-side NeoForge mod for Minecraft 1.21.1. It shows the vehicles of **Create Aeronautics: Automated Logistics** on **JourneyMap** in their real size, shape and rotation, like Create's trains, instead of one fixed-size icon.

- Fullscreen map: a top-down picture of the ship, scaled with the map, with name and tooltip.
- Minimap: coloured outlines.
- Routes: the recorded routes of Automated Logistics on the fullscreen map, switched with a button at the top left of the map (next to Create's train map button). Shown are the routes Automated Logistics lets you see in its logistics terminal preview (your own, and your team's depending on its settings).
- Ships you are far away from keep the shape they had when you last saw them; the position comes from the server.

Client only, servers do not need it. Made with AI assistance (Claude by Anthropic).

## Requirements

| Mod | Versions |
|---|---|
| NeoForge | 21.1.219 or newer |
| Create Aeronautics: Automated Logistics | 0.6.0 or newer |
| Sable | 2.0.0 or newer |
| JourneyMap | 6.0.0 or newer (1.21.1) |

## Settings

`config/truescale_ships-client.toml` or in the mod list:

| Setting | Default | |
|---|---|---|
| `ships.sizeScale` | 1.25 | Ships are drawn this much bigger than they really are, 1.0 = exact |
| `ships.outlineWidth` | 1.5 | Border around each ship in pixels, 0 = none |
| `ships.outlineColor` | #1A1A1A | Border colour |
| `ships.showOnMinimap` | true | Outlines on the minimap; false = the normal icons of Automated Logistics |
| `ships.minPixels` | 3 | Ships smaller than this on a zoomed-out map become a dot of this size, 0 = always exact |
| `ships.unknownIconSize` | 14 | Icon size for ships this client has never been close to |
| `names.names` | ABOVE | ABOVE the ship, INSIDE the ship, or only on HOVER |
| `names.nameScale` | 0.75 | Text size of the names (the minimap cannot go below 1.0) |
| `routes.showRoutes` | true | Routes on the fullscreen map (same as the button on the map) |
| `routes.routeColor` | #7CC4FF | Route colour |
| `routes.routeWidth` | 2.0 | Route line width in pixels |

Remembered shapes are stored in `<instance>/truescale_ships/<transponder id>.nbt`. Deleting the folder is safe.

## Building

```
./gradlew build
```

The jar is in `build/libs/`. In-game test (needs a display, CI uses xvfb):

```
./gradlew runClientTest -Pingame
```

It creates a flat world, builds an 11x5 ship with a transponder, and checks marker, scan, size, rotation, minimap, fullscreen map (screen pixels and tooltip), hidden icons, a route with its tooltip and the on/off button, and the remembered shape. Result in `run-clienttest/truescale-selftest.txt`, screenshots in `run-clienttest/screenshots/`.

## License

MIT, see `LICENSE`.
