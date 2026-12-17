# Create: True Scale Ships

Client-side NeoForge mod for Minecraft 1.21.1. It shows the vehicles of **Create Aeronautics: Automated Logistics** on **JourneyMap** in their real size, shape and rotation, like Create's trains, instead of one fixed-size icon.

- Fullscreen map: a top-down picture of the ship, scaled with the map, with name and tooltip.
- Minimap: coloured outlines.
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
| `showNames` | true | Always show ship names; false = only when hovering |
| `showOnMinimap` | true | Outlines on the minimap; false = the normal icons of Automated Logistics |
| `minPixels` | 3 | Ships smaller than this on a zoomed-out map become a dot of this size, 0 = always exact |
| `unknownIconSize` | 14 | Icon size for ships this client has never been close to |

Remembered shapes are stored in `<instance>/truescale_ships/<transponder id>.nbt`. Deleting the folder is safe.

## Building

```
./gradlew build
```

The jar is in `build/libs/`. In-game test (needs a display, CI uses xvfb):

```
./gradlew runClientTest -Pingame
```

It creates a flat world, builds an 11x5 ship with a transponder, and checks marker, scan, size, rotation, minimap, fullscreen map (screen pixels and tooltip), hidden icons and the remembered shape. Result in `run-clienttest/truescale-selftest.txt`, screenshots in `run-clienttest/screenshots/`.

## License

MIT, see `LICENSE`.
