package io.github.blaublue1303.truescaleships;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * One frame of an open fullscreen map, whichever map mod draws it: the block in the middle of the screen and the GUI
 * pixels per block. North is up.
 */
record MapView(Screen screen, GuiGraphics graphics, ResourceKey<Level> dimension, double centerX, double centerZ,
               double scale, int mouseX, int mouseY, Mover mover) {
    /** Moves the map so that this block is in the middle. */
    interface Mover {
        void centerOn(double x, double z) throws ReflectiveOperationException;
    }

    int width() { return screen.width; }

    int height() { return screen.height; }

    // The map centre is subtracted in double precision, far away from spawn floats would jitter.
    double screenX(double worldX) { return screen.width / 2.0 + (worldX - centerX) * scale; }

    double screenY(double worldZ) { return screen.height / 2.0 + (worldZ - centerZ) * scale; }

    double mouseWorldX() { return centerX + (mouseX - screen.width / 2.0) / scale; }

    double mouseWorldZ() { return centerZ + (mouseY - screen.height / 2.0) / scale; }
}
