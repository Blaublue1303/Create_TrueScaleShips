# Create: True Scale Ships

Shows the vehicles of **Create Aeronautics: Automated Logistics** on **JourneyMap** in their real shape, size and rotation, like Create's trains, instead of one fixed-size icon.

![Ship and route on the fullscreen map](https://raw.githubusercontent.com/Blaublue1303/Create_TrueScaleShips/claude/project-thread-0i303p/curseforge/screenshots/routes.png)

## Features

- **Fullscreen map:** a top-down picture of each ship, turned the way the ship really points and scaled with the map. Hover a ship to see its name, state and size.
- **Minimap:** coloured outlines in the ship's real shape.
- **Easier to see:** ships are drawn a bit bigger than they really are (adjustable), with a border around them.
- **Names:** above the ship, inside the ship, or only on hover. The text size is adjustable.
- **Routes:** the recorded routes of Automated Logistics on the fullscreen map. A button at the top left of the map switches them on and off, like Create's train map button. Hover a route to see the ship, start and destination.
- **Out of range:** ships far away keep the shape they had when you last saw them. Their position still comes from the server.
- **Safe:** if something goes wrong, the mod switches itself off for the session and Automated Logistics shows its normal icons again. It never closes your map or crashes the game.

All settings are in game under *Mods → Create: True Scale Ships → Config*.

## Requirements

- NeoForge 1.21.1
- Create Aeronautics: Automated Logistics 0.6.0 or newer
- Sable 2.0.0 or newer
- JourneyMap 6.0.0 or newer

**Client side only.** Servers do not need it.

Only routes that Automated Logistics lets you see in its logistics terminal preview are shown (your own, and your team's depending on its settings).

## Testing

Every version is started in the real game by an automated test with Automated Logistics 0.6.2 and 0.7.0. The test builds a ship, turns it, and checks the shape, size, rotation, minimap, fullscreen map, tooltips and the route button. The screenshots on this page come from that test.

## AI disclosure

This mod was written with the help of AI (Claude by Anthropic). The code is open source.

Source code and issues: https://github.com/Blaublue1303/Create_TrueScaleShips (MIT license)
