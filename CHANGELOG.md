# Changelog

## [2.1.1] - 2026-12-30

- **New menus in the look of Create:** wooden panels with paper cards, like Create's Stock Keeper.
- **Ship list:** every ship has a card with a picture of its real shape. Pictures of moving ships sway, the followed ship is blue, and an eye on the card hides or shows a ship (right-click still works).
- **Settings on the map:** a new button (wrench) opens all settings on the fullscreen map. Drag sliders, pick colours from paint pots, click or scroll, and see the change on the map right away.
- **New settings screen** in the mod list, with a small preview map on which an airship shows every change. The plain list of settings is still there behind the button below the preview.

## [2.1.0] - 2026-12-28

- **Arrival:** the tooltip of a moving ship shows its next station, the way left and about how long it takes, for example "To Harbour: 350 blocks, about 1:20". This is estimated from the ship's recorded routes and its speed; nothing is shown if the ship could be going to two different stations.
- **Trail:** a golden line shows the way a ship has travelled in the last 5 minutes, for the ship you point at or follow (`trail`, `trailMinutes`).
- **Click a ship** on the fullscreen map to follow it. A click on the map stops it (`clickToFollow`).
- **Hide ships:** right-click a ship in the ship list to hide it and its routes on all maps, right-click again to show it.
- **Sort the ship list** by name or distance with a click on its new top row.

## [2.0.0] - 2026-12-23

- **Xaero's World Map and Xaero's Minimap** are supported: ships in their real size, shape and rotation, on both maps. JourneyMap is no longer required, use whichever map you like.
- **Real outline:** the border and the minimap shape follow the ship exactly, with all gaps and notches, instead of a rough hull around it.
- **Ship list:** a new button on the map opens a list of all your ships with their distance. Click a ship to move the map there and follow it.
- **Tooltip** shows speed, direction, height and distance to you.
- **Arrow** next to moving ships shows where they are going.
- **Routes:** every ship has its own route colour (or one colour for all, `routeColors = SINGLE`), small arrows show the direction, stations have their names, and hovering a ship highlights its routes. Route tooltips show the length.
- Ships in other dimensions are shown when the map shows that dimension.
- New languages.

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
