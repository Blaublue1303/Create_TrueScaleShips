package io.github.blaublue1303.truescaleships;

import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Xaero's World Map has no API for overlays, so its view is read by reflection, from the same fields as Automated
 * Logistics and Create's train map read it. If a field is missing, Automated Logistics draws its own icons there.
 */
public final class XaeroWorldMap {
    static final String SCREEN = "xaero.map.gui.GuiMap";
    private static Field cameraX, cameraZ, scale, dimension, destination;
    private static boolean unavailable;

    private XaeroWorldMap() {}

    /** True while this mod draws the ships on Xaero's World Map. */
    public static boolean draws() { return TrueScaleShips.active() && !unavailable; }

    static void onScreenRender(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!draws() || !LogisticsCompat.xaeroEnabled() || !isMap(screen)) return;
        MapView view;
        try {
            view = view(screen, event);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            unavailable = true;
            TrueScaleShips.LOGGER.warn("Could not read the view of Xaero's World Map, Automated Logistics shows its own icons there", exception);
            return;
        }
        if (view != null) FullscreenRenderer.render(view);
    }

    static boolean isMap(Screen screen) { return screen != null && screen.getClass().getName().equals(SCREEN); }

    @SuppressWarnings("unchecked")
    private static MapView view(Screen screen, ScreenEvent.Render.Post event) throws ReflectiveOperationException {
        if (cameraX == null) {
            Class<?> type = screen.getClass();
            cameraZ = field(type, "cameraZ");
            scale = field(type, "scale");
            dimension = field(type, "lastViewedDimensionId");
            destination = field(type, "cameraDestination");
            cameraX = field(type, "cameraX");
        }
        // null until the map of the world is loaded
        ResourceKey<Level> viewed = (ResourceKey<Level>) dimension.get(screen);
        double pixelsPerBlock = scale.getDouble(screen) / Minecraft.getInstance().getWindow().getGuiScale();
        if (viewed == null || !(pixelsPerBlock > 0)) return null;
        return new MapView(screen, event.getGuiGraphics(), viewed, cameraX.getDouble(screen), cameraZ.getDouble(screen), pixelsPerBlock,
                event.getMouseX(), event.getMouseY(),
                (x, z) -> destination.set(screen, new int[] {(int) Math.round(x), (int) Math.round(z)}));
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
