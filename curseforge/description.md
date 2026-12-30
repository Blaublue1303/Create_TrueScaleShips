# Create: True Scale Ships

Shows the vehicles of **Create Aeronautics: Automated Logistics** on **JourneyMap** or **Xaero's maps** in their real shape, size and rotation, like Create's trains, instead of one fixed-size icon.

![Ship and route on the fullscreen map](https://raw.githubusercontent.com/Blaublue1303/Create_TrueScaleShips/main/curseforge/screenshots/routes.png)

## Features

- **Works with your map:** JourneyMap, or Xaero's World Map and Xaero's Minimap.
- **Fullscreen map:** a top-down picture of each ship, turned the way the ship really points and scaled with the map. Hover a ship to see its name, state, speed, direction, height, distance and size.
- **Minimap:** ships in their real shape, with every gap and notch.
- **Ship list:** a button on the map opens a list of all your ships. Click one to move the map there and follow it, use the eye on its card to hide it. Sort by name or distance.
- **Arrival:** a moving ship shows its next station, the way left and about how long it takes (estimated from the routes you can see and its speed).
- **Trail:** a golden line shows where a ship came from. Click a ship on the map to follow it.
- **Easier to see:** ships are drawn a bit bigger than they really are (adjustable), with a border around them and an arrow in the direction of travel.
- **Names:** above the ship, inside the ship, or only on hover. The text size is adjustable.
- **Routes:** the recorded routes of Automated Logistics, one colour per ship, with direction arrows and station names. A button at the top left of the map switches them on and off, like Create's train map button.
- **Out of range:** ships far away keep the shape they had when you last saw them. Their position still comes from the server.
- **Safe:** if something goes wrong, the mod switches itself off for the session and Automated Logistics shows its normal icons again. 

All settings are on the map itself behind the wrench button, where you see every change right away, and under *Mods → Create: True Scale Ships → Config* with a preview. The menus look like Create's own.

## Requirements

- NeoForge 1.21.1
- Create Aeronautics: Automated Logistics 0.6.0 or newer
- Sable 2.0.0 or newer
- One map mod: JourneyMap 6.0.0 or newer, or Xaero's World Map and/or Xaero's Minimap

With FTB Chunks, Automated Logistics keeps showing its own icons.

**Client side only.** Servers do not need it.

Only routes that Automated Logistics lets you see in its logistics terminal preview are shown (your own, and your team's depending on its settings).

## Testing

Every version is started in the real game by an automated test, with JourneyMap and with Xaero's maps, and with Automated Logistics 0.6.2 and 0.7.0. The test builds a ship, turns and moves it, and checks the shape, size, rotation, minimap, fullscreen map, tooltips, routes, buttons and the ship list. The screenshots on this page come from that test.

## AI disclosure

This mod was written with the help of AI (Claude by Anthropic). The code is open source.

Source code and issues: https://github.com/Blaublue1303/Create_TrueScaleShips (MIT license)
