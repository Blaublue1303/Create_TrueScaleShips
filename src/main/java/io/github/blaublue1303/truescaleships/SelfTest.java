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
import journeymap.api.v2.client.fullscreen.IFullscreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.sprocketgames.create_aeronautics_automated_logistics.block.entity.ShipTransponderBlockEntity;
import net.sprocketgames.create_aeronautics_automated_logistics.client.map.ShipMapClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;

/**
 * In-game self test, only with -Dtruescale_ships.selftest=true (CI job "in-game test"). Creates a flat world, builds an
 * 11x5 ship with a transponder, turns it into a Sable ship and checks the whole way: marker from Automated Logistics,
 * scan, size, rotation, minimap outlines, fullscreen map (pixels and tooltip), hidden icons, and the remembered shape
 * once the ship is out of range. Results go to the log and to truescale-selftest.txt in the game directory.
 */
public final class SelfTest {
    private static final String PROPERTY = "truescale_ships.selftest";
    private static final int LENGTH = 11, WIDTH = 5;
    private static final String SHIP_NAME = "Selftest Airship";
    private static final int PHASE_TIMEOUT = 20 * 90;

    private enum Phase { WAIT_TITLE, LOADING_WORLD, WAIT_MARKER, WAIT_LIVE, ROTATE, CHECK_ROTATION, FULLSCREEN, HOVER, ROUTE_HOVER, ROUTE_OFF, ROUTE_ON, FAR_AWAY, DONE }

    private static Phase phase = Phase.WAIT_TITLE;
    private static int ticks;
    private static final List<String> RESULTS = new ArrayList<>();
    private static volatile UUID transponderId;
    private static volatile UUID subLevelId;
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
                    pass("client started with Automated Logistics, Sable and JourneyMap");
                    createWorld(mc);
                    next(Phase.LOADING_WORLD);
                }
            }
            case LOADING_WORLD -> {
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
                check(MinimapOverlays.shownOverlays() > 0 && !MinimapOverlays.failed(), "minimap outline shown (" + MinimapOverlays.shownOverlays() + " overlays)");
                check(TrueScaleShips.hiddenMinimapRefreshes > 0, "minimap icons of Automated Logistics hidden (" + TrueScaleShips.hiddenMinimapRefreshes + " refreshes)");
                check(logisticsMinimapIcons() == 0, "Automated Logistics shows no minimap icon of its own (" + logisticsMinimapIcons() + ")");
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
                openFullscreen();
                next(Phase.FULLSCREEN);
            }
            case FULLSCREEN -> {
                // the first time, JourneyMap shows its "about / what's new" screen instead of the map
                if (!(mc.screen instanceof IFullscreen)) {
                    if (ticks % 40 == 20) {
                        TrueScaleShips.LOGGER.info("[selftest] closing {} and opening the map again", mc.screen == null ? "none" : mc.screen.getClass().getName());
                        mc.setScreen(null);
                        openFullscreen();
                    }
                    if (ticks < 400) return;
                }
                // zoom in a few steps (JourneyMap's "=" key), so that the screenshots show the ship clearly
                if (fullscreenTicks == 20 || fullscreenTicks == 30 || fullscreenTicks == 40) pressKey(mc, GLFW.GLFW_KEY_EQUAL);
                if (fullscreenTicks++ < 60) return;
                check(mc.screen instanceof IFullscreen, "JourneyMap fullscreen map open (" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()) + ")");
                check(FullscreenRenderer.lastDrawnParts >= 1, "ship drawn on the fullscreen map (" + FullscreenRenderer.lastDrawnParts + " parts)");
                check(TrueScaleShips.hiddenFullscreenFrames > 0, "fullscreen icons of Automated Logistics hidden (" + TrueScaleShips.hiddenFullscreenFrames + " frames)");
                IFullscreen fullscreen = (IFullscreen) mc.screen;
                checkPixels(mc, fullscreen);
                screenshot(mc, "truescale-fullscreen.png");
                double[] screen = toScreen(mc, fullscreen, ship().view(true).x(), ship().view(true).z());
                moveMouse(mc, screen[0], screen[1]);
                next(Phase.HOVER);
            }
            case HOVER -> {
                if (ticks < 20) return;
                check(transponderId.equals(FullscreenRenderer.lastTooltipShip), "tooltip when hovering the ship");
                screenshot(mc, "truescale-fullscreen-tooltip.png");
                check(mc.screen instanceof IFullscreen, "map still open");
                IFullscreen fullscreen = (IFullscreen) mc.screen;
                TrackedShip.View view = ship().view(true);
                // a test route from the ship 40 blocks east and 25 south, with a bend
                double sx = view.x(), sz = view.z();
                RouteOverlay.testRoutes = List.of(new RouteOverlay.Route(SHIP_NAME, "Selftest Dock", "Selftest Harbour",
                        mc.level.dimension(), new double[] {sx + 8, sz, sx + 30, sz, sx + 40, sz + 25}));
                double[] bend = toScreen(mc, fullscreen, sx + 35, sz + 12.5);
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
                moveMouse(mc, 3 + 10, 30 + 7);
                next(Phase.ROUTE_OFF);
            }
            case ROUTE_OFF -> {
                if (ticks == 10) {
                    check(FullscreenRenderer.lastButtonHovered, "route button found next to the map's top left corner");
                    click(mc);
                }
                if (ticks < 30) return;
                check(!TrueScaleConfig.SHOW_ROUTES.get() && RouteOverlay.lastDrawnRoutes == 0, "button switches the routes off");
                check(mc.screen instanceof IFullscreen, "map stays open after the click");
                screenshot(mc, "truescale-route-off.png");
                click(mc);
                next(Phase.ROUTE_ON);
            }
            case ROUTE_ON -> {
                if (ticks < 20) return;
                check(TrueScaleConfig.SHOW_ROUTES.get() && RouteOverlay.lastDrawnRoutes >= 1, "button switches the routes on again");
                check(TrueScaleShips.active(), "no error switched the mod off");
                RouteOverlay.testRoutes = List.of();
                mc.setScreen(null);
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

    /** 11 x 5 oak deck, red wool at the bow (east), transponder in the middle; then it becomes a Sable ship. */
    private static void buildShip(IntegratedServer server, UUID playerId) {
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                ServerLevel level = player.serverLevel();
                BlockPos origin = player.blockPosition().offset(6, 1, -2);
                List<BlockPos> blocks = new ArrayList<>();
                for (int x = 0; x < LENGTH; x++) {
                    for (int z = 0; z < WIDTH; z++) {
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

    private static void openFullscreen() throws ReflectiveOperationException {
        Class<?> manager = Class.forName("journeymap.client.ui.UIManager");
        Object instance = manager.getField("INSTANCE").get(null);
        Method open = manager.getMethod("getOrOpenFullscreenMap");
        open.invoke(instance);
    }

    private static double[] toScreen(Minecraft mc, IFullscreen fullscreen, double x, double z) {
        double scale = fullscreen.getUiState().blockSize / ((double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth());
        return new double[] {
                fullscreen.getScreen().width / 2.0 + (x - fullscreen.getCenterBlockX(true)) * scale,
                fullscreen.getScreen().height / 2.0 + (z - fullscreen.getCenterBlockZ(true)) * scale,
                scale};
    }

    /** The deck must really be on screen: most block centres of the ship show the colour of oak planks. */
    private static void checkPixels(Minecraft mc, IFullscreen fullscreen) {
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
                    double[] s = toScreen(mc, fullscreen, Geo.mapX(part.world(), u + 0.5, v + 0.5), Geo.mapZ(part.world(), u + 0.5, v + 0.5));
                    int px = (int) (s[0] * guiScale), py = (int) (s[1] * guiScale);
                    if (px < 0 || py < 0 || px >= image.getWidth() || py >= image.getHeight()) continue;
                    samples++;
                    if (isWood(image.getPixelRGBA(px, py))) wood++;
                }
            }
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

    /** Left click at the current mouse position, through Minecraft's own mouse button callback. */
    private static void click(Minecraft mc) {
        long window = mc.getWindow().getWindow();
        GLFWMouseButtonCallback callback = GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, callback);
        if (callback == null) throw new IllegalStateException("no mouse button callback");
        callback.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0);
        callback.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0);
    }

    private static void screenshot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {});
        pass("screenshot screenshots/" + name);
    }

    private static String fmt(double value) { return String.format(java.util.Locale.ROOT, "%.2f", value); }

    private static void pass(String text) { RESULTS.add("PASS " + text); TrueScaleShips.LOGGER.info("[selftest] PASS {}", text); }

    private static void fail(String text) { RESULTS.add("FAIL " + text); TrueScaleShips.LOGGER.error("[selftest] FAIL {}", text); }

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
