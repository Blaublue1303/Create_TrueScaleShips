# Changelog

## [1.2.0] - 2026-12-17

- First version built with Gradle and tested in the real game (CI starts Minecraft with both Create Exta+ packs, builds a ship and checks the map).
- An error while drawing no longer makes JourneyMap close the map. The mod switches itself off for the session, and Automated Logistics shows its own icons again.
- The icons of Automated Logistics are only hidden while this mod draws the ships. With `showOnMinimap = false` the minimap shows the normal icons again.
- Minimap: Automated Logistics removes its own icons properly, instead of leaving old ones behind.
- Ships that were never seen moving are no longer placed far outside the world (inside Sable's ship storage).
- Works with Automated Logistics 0.6.0 and newer, Sable 2.0.0 and newer, JourneyMap 6.0.0 and newer.

## [1.1.0] - 2026-12-17

- First version (not built with Gradle, never started in the game).
