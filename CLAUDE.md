# Context for new sessions: Create: True Scale Ships

Client-only NeoForge 1.21.1 mod (mod id `truescale_ships`, package `io.github.blaublue1303.truescaleships`, MIT). Draws the vehicles of Create Aeronautics: Automated Logistics (AAL) on JourneyMap and (since 2.0.0) Xaero's maps in true size, shape and rotation. Owner: Daniel (GitHub `Blaublue1303`), writes German, often by voice input. Answer in German, simply.

## How it works
- Markers: `ShipMapClientState.markers()` (AAL, sent by the server every 10 ticks, new list each time). Position = world position of the transponder block (`SableSubLevelVehicleController.position()`); idle ships never seen live may report a plot position, `ShipTracker.inWorld` projects it out.
- Live ships: every second `ShipTracker.findLoadedShips` searches Sable client sub-levels for `ShipTransponderBlockEntity` (its `transponderId` is in the update tag). `ShapeScanner` scans top-down over several ticks; `TrackedShip` keeps live pose or remembered `Snapshot` (saved in `<game dir>/truescale_ships/<id>.nbt`).
- Map mods are optional; check `MapMods.*` before touching their classes. Each fullscreen map builds a `MapView` (centre, scale, mouse, mover) and calls `FullscreenRenderer.render`: `JourneyMapShips` (`FullscreenRenderEvent`), `XaeroWorldMap` (`ScreenEvent.Render.Post`, private `GuiMap` fields by reflection, like AAL and Create).
- Minimaps: `MinimapOverlays` (JourneyMap polygons, JourneyMap triangulates concave ones with earcut), `XaeroMinimapShips` (own element renderer, rotation/zoom read from `MinimapElementOverMapRendererHandler`, clipped to the minimap with `Geo.clip`).
- `Outlines` traces the real outline; `MapControls` = buttons and ship list (Create look: `CreateUi`, textures from the installed Create, never copied); `SettingsPanel` + `Setting` = settings cards, used on the map and in `SettingsScreen` (mod list, with preview; add new config values there too); call `TrueScaleConfig.changed()` (save) after every `set()`, a delayed save lets NeoForge's file watcher undo the change; `FullscreenRenderer.follow` = map follows a ship (moved in the client tick, not while drawing).
- Mixins (`require = 0`) hide AAL's own icons per map, only while this mod draws there. AAL supports Xaero since 0.7.0. FTB Chunks is not supported (AAL icons stay; its Maven is blocked in the cloud).
- Any exception in tick or render calls `TrueScaleShips.disable(...)`: mod off for the session, AAL icons come back. An exception inside JourneyMap's render would close the map.

- `Trip` guesses the next station: nearest own route piece in the ship's direction within 12 blocks (AAL does not send the active route); null if two stations fit. `Trail` = way of the last minutes. Both updated in `TrackedShip.tickTravel` (every 10 ticks).
- Hidden ships are ids in the client config (`hiddenShips`); draw only `ShipTracker.shown()`, the list uses `ships()`.

## Routes
- `RouteOverlay` reads `LogisticsTerminalPreviewClientState.routes()` (AAL sends it every 10 ticks to each player for the logistics terminal preview: own/team routes, `RouteSegment.points()` = world positions). Same API in AAL 0.6.0 to 0.7.0.
- Buttons drawn like Create's train map button (Create's `widgets.png`, panel u219 v4 33x14, switch v19/v27), at (3,30) or right of Create's button when Create shows it; clicks via `InputEvent.MouseButton.Pre`.
- Daniel's wishes (17.12.): ships a bit bigger than real (`sizeScale`), border, names above/inside/hover with smaller text, routes button.

## Versions
- Compiles against AAL 0.6.2 (Modrinth version id `EgPi4wq9`), Sable 2.0.5 (sable-common from maven.ryanhcode.dev), JourneyMap API 2.0.0 (extracted from the JourneyMap jar, `extractJourneyMapApi`).
- Supported ranges: AAL `[0.6.0,)`, Sable `[2.0.0,)`, JourneyMap `[1.21.1-6.0.0,)` (JourneyMap versions look like `1.21.1-6.0.9`; `[6.0.0,)` made the game refuse to start).
- Daniel's packs: Create Exta+ = AAL 0.6.2, JourneyMap 6.0.9, Sable 2.0.5, Aeronautics 1.3.2; Create Exta+ Testing = AAL 0.7.0, JourneyMap 6.0.11, Sable 2.0.6, Aeronautics 1.3.3.

## Build and test
- The cloud container cannot build (libraries.minecraft.net blocked); CI on GitHub does everything.
- `./gradlew build`: jar + JUnit (`GeoTest`).
- CI `compatibility`: compiles against oldest and newest versions.
- CI `in-game`: `xvfb-run ./gradlew runClientTest -Pingame` with both packs, and with `-Pmap=xaero`. `SelfTest` (only with `-Dtruescale_ships.selftest=true`) builds an 11x5 ship with Sable's `SubLevelAssemblyHelper`, checks marker, scan, size, rotation, minimap, fullscreen pixels, tooltip, hidden icons, remembered shape. Result `run-clienttest/truescale-selftest.txt`.
- CI `dedicated-server`: server with all mods must start.
- Artifacts cannot be downloaded from the cloud container (blob storage blocked); the jobs print jar and screenshots as base64 between `BEGIN-FILE name` and `END-FILE` in the job log (`gh api .../actions/jobs/<id>/logs`).
- Daniel cannot download jars: always send them inside a ZIP.

## Rules
- Never guess versions, check them (Modrinth API, jar manifests).
- No model names in commits, PRs or code.

## CurseForge
- Project ID 1882608 (slug `create-true-scale-ships`), Addons > Create + Map and Information, MIT, comments off. 1.3.0 uploaded as Beta on 2026-12-17 (client, NeoForge, 1.21.1; since 2.0.0 the map mods are optional; upload through `queue.json` in repo curseforge_upload; required before: AAL 1537420, JourneyMap 32274, Sable 1312371). Description/logo/screenshots in `curseforge/`.
