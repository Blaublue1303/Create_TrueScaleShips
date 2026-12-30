package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Drawing helpers in the look of Create's Stock Keeper: wooden panel, paper cards and switches. The textures are read
 * from the installed Create, they are not copied into this mod. No Create classes are needed.
 */
final class CreateUi {
    private static final ResourceLocation CATEGORIES = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/stock_keeper_categories.png");
    private static final ResourceLocation WIDGETS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/widgets.png");
    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/icons.png");

    static final int TEXT = 0xFF656565, TEXT_DARK = 0xFF714A40, TEXT_MUTED = 0xFFB59370, TEXT_HEADER = 0xFF3D3C48, MARK = 0xFF8C5D4B;
    static final int CARD = 18, ROW = 20, HEADER = 18, BOTTOM = 2, FOOTER = 32;
    static final int SWITCH_W = 12, SWITCH_H = 7;

    private CreateUi() {}

    // ---- panel ------------------------------------------------------------------------------------------------------

    /** Blue strip with the start of the wood below it. */
    static void header(GuiGraphics graphics, int x, int y, int width) { band(graphics, x, y, width, 0, HEADER); }

    static void wood(GuiGraphics graphics, int x, int y, int width, int height) {
        for (int offset = 0; offset < height; offset += 20) band(graphics, x, y + offset, width, 32, Math.min(20, height - offset));
    }

    static void bottom(GuiGraphics graphics, int x, int y, int width) { band(graphics, x, y, width, 79, BOTTOM); }

    /** Grey strip at the bottom with a framed button at its right end; the button is 18 x 18 at (width - 25, 7). */
    static void footer(GuiGraphics graphics, int x, int y, int width) {
        graphics.blit(CATEGORIES, x, y, 32, 79, 4, FOOTER);
        graphics.blit(CATEGORIES, x + 4, y, width - 36, FOOTER, 100, 79, 1, FOOTER, 256, 256);
        graphics.blit(CATEGORIES, x + width - 32, y, 192, 79, 32, FOOTER);
    }

    /** One horizontal band of Create's 192 pixels wide window, stretched, with its 4 pixels wide edges kept. */
    private static void band(GuiGraphics graphics, int x, int y, int width, int v, int height) {
        graphics.blit(CATEGORIES, x, y, 32, v, 4, height);
        graphics.blit(CATEGORIES, x + 4, y, width - 8, height, 100, v, 1, height, 256, 256);
        graphics.blit(CATEGORIES, x + width - 4, y, 220, v, 4, height);
    }

    // ---- cards ------------------------------------------------------------------------------------------------------

    /** Paper card: its ring takes the first 7 pixels, its text starts at about 14. */
    static void card(GuiGraphics graphics, int x, int y, int width, boolean selected, boolean hovered, boolean dimmed) {
        float shade = dimmed ? 0.72f : hovered ? 0.92f : 1;
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(selected ? 0.8f * shade : shade, selected ? 0.88f * shade : shade, shade, 1);
        graphics.blit(CATEGORIES, x, y, 38, 159, 12, CARD);
        graphics.blit(CATEGORIES, x + 12, y, width - 15, CARD, 100, 159, 1, CARD, 256, 256);
        graphics.blit(CATEGORIES, x + width - 3, y, 206, 159, 3, CARD);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** Sunken field on a card, for values. */
    static void field(GuiGraphics graphics, int x, int y, int width, boolean hovered) {
        graphics.fill(x, y, x + width, y + 12, hovered ? 0xFFE8C9A0 : 0xFFF0D9BC);
        graphics.fill(x, y, x + width, y + 1, 0xFFD2B08A);
    }

    static void toggle(GuiGraphics graphics, int x, int y, boolean on) {
        RenderSystem.enableBlend();
        graphics.blit(WIDGETS, x, y, 219, on ? 19 : 27, SWITCH_W, SWITCH_H, 256, 256);
    }

    /** Create's train map button without its rail icon: left edge, stretched empty middle, right part with the switch. */
    static void mapButton(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hovered) {
        float shade = hovered ? 1.35f : 1;
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(shade, shade, shade, 1);
        graphics.blit(WIDGETS, x, y, 2, height, 219, 4, 2, height, 256, 256);
        graphics.blit(WIDGETS, x + 2, y, 15, height, 238, 4, 1, height, 256, 256);
        graphics.blit(WIDGETS, x + 17, y, width - 17, height, 236, 4, width - 17, height, 256, 256);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        toggle(graphics, x + 18, y + 3, on);
    }

    /** One of Create's 16 x 16 icons, by its column and row on the sheet. */
    static void icon(GuiGraphics graphics, int x, int y, int column, int row, int rgb) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
        graphics.blit(ICONS, x, y, column * 16, row * 16, 16, 16, 256, 256);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** Eye, 9 x 7 pixels; closed for hidden things. */
    static void eye(GuiGraphics graphics, int x, int y, boolean open, int argb) {
        if (open) {
            graphics.fill(x + 2, y, x + 7, y + 1, argb);
            graphics.fill(x + 1, y + 1, x + 2, y + 2, argb);
            graphics.fill(x + 7, y + 1, x + 8, y + 2, argb);
            graphics.fill(x, y + 2, x + 1, y + 4, argb);
            graphics.fill(x + 8, y + 2, x + 9, y + 4, argb);
            graphics.fill(x + 3, y + 2, x + 6, y + 4, argb);
            graphics.fill(x + 1, y + 4, x + 2, y + 5, argb);
            graphics.fill(x + 7, y + 4, x + 8, y + 5, argb);
            graphics.fill(x + 2, y + 5, x + 7, y + 6, argb);
        } else {
            graphics.fill(x, y + 2, x + 1, y + 3, argb);
            graphics.fill(x + 8, y + 2, x + 9, y + 3, argb);
            graphics.fill(x + 1, y + 3, x + 8, y + 4, argb);
            for (int lash = 1; lash < 8; lash += 3) graphics.fill(x + lash, y + 4, x + lash + 1, y + 6, argb);
        }
    }

    /** Gold line at the right edge of a list that is longer than its panel. */
    static void scrollBar(GuiGraphics graphics, int x, int y, int height, int first, int shown, int total) {
        if (total <= shown) return;
        int thumb = Math.max(8, height * shown / total);
        int top = y + (height - thumb) * first / (total - shown);
        graphics.fill(x, y, x + 2, y + height, 0x60301810);
        graphics.fill(x, top, x + 2, top + thumb, 0xFFF4D78A);
    }

    /** An item of Create, for example its wrench; nothing if there is no such item. */
    static void item(GuiGraphics graphics, String name, int x, int y, float size) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", name)));
        if (stack.isEmpty()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(size / 16, size / 16, 1);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    // ---- text and sound ---------------------------------------------------------------------------------------------

    static String fit(Font font, String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    static void centred(GuiGraphics graphics, Font font, Component text, int middle, int y, int width, int argb) {
        String fitting = fit(font, text.getString(), width);
        graphics.drawString(font, fitting, middle - font.width(fitting) / 2, y, argb, false);
    }

    static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    /** The tick of Create's scroll fields, higher towards the end of the range (0 to 1). */
    static void tick(double position) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.5f + 0.3f * (float) position));
    }
}
