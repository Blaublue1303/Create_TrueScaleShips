# Changelog

## [1.4.0] - 2026-12-21

- New setting `routeOpacity`: route lines can be see-through.
- Routes are no longer copied every frame (smoother map with many routes).

## [1.3.1] - 2026-12-21

- A broken config value can no longer switch the whole mod off (minimum size, unknown icon size, minimap switch).
- Tooltips for the remaining config options.
- Remembered ship shapes older than 90 days are deleted; leftover temporary files are cleaned up.
- Scans of ships that left the loaded area are released from memory.

## [1.3.0] - 2026-12-17

- Ships are drawn a bit bigger than they really are (`sizeScale`, default 1.25), so they are easier to see.
- Border around every ship (`outlineWidth`, `outlineColor`), on the fullscreen map and the minimap.
- Ship names: above the ship, inside the ship, or only on hover (`names`), and smaller by default (`nameScale`).
- Routes: the recorded routes of Automated Logistics on the fullscreen map, with a tooltip (ship, start, destination). A button at the top left of the map switches them on and off, like Create's train map button.
- All settings can be changed in game: Mods > Create: True Scale Ships > Config.

## [1.2.0] - 2026-12-17

- First version built with Gradle and tested in the real game (CI starts Minecraft with both Create Exta+ packs, builds a ship and checks the map).
- An error while drawing no longer makes JourneyMap close the map. The mod switches itself off for the session, and Automated Logistics shows its own icons again.
- The icons of Automated Logistics are only hidden while this mod draws the ships. With `showOnMinimap = false` the minimap shows the normal icons again.
- Minimap: Automated Logistics removes its own icons properly, instead of leaving old ones behind.
- Ships that were never seen moving are no longer placed far outside the world (inside Sable's ship storage).
- Works with Automated Logistics 0.6.0 and newer, Sable 2.0.0 and newer, JourneyMap 6.0.0 and newer.

## [1.1.0] - 2026-12-17

- First version (not built with Gradle, never started in the game).
