package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.sprocketgames.create_aeronautics_automated_logistics.block.entity.ShipTransponderBlockEntity;
import net.sprocketgames.create_aeronautics_automated_logistics.client.map.ShipMapClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;

/**
 * In-game self test, only with -Dtruescale_ships.selftest=true (CI job "in-game test"). Creates a flat world, builds an
 * 11x5 ship with a transponder, turns it into a Sable ship and checks the whole way: marker from Automated Logistics,
 * scan, size, rotation, minimap, fullscreen map (pixels and tooltip), hidden icons, routes, buttons, the ship list,
 * hiding, following, a moving ship (speed, arrival, trail), and the remembered shape once the ship is out of range. Runs with JourneyMap or, without it, with Xaero's maps. Results go to the log and to truescale-selftest.txt in the game directory.
 */
public final class SelfTest {
    private static final String PROPERTY = "truescale_ships.selftest";
    private static final int LENGTH = 11, WIDTH = 5;
    private static final String SHIP_NAME = "Selftest Airship";
    private static final int PHASE_TIMEOUT = 20 * 90;

    private enum Phase { WAIT_TITLE, LOADING_WORLD, WAIT_MARKER, WAIT_LIVE, ROTATE, CHECK_ROTATION, FULLSCREEN, HOVER, ROUTE_HOVER, STATION_HOVER, ROUTE_OFF, ROUTE_ON, LIST_OPEN, LIST_CLICK, FOLLOW, HIDE_SHIP, SHOW_SHIP, SORT_LIST, SETTINGS_OPEN, SETTINGS_DRAG, SETTINGS_ROUTES, CLICK_SHIP, MOVING, SETTINGS_SCREEN, FAR_AWAY, DONE }

    private static Phase phase = Phase.WAIT_TITLE;
    private static int ticks;
    private static final List<String> RESULTS = new ArrayList<>();
    private static volatile UUID transponderId;
    private static volatile UUID subLevelId;
    private static final double MOVE_SPEED = 4, ROUTE_LENGTH = 150;
    private static volatile BlockPos transponderPlotPos;
    private static volatile Vector3d moveStart;
    private static volatile long moveSince;
    private static double moveY = Double.NaN;
    private static double[] dragFrom;
    private static volatile double serverYaw = Double.NaN;
    private static volatile String serverError;
    private static String lastScreen = "";
    private static int fullscreenTicks;

    private SelfTest() {}

    public static boolean enabled() { return Boolean.getBoolean(PROPERTY); }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        String screen = mc.screen == null ? "none" : mc.screen.getClass().getName();
        if (!screen.equals(lastScreen)) {
            TrueScaleShips.LOGGER.info("[selftest] phase {}: screen {}", phase, screen);
            lastScreen = screen;
        }
        try {
            if (serverError != null) throw new IllegalStateException("server side: " + serverError);
            if (phase != Phase.DONE && ticks > (phase == Phase.WAIT_TITLE ? 3 * PHASE_TIMEOUT : PHASE_TIMEOUT)) {
                fail("timeout in phase " + phase + " " + state());
                finish(mc);
                return;
            }
            step(mc);
        } catch (Exception | LinkageError e) {
            TrueScaleShips.LOGGER.error("[selftest] error in phase {}", phase, e);
            fail("exception in phase " + phase + ": " + e);
            finish(mc);
        }
    }

    private static void step(Minecraft mc) throws Exception {
        switch (phase) {
            case WAIT_TITLE -> {
                boolean menu = mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen;
                if (menu && mc.getOverlay() == null && ticks > 20) {
                    pass("client started with Automated Logistics, Sable and " + (MapMods.JOURNEYMAP ? "JourneyMap" : "Xaero's maps"));
                    createWorld(mc);
                    next(Phase.LOADING_WORLD);
                }
            }
            case LOADING_WORLD -> {
                // map mods may greet a new player with a screen of their own
                if (mc.player != null && mc.screen != null && ticks > 200 && ticks % 40 == 0) mc.setScreen(null);
                if (mc.player != null && mc.screen == null && mc.getSingleplayerServer() != null && mc.player.onGround() && ticks > 60) {
                    buildShip(mc.getSingleplayerServer(), mc.player.getUUID());
                    next(Phase.WAIT_MARKER);
                }
            }
            case WAIT_MARKER -> {
                UUID id = transponderId;
                if (id == null) return;
                for (ShipMapMarker marker : ShipMapClientState.markers()) {
                    if (marker.transponderId().equals(id)) {
                        pass("Automated Logistics sends a map marker for the ship (" + marker.shipName() + ")");
                        next(Phase.WAIT_LIVE);
                        return;
                    }
                }
            }
            case WAIT_LIVE -> {
                TrackedShip ship = ship();
                if (ship == null || !ship.isLive() || ship.snapshot() == null || ticks < 40) return;
                double[] box = ship.snapshot().bounds();
                double a = box[2] - box[0], b = box[3] - box[1];
                check(Math.abs(Math.max(a, b) - LENGTH) < 0.01 && Math.abs(Math.min(a, b) - WIDTH) < 0.01,
                        "scanned shape has the true size " + LENGTH + " x " + WIDTH + " (got " + fmt(a) + " x " + fmt(b) + ")");
                TrackedShip.View view = ship.view(false);
                check(view.parts().size() == 1, "one part drawn (got " + view.parts().size() + ")");
                List<double[]> outlines = ship.snapshot().parts().get(0).shape().outlines();
                check(outlines.size() == 1 && outlines.get(0).length / 2 == 8, "outline follows the notch at the stern ("
                        + outlines.size() + " outline(s), " + outlines.get(0).length / 2 + " corners)");
                if (MapMods.JOURNEYMAP) {
                    check(MinimapOverlays.shownOverlays() > 0 && !MinimapOverlays.failed(), "minimap outline shown (" + MinimapOverlays.shownOverlays() + " overlays)");
                    check(TrueScaleShips.hiddenMinimapRefreshes > 0, "minimap icons of Automated Logistics hidden (" + TrueScaleShips.hiddenMinimapRefreshes + " refreshes)");
                    check(logisticsMinimapIcons() == 0, "Automated Logistics shows no minimap icon of its own (" + logisticsMinimapIcons() + ")");
                } else {
                    check(XaeroMinimapShips.draws() && XaeroMinimapShips.drawnParts > 0, "ship drawn on Xaero's Minimap (" + XaeroMinimapShips.drawnParts + " times)");
                    if (logisticsSupportsXaero()) {
                        check(TrueScaleShips.hiddenXaeroMinimapIcons > 0, "minimap icons of Automated Logistics hidden (" + TrueScaleShips.hiddenXaeroMinimapIcons + " times)");
                    }
                }
                screenshot(mc, "truescale-world.png");
                rotateShip(mc.getSingleplayerServer(), 30);
                next(Phase.ROTATE);
            }
            case ROTATE -> {
                if (ticks == 60) {
                    readServerYaw(mc.getSingleplayerServer());
                    next(Phase.CHECK_ROTATION);
                }
            }
            case CHECK_ROTATION -> {
                if (Double.isNaN(serverYaw) || ticks < 5) return;
                TrackedShip.View view = ship().view(false);
                double[] a = view.parts().get(0).world();
                // the pixel x axis is the plot's x axis, so its direction on the map is the ship's yaw
                double drawnYaw = Math.atan2(a[3], a[2]);
                double diff = Math.toDegrees(Math.abs(Geo.wrap(drawnYaw - serverYaw)));
                check(diff < 1.0, "drawn rotation follows the ship (server " + fmt(Math.toDegrees(serverYaw)) + "°, map " + fmt(Math.toDegrees(drawnYaw)) + "°)");
                check(Math.abs(Math.abs(Math.toDegrees(serverYaw)) - 30) < 5, "ship really turned by 30° (" + fmt(Math.toDegrees(serverYaw)) + "°)");
                screenshot(mc, "truescale-world-turned.png");
                openFullscreen(mc);
                next(Phase.FULLSCREEN);
            }
            case FULLSCREEN -> {
                // the first time, JourneyMap shows its "about / what's new" screen instead of the map
                if (FullscreenRenderer.current() == null) {
                    if (ticks % 40 == 20) {
                        TrueScaleShips.LOGGER.info("[selftest] closing {} and opening the map again", mc.screen == null ? "none" : mc.screen.getClass().getName());
                        mc.setScreen(null);
                        openFullscreen(mc);
                    }
                    if (ticks < 400) return;
                }
                // zoom in a few steps (JourneyMap's "=" key), so that the screenshots show the ship clearly
                if (MapMods.JOURNEYMAP) if (fullscreenTicks == 20 || fullscreenTicks == 30 || fullscreenTicks == 40) pressKey(mc, GLFW.GLFW_KEY_EQUAL);
                if (fullscreenTicks++ < 60) return;
                check(FullscreenRenderer.current() != null, "fullscreen map open (" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()) + ")");
                check(FullscreenRenderer.lastDrawnParts >= 1, "ship drawn on the fullscreen map (" + FullscreenRenderer.lastDrawnParts + " parts)");
                if (MapMods.JOURNEYMAP || logisticsSupportsXaero()) {
                    int hidden = MapMods.JOURNEYMAP ? TrueScaleShips.hiddenFullscreenFrames : TrueScaleShips.hiddenXaeroFrames;
                    check(hidden > 0, "fullscreen icons of Automated Logistics hidden (" + hidden + " frames)");
                }
                checkPixels(mc);
                screenshot(mc, "truescale-fullscreen.png");
                double[] screen = toScreen(ship().view(true).x(), ship().view(true).z());
                moveMouse(mc, screen[0], screen[1]);
                next(Phase.HOVER);
            }
            case HOVER -> {
                if (ticks < 20) return;
                check(transponderId.equals(FullscreenRenderer.lastTooltipShip), "tooltip when hovering the ship");
                screenshot(mc, "truescale-fullscreen-tooltip.png");
                check(FullscreenRenderer.current() != null, "map still open");
                TrackedShip.View view = ship().view(true);
                // a test route from the ship 40 blocks east and 25 south, with a bend
                double sx = view.x(), sz = view.z();
                RouteOverlay.testRoutes = List.of(new RouteOverlay.Route(transponderId, SHIP_NAME, "Selftest Dock", "Selftest Harbour",
                        mc.level.dimension(), new double[] {sx + 8, sz, sx + 30, sz, sx + 40, sz + 25}));
                double[] bend = toScreen(sx + 35, sz + 12.5);
                moveMouse(mc, bend[0], bend[1]);
                next(Phase.ROUTE_HOVER);
            }
            case ROUTE_HOVER -> {
                if (ticks < 20) return;
                check(RouteOverlay.lastDrawnRoutes >= 1, "route drawn on the map (" + RouteOverlay.lastDrawnRoutes + ")");
                check(FullscreenRenderer.lastRouteTooltip != null, "tooltip when hovering a route");
                screenshot(mc, "truescale-route.png");
                // the real routes of Automated Logistics are readable (none recorded in the test world)
                check(RouteOverlay.logisticsReadable(), "routes of Automated Logistics readable");
                check(RouteOverlay.lastStationNames == 2, "names of both stations shown (" + RouteOverlay.lastStationNames + ")");
                TrackedShip.View view = ship().view(true);
                double[] harbour = toScreen(view.x() + 40, view.z() + 25);
                moveMouse(mc, harbour[0], harbour[1]);
                next(Phase.STATION_HOVER);
            }
            case STATION_HOVER -> {
                if (ticks < 20) return;
                RouteOverlay.Hover hover = FullscreenRenderer.lastRouteTooltip;
                check(hover != null && hover.station() != null && hover.station().name().equals("Selftest Harbour"), "tooltip when hovering a station");
                moveMouse(mc, MapControls.routeButtonAt());
                next(Phase.ROUTE_OFF);
            }
            case ROUTE_OFF -> {
                if (ticks == 10) {
                    check(FullscreenRenderer.lastButtonHovered, "route button found next to the map's top left corner");
                    click(mc);
                }
                if (ticks < 30) return;
                check(!TrueScaleConfig.SHOW_ROUTES.get() && RouteOverlay.lastDrawnRoutes == 0, "button switches the routes off");
                check(FullscreenRenderer.current() != null, "map stays open after the click");
                screenshot(mc, "truescale-route-off.png");
                click(mc);
                next(Phase.ROUTE_ON);
            }
            case ROUTE_ON -> {
                if (ticks < 20) return;
                check(TrueScaleConfig.SHOW_ROUTES.get() && RouteOverlay.lastDrawnRoutes >= 1, "button switches the routes on again");
                check(TrueScaleShips.active(), "no error switched the mod off");
                moveMouse(mc, MapControls.listButtonAt());
                next(Phase.LIST_OPEN);
            }
            case LIST_OPEN -> {
                if (ticks == 10) click(mc);
                if (ticks < 30) return;
                int[] row = MapControls.rowAt(ship());
                check(row != null, "ship is in the list");
                if (row == null) throw new IllegalStateException("no row for the ship");
                // look somewhere else first, so that following has something to do
                TrackedShip.View view = ship().view(true);
                FullscreenRenderer.current().mover().centerOn(view.x() + 90, view.z() - 70);
                moveMouse(mc, row);
                next(Phase.LIST_CLICK);
            }
            case LIST_CLICK -> {
                if (ticks < 30) return;
                MapView map = FullscreenRenderer.current();
                TrackedShip.View view = ship().view(true);
                check(Math.hypot(map.centerX() - view.x(), map.centerZ() - view.z()) > 50, "map moved away from the ship");
                screenshot(mc, "truescale-list.png");
                click(mc);
                next(Phase.FOLLOW);
            }
            case FOLLOW -> {
                if (ticks < 60) return;
                MapView map = FullscreenRenderer.current();
                check(map != null, "map stays open after the click on the list");
                TrackedShip.View view = ship().view(true);
                double distance = Math.hypot(map.centerX() - view.x(), map.centerZ() - view.z());
                check(distance < 3, "click in the list moves the map to the ship (" + fmt(distance) + " blocks off)");
                check(ship().id.equals(FullscreenRenderer.followed()), "map follows the ship");
                screenshot(mc, "truescale-list-follow.png");
                check(TrueScaleShips.active(), "no error switched the mod off");
                click(mc, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                next(Phase.HIDE_SHIP);
            }
            case HIDE_SHIP -> {
                if (ticks < 20) return;
                check(TrueScaleConfig.isHidden(ship()) && FullscreenRenderer.lastDrawnParts == 0, "right-click in the list hides the ship");
                check(RouteOverlay.lastDrawnRoutes == 0, "routes of a hidden ship are hidden as well");
                check(FullscreenRenderer.followed() == null, "a hidden ship is not followed");
                if (MapMods.JOURNEYMAP) check(MinimapOverlays.shownOverlays() == 0, "hidden ship is not on the minimap");
                screenshot(mc, "truescale-list-hidden.png");
                moveMouse(mc, MapControls.eyeAt(ship()));
                click(mc);
                next(Phase.SHOW_SHIP);
            }
            case SHOW_SHIP -> {
                if (ticks < 20) return;
                check(!TrueScaleConfig.isHidden(ship()) && FullscreenRenderer.lastDrawnParts >= 1, "click on the eye shows the ship again");
                moveMouse(mc, MapControls.headerAt());
                next(Phase.SORT_LIST);
            }
            case SORT_LIST -> {
                if (ticks == 10) click(mc);
                if (ticks == 20) {
                    check(TrueScaleConfig.LIST_SORT.get() == TrueScaleConfig.ListSort.DISTANCE, "click on the top row sorts the list by distance");
                    moveMouse(mc, MapControls.settingsButtonAt());
                }
                if (ticks == 30) click(mc);
                if (ticks < 50) return;
                next(Phase.SETTINGS_OPEN);
            }
            case SETTINGS_OPEN -> {
                SettingsPanel settings = MapControls.settings();
                if (ticks == 1) {
                    check(settings != null, "button opens the settings on the map");
                    moveMouse(mc, settings.controlAt("sizeScale", 0.5));
                }
                if (ticks == 24) screenshot(mc, "truescale-settings.png");
                if (ticks == 25) {
                    MapView map = FullscreenRenderer.current();
                    dragFrom = new double[] {map.centerX(), map.centerZ()};
                    press(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, true);
                }
                if (ticks == 30) moveMouse(mc, settings.controlAt("sizeScale", 1));
                if (ticks < 45) return;
                next(Phase.SETTINGS_DRAG);
            }
            case SETTINGS_DRAG -> {
                SettingsPanel settings = MapControls.settings();
                if (ticks == 1) {
                    check(TrueScaleConfig.SIZE_SCALE.get() == 4, "slider follows the mouse (size " + TrueScaleConfig.SIZE_SCALE.get() + ")");
                    MapView map = FullscreenRenderer.current();
                    check(Math.hypot(map.centerX() - dragFrom[0], map.centerZ() - dragFrom[1]) < 0.5, "map stays in place while a slider moves");
                    screenshot(mc, "truescale-settings-drag.png");
                    press(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, false);
                    moveMouse(mc, settings.controlAt("sizeScale", 0.6));
                }
                if (ticks == 10) {
                    check(TrueScaleConfig.SIZE_SCALE.get() == 4, "slider stays where it was let go");
                    TrueScaleConfig.SIZE_SCALE.set(1.25);
                TrueScaleConfig.changed();
                    moveMouse(mc, settings.controlAt("names", 0.5));
                    click(mc);
                }
                if (ticks == 20) {
                    check(TrueScaleConfig.NAMES.get() == TrueScaleConfig.NameMode.INSIDE, "click changes where the names are");
                    TrueScaleConfig.NAMES.set(TrueScaleConfig.NameMode.ABOVE);
                TrueScaleConfig.changed();
                    moveMouse(mc, settings.tabAt(2));
                    click(mc);
                }
                if (ticks < 30) return;
                int[] pot = settings.controlAt("routeColor", 0.5);
                check(pot != null, "tab shows the route settings");
                moveMouse(mc, pot);
                click(mc);
                next(Phase.SETTINGS_ROUTES);
            }
            case SETTINGS_ROUTES -> {
                if (ticks < 20) return;
                check(TrueScaleConfig.ROUTE_COLOR.get().equals("#FF8C42"), "click on a paint pot changes the route colour (" + TrueScaleConfig.ROUTE_COLOR.get() + ")");
                check(FullscreenRenderer.current() != null && FullscreenRenderer.followed() == null, "the map did not get the clicks on the panel");
                screenshot(mc, "truescale-settings-routes.png");
                TrueScaleConfig.ROUTE_COLOR.set(TrueScaleConfig.ROUTE_COLOR.getDefault());
                TrueScaleConfig.changed();
                moveMouse(mc, MapControls.settingsButtonAt());
                click(mc);
                check(MapControls.settings() == null, "button closes the settings");
                double[] at = toScreen(ship().view(true).x(), ship().view(true).z());
                moveMouse(mc, at[0], at[1]);
                next(Phase.CLICK_SHIP);
            }
            case CLICK_SHIP -> {
                if (ticks == 20) {
                    check(FullscreenRenderer.followed() == null, "no ship followed before the click");
                    click(mc);
                }
                if (ticks < 30) return;
                check(ship().id.equals(FullscreenRenderer.followed()), "click on a ship on the map follows it");
                check(FullscreenRenderer.current() != null, "map stays open after the click on the ship");
                TrackedShip.View view = ship().view(true);
                RouteOverlay.testRoutes = List.of(new RouteOverlay.Route(transponderId, SHIP_NAME, "Selftest Dock", "Selftest Far Dock",
                        mc.level.dimension(), new double[] {view.x(), view.z(), view.x() + ROUTE_LENGTH, view.z()}));
                moveStart = new Vector3d(view.x(), 0, view.z());
                next(Phase.MOVING);
            }
            case MOVING -> {
                if (moveSince == 0) moveSince = System.currentTimeMillis();
                moveShip(mc.getSingleplayerServer());
                // the map follows, so the ship stays below the middle of the screen
                if (ticks == 60) moveMouse(mc, mc.screen.width / 2.0, mc.screen.height / 2.0);
                if (ticks < 200) return;
                TrackedShip ship = ship();
                TrackedShip.View view = ship.view(true);
                check(ship.isLive() && Math.abs(ship.speed() - MOVE_SPEED) < 1, "speed of the moving ship (" + fmt(ship.speed()) + " of " + fmt(MOVE_SPEED) + " blocks/s)");
                check(Math.abs(Geo.wrap(ship.heading())) < 0.2, "direction of the moving ship (" + fmt(Math.toDegrees(ship.heading())) + "°, east = 0)");
                check(FullscreenRenderer.lastDrawnArrows == 1, "direction arrow drawn");
                Trip trip = ship.trip();
                double left = moveStart.x + ROUTE_LENGTH - view.x();
                check(trip != null && trip.station().equals("Selftest Far Dock"), "next station found (" + trip + ")");
                check(trip != null && Math.abs(trip.remaining() - left) < 6, "way left to the station (" + (trip == null ? "none" : fmt(trip.remaining())) + " of " + fmt(left) + " blocks)");
                check(FullscreenRenderer.lastTooltipTrip, "tooltip shows the arrival");
                check(FullscreenRenderer.lastDrawnTrails == 1 && ship.trail().size() > 5, "trail behind the ship (" + ship.trail().size() + " points)");
                MapView map = FullscreenRenderer.current();
                double behind = Math.hypot(map.centerX() - view.x(), map.centerZ() - view.z());
                check(behind < 8, "map keeps following the moving ship (" + fmt(behind) + " blocks behind)");
                screenshot(mc, "truescale-moving.png");
                check(TrueScaleShips.active(), "no error switched the mod off");
                RouteOverlay.testRoutes = List.of();
                mc.setScreen(IConfigScreenFactory.getForMod(ModList.get().getModContainerById(TrueScaleShips.ID).orElseThrow().getModInfo())
                        .orElseThrow().createScreen(ModList.get().getModContainerById(TrueScaleShips.ID).orElseThrow(), null));
                next(Phase.SETTINGS_SCREEN);
            }
            case SETTINGS_SCREEN -> {
                check(mc.screen instanceof SettingsScreen, "settings screen open", ticks == 1);
                if (ticks < 20 || !(mc.screen instanceof SettingsScreen settings)) return;
                if (ticks == 20) {
                    moveMouse(mc, settings.panel().controlAt("outlineWidth", 1));
                    click(mc);
                }
                if (ticks < 60) return;
                check(TrueScaleConfig.OUTLINE_WIDTH.get() == 8, "slider works in the settings screen (" + TrueScaleConfig.OUTLINE_WIDTH.get() + ")");
                TrueScaleConfig.OUTLINE_WIDTH.set(1.5);
                TrueScaleConfig.changed();
                screenshot(mc, "truescale-settings-screen.png");
                settings.onClose();
                check(mc.screen == null, "settings screen closes");
                sendPlayerFarAway(mc.getSingleplayerServer(), mc.player.getUUID());
                next(Phase.FAR_AWAY);
            }
            case FAR_AWAY -> {
                TrackedShip ship = ship();
                if (ship == null || ship.isLive() || ticks < 40) return;
                pass("ship left the loaded area after " + ticks + " ticks");
                TrackedShip.View view = ship.view(false);
                check(!view.parts().isEmpty(), "ship is still drawn from memory (" + view.parts().size() + " parts)");
                check(Math.hypot(view.x() - ship.marker().position().x, view.z() - ship.marker().position().z) < 64,
                        "remembered ship is drawn at the server position");
                Path file = mc.gameDirectory.toPath().resolve("truescale_ships").resolve(transponderId + ".nbt");
                for (int i = 0; i < 50 && !Files.isRegularFile(file); i++) Thread.sleep(100);
                check(Files.isRegularFile(file), "shape saved to " + mc.gameDirectory.toPath().relativize(file));
                check(TrueScaleShips.active(), "no error switched the mod off");
                finish(mc);
            }
            case DONE -> { }
        }
    }

    // ---- server side -------------------------------------------------------------------------------------------------

    /** 11 x 5 oak deck with a notch at the stern, red wool at the bow (east), transponder in the middle; then it becomes a Sable ship. */
    private static void buildShip(IntegratedServer server, UUID playerId) {
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                ServerLevel level = player.serverLevel();
                BlockPos origin = player.blockPosition().offset(6, 1, -2);
                List<BlockPos> blocks = new ArrayList<>();
                for (int x = 0; x < LENGTH; x++) {
                    for (int z = 0; z < WIDTH; z++) {
                        if (x < 3 && z > 0 && z < WIDTH - 1) continue;
                        BlockPos pos = origin.offset(x, 0, z);
                        level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
                        blocks.add(pos);
                    }
                }
                for (int z = 0; z < WIDTH; z++) {
                    BlockPos pos = origin.offset(LENGTH - 1, 1, z);
                    level.setBlockAndUpdate(pos, Blocks.RED_WOOL.defaultBlockState());
                    blocks.add(pos);
                }
                Block transponder = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create_aeronautics_automated_logistics", "ship_transponder"));
                BlockPos transponderPos = origin.offset(LENGTH / 2, 1, WIDTH / 2);
                level.setBlockAndUpdate(transponderPos, transponder.defaultBlockState());
                blocks.add(transponderPos);

                ServerSubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(level, transponderPos, blocks,
                        new BoundingBox3i(origin, origin.offset(LENGTH - 1, 1, WIDTH - 1)));
                subLevelId = subLevel.getUniqueId();
                ShipTransponderBlockEntity found = null;
                for (PlotChunkHolder holder : subLevel.getPlot().getLoadedChunks()) {
                    if (holder.getChunk() == null) continue;
                    for (BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                        if (blockEntity instanceof ShipTransponderBlockEntity t) found = t;
                    }
                }
                if (found == null) throw new IllegalStateException("no transponder in the assembled ship");
                found.setOwner(player);
                found.setShipName(SHIP_NAME);
                found.refreshRuntimeShip(level);
                transponderPlotPos = found.getBlockPos();
                transponderId = found.transponderId();
                TrueScaleShips.LOGGER.info("[selftest] built ship {} with transponder {}", subLevelId, transponderId);
            } catch (Exception | LinkageError e) {
                TrueScaleShips.LOGGER.error("[selftest] could not build the ship", e);
                serverError = String.valueOf(e);
            }
        });
    }

    private static ServerSubLevel serverShip(IntegratedServer server) {
        ServerLevel level = server.overworld();
        for (var subLevel : dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (subLevel.getUniqueId().equals(subLevelId) && subLevel instanceof ServerSubLevel s) return s;
        }
        throw new IllegalStateException("ship " + subLevelId + " not found on the server");
    }

    private static void rotateShip(IntegratedServer server, double degrees) {
        server.execute(() -> {
            try {
                ServerSubLevel ship = serverShip(server);
                Pose3dc pose = ship.logicalPose();
                Vector3d position = new Vector3d(pose.position()).add(0, 0.5, 0);
                var pipeline = SubLevelPhysicsSystem.require(server.overworld()).getPipeline();
                pipeline.resetVelocity(ship);
                pipeline.teleport(ship, position, new Quaterniond().rotateY(Math.toRadians(degrees)));
            } catch (Exception | LinkageError e) {
                serverError = String.valueOf(e);
            }
        });
    }

    /** Pushes the ship east at a fixed speed, measured in real time because the software renderer slows the ticks down. */
    private static void moveShip(IntegratedServer server) {
        server.execute(() -> {
            try {
                ServerSubLevel ship = serverShip(server);
                Vec3 now = ship.logicalPose().transformPosition(Vec3.atCenterOf(transponderPlotPos));
                double wanted = moveStart.x + MOVE_SPEED * (System.currentTimeMillis() - moveSince) / 1000;
                if (Double.isNaN(moveY)) moveY = ship.logicalPose().position().y() + 1;
                Vector3d position = new Vector3d(ship.logicalPose().position()).add(wanted - now.x, 0, moveStart.z - now.z);
                position.y = moveY;
                var pipeline = SubLevelPhysicsSystem.require(server.overworld()).getPipeline();
                pipeline.resetVelocity(ship);
                pipeline.teleport(ship, position, new Quaterniond().rotateY(Math.toRadians(30)));
            } catch (Exception | LinkageError e) {
                serverError = String.valueOf(e);
            }
        });
    }

    private static void readServerYaw(IntegratedServer server) {
        server.execute(() -> {
            try {
                Vec3 axis = serverShip(server).logicalPose().transformNormal(new Vec3(1, 0, 0));
                serverYaw = Math.atan2(axis.z, axis.x);
            } catch (Exception | LinkageError e) {
                serverError = String.valueOf(e);
            }
        });
    }

    private static void sendPlayerFarAway(IntegratedServer server, UUID playerId) {
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            player.teleportTo(player.getX() + 4000, player.getY() + 20, player.getZ());
        });
    }

    // ---- client side -------------------------------------------------------------------------------------------------

    private static TrackedShip ship() {
        UUID id = transponderId;
        if (id == null) return null;
        for (TrackedShip ship : ShipTracker.INSTANCE.ships()) {
            if (ship.id.equals(id)) return ship;
        }
        return null;
    }

    private static String state() {
        TrackedShip ship = ship();
        return "(transponder " + transponderId + ", markers " + ShipMapClientState.markers().size() + ", tracked "
                + (ship == null ? "no" : "yes, live " + ship.isLive() + ", snapshot " + (ship.snapshot() != null)) + ")";
    }

    /** Number of minimap icons Automated Logistics itself has on the map. */
    private static int logisticsMinimapIcons() throws ReflectiveOperationException {
        Class<?> plugin = Class.forName("net.sprocketgames.create_aeronautics_automated_logistics.client.map.JourneyMapShipPlugin");
        Field instanceField = plugin.getDeclaredField("instance");
        instanceField.setAccessible(true);
        Object instance = instanceField.get(null);
        if (instance == null) return -1;
        Field overlays = plugin.getDeclaredField("overlays");
        overlays.setAccessible(true);
        return ((Map<?, ?>) overlays.get(instance)).size();
    }

    private static boolean logisticsSupportsXaero() {
        return ModList.get().getModContainerById("create_aeronautics_automated_logistics").orElseThrow().getModInfo().getVersion()
                .compareTo(new DefaultArtifactVersion("0.7.0")) >= 0;
    }

    private static void openFullscreen(Minecraft mc) throws ReflectiveOperationException {
        if (MapMods.JOURNEYMAP) {
            Class<?> manager = Class.forName("journeymap.client.ui.UIManager");
            Object instance = manager.getField("INSTANCE").get(null);
            Method open = manager.getMethod("getOrOpenFullscreenMap");
            open.invoke(instance);
            return;
        }
        // the same call as in Xaero's own key handler
        Object session = Class.forName("xaero.map.WorldMapSession").getMethod("getCurrentSession").invoke(null);
        Object processor = session.getClass().getMethod("getMapProcessor").invoke(session);
        mc.setScreen((Screen) Class.forName(XaeroWorldMap.SCREEN)
                .getConstructor(Screen.class, Screen.class, Class.forName("xaero.map.MapProcessor"), Entity.class)
                .newInstance(null, null, processor, mc.getCameraEntity()));
    }

    private static double[] toScreen(double x, double z) {
        MapView view = FullscreenRenderer.current();
        return new double[] {view.screenX(x), view.screenY(z)};
    }

    /** The deck must really be on screen: most block centres of the ship show the colour of oak planks. */
    private static void checkPixels(Minecraft mc) {
        double k = TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE);
        TrackedShip.View drawn = ship().view(true).enlarged(k);
        double[] real = ship().view(true).parts().get(0).world(), big = drawn.parts().get(0).world();
        // length of one pixel step along the ship's own axes, drawn vs real
        double ratio = Math.hypot(big[2], big[3]) / Math.hypot(real[2], real[3]);
        check(Math.abs(ratio - k) < 0.01,
                "ship drawn " + fmt(k) + " times its real size (sizeScale, got " + fmt(ratio) + ")");
        TrackedShip.DrawPart part = drawn.parts().get(0);
        ShipShape shape = part.shape();
        double guiScale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        int wood = 0, samples = 0;
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for (int v = 0; v < shape.height; v++) {
                for (int u = 0; u < shape.width; u++) {
                    if (shape.pixels[v * shape.width + u] == 0) continue;
                    double[] s = toScreen(Geo.mapX(part.world(), u + 0.5, v + 0.5), Geo.mapZ(part.world(), u + 0.5, v + 0.5));
                    int px = (int) (s[0] * guiScale), py = (int) (s[1] * guiScale);
                    if (px < 0 || py < 0 || px >= image.getWidth() || py >= image.getHeight()) continue;
                    samples++;
                    if (isWood(image.getPixelRGBA(px, py))) wood++;
                }
            }
        }
        double[] notch = toScreen(Geo.mapX(part.world(), 1, 2.5), Geo.mapZ(part.world(), 1, 2.5));
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            check(!isWood(image.getPixelRGBA((int) (notch[0] * guiScale), (int) (notch[1] * guiScale))), "no deck drawn in the notch at the stern");
        }
        check(samples > 0 && wood * 10 >= samples * 6, "fullscreen pixels under the ship show the oak deck (" + wood + " of " + samples + ")");
    }

    private static boolean isWood(int abgr) {
        int r = abgr & 255, g = abgr >> 8 & 255, b = abgr >> 16 & 255;
        for (MapColor.Brightness brightness : MapColor.Brightness.values()) {
            int c = MapColor.WOOD.calculateRGBColor(brightness);
            for (int factor : new int[] {10, 5}) {
                int er = (c & 255) * factor / 10, eg = (c >> 8 & 255) * factor / 10, eb = (c >> 16 & 255) * factor / 10;
                if (Math.abs(r - er) + Math.abs(g - eg) + Math.abs(b - eb) < 30) return true;
            }
        }
        return false;
    }

    private static void createWorld(Minecraft mc) {
        mc.getTutorial().setStep(TutorialSteps.NONE);
        String name = "truescale-selftest-" + System.currentTimeMillis();
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(0L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                mc.screen);
    }

    /** Moves Minecraft's mouse to GUI coordinates through its cursor callback (a GLFW warp would be undone later). */
    private static void moveMouse(Minecraft mc, double guiX, double guiY) {
        long window = mc.getWindow().getWindow();
        GLFWCursorPosCallback callback = GLFW.glfwSetCursorPosCallback(window, null);
        GLFW.glfwSetCursorPosCallback(window, callback);
        if (callback != null) callback.invoke(window, guiX * mc.getWindow().getGuiScale(), guiY * mc.getWindow().getGuiScale());
    }

    private static void moveMouse(Minecraft mc, int[] at) { moveMouse(mc, at[0], at[1]); }

    /** Presses and releases a key through Minecraft's own key callback. */
    private static void pressKey(Minecraft mc, int key) {
        long window = mc.getWindow().getWindow();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(window, null);
        GLFW.glfwSetKeyCallback(window, callback);
        if (callback == null) return;
        int scancode = GLFW.glfwGetKeyScancode(key);
        callback.invoke(window, key, scancode, GLFW.GLFW_PRESS, 0);
        callback.invoke(window, key, scancode, GLFW.GLFW_RELEASE, 0);
    }

    /** Click at the current mouse position, through Minecraft's own mouse button callback. */
    private static void click(Minecraft mc) { click(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT); }

    private static void click(Minecraft mc, int button) {
        press(mc, button, true);
        press(mc, button, false);
    }

    private static void press(Minecraft mc, int button, boolean down) {
        long window = mc.getWindow().getWindow();
        GLFWMouseButtonCallback callback = GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, callback);
        if (callback == null) throw new IllegalStateException("no mouse button callback");
        callback.invoke(window, button, down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
    }

    private static void screenshot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {});
        pass("screenshot screenshots/" + name);
    }

    private static String fmt(double value) { return String.format(java.util.Locale.ROOT, "%.2f", value); }

    private static void pass(String text) { RESULTS.add("PASS " + text); TrueScaleShips.LOGGER.info("[selftest] PASS {}", text); }

    private static void fail(String text) { RESULTS.add("FAIL " + text); TrueScaleShips.LOGGER.error("[selftest] FAIL {}", text); }

    private static void check(boolean ok, String text, boolean now) { if (now) check(ok, text); }

    private static void check(boolean ok, String text) { if (ok) pass(text); else fail(text); }

    private static void next(Phase newPhase) {
        TrueScaleShips.LOGGER.info("[selftest] phase {} -> {} after {} ticks", phase, newPhase, ticks);
        phase = newPhase;
        ticks = 0;
    }

    private static void finish(Minecraft mc) {
        if (phase == Phase.DONE) return;
        phase = Phase.DONE;
        boolean failed = RESULTS.stream().anyMatch(r -> r.startsWith("FAIL"));
        RESULTS.add(failed ? "RESULT FAIL" : "RESULT PASS");
        try {
            Files.write(mc.gameDirectory.toPath().resolve("truescale-selftest.txt"), RESULTS, StandardCharsets.UTF_8);
        } catch (IOException e) {
            TrueScaleShips.LOGGER.error("[selftest] could not write the result file", e);
        }
        RESULTS.forEach(line -> TrueScaleShips.LOGGER.info("[selftest] {}", line));
        mc.stop();
    }
}
