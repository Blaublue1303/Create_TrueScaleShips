package io.github.blaublue1303.truescaleships;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** One card of the settings panel: a config value with a control to change it. Changes show on the map at once. */
abstract class Setting {
    final String key;
    private final ModConfigSpec.ConfigValue<?> config;

    private Setting(String key, ModConfigSpec.ConfigValue<?> value) {
        this.key = key;
        this.config = value;
    }

    Component label() { return Component.translatable("truescale_ships.config." + key); }

    /** The config file has English names for its options, the player sees translated ones. */
    String tooltip() {
        String text = Component.translatable("truescale_ships.config." + key + ".tooltip").getString();
        for (Enum<?>[] options : List.<Enum<?>[]>of(TrueScaleConfig.NameMode.values(), TrueScaleConfig.RouteColors.values(), TrueScaleConfig.TrailMode.values())) {
            for (Enum<?> option : options) text = text.replaceAll("\\b" + option.name() + "\\b", Matcher.quoteReplacement(name(option).getString()));
        }
        return text;
    }

    private static Component name(Enum<?> option) { return Component.translatable("truescale_ships.value." + option.name().toLowerCase(Locale.ROOT)); }

    void reset() { reset(config); }

    private static <T> void reset(ModConfigSpec.ConfigValue<T> value) { change(value, value.getDefault()); }

    private static <T> void change(ModConfigSpec.ConfigValue<T> value, T now) {
        value.set(now);
        TrueScaleConfig.changed();
    }

    /** Width of the control at the right end of the card. */
    abstract int width();

    abstract void draw(GuiGraphics graphics, Font font, int x, int y, boolean hovered);

    /** One notch of the mouse wheel. */
    abstract void step(int direction);

    /** Mouse button went down x pixels right of the control's left edge (negative: on the label). */
    void press(double x, boolean right) { step(right ? -1 : 1); }

    /** True if the control follows the mouse while the button is down. */
    boolean draggable() { return false; }

    void drag(double x) {}

    static Setting toggle(String key, ModConfigSpec.BooleanValue value) {
        return new Setting(key, value) {
            @Override
            int width() { return CreateUi.SWITCH_W; }

            @Override
            void draw(GuiGraphics graphics, Font font, int x, int y, boolean hovered) {
                CreateUi.toggle(graphics, x, y + 6, TrueScaleConfig.isOn(value));
            }

            @Override
            void step(int direction) {
                change(value, !TrueScaleConfig.isOn(value));
                CreateUi.click();
            }
        };
    }

    static Setting number(String key, ModConfigSpec.DoubleValue value, double min, double max, double step) {
        return new Slider(key, value, min, max, step) {
            @Override
            double get() { return TrueScaleConfig.get(value); }

            @Override
            void set(double now) { change(value, now); }

            @Override
            String text() { return String.format(Locale.ROOT, step < 0.1 ? "%.2f" : "%.1f", get()); }
        };
    }

    static Setting number(String key, ModConfigSpec.IntValue value, int min, int max) {
        return new Slider(key, value, min, max, 1) {
            @Override
            double get() { return TrueScaleConfig.<Integer>get(value); }

            @Override
            void set(double now) { change(value, (int) Math.round(now)); }

            @Override
            String text() { return Integer.toString((int) get()); }
        };
    }

    private abstract static class Slider extends Setting {
        private static final int TRACK = 52, TEXT = 26;
        private final double low, high, notch;

        Slider(String key, ModConfigSpec.ConfigValue<?> value, double min, double max, double step) {
            super(key, value);
            low = min;
            high = max;
            notch = step;
        }

        abstract double get();

        abstract void set(double now);

        abstract String text();

        private double position() { return Math.clamp((get() - low) / (high - low), 0.0, 1.0); }

        /** Rounded to whole steps, so that sliding never leaves values like 1.2374. */
        private void move(double wanted) {
            double now = Math.clamp(Math.round(Math.round(wanted / notch) * notch * 1000) / 1000.0, low, high);
            if (Math.abs(now - get()) < 1e-9) return;
            set(now);
            CreateUi.tick(position());
        }

        @Override
        int width() { return TEXT + TRACK; }

        @Override
        void draw(GuiGraphics graphics, Font font, int x, int y, boolean hovered) {
            String text = text();
            graphics.drawString(font, text, x + TEXT - 5 - font.width(text), y + 5, CreateUi.TEXT_DARK, false);
            int left = x + TEXT, knob = left + (int) Math.round(position() * (TRACK - 5));
            graphics.fill(left, y + 7, left + TRACK, y + 11, 0xFFD2B08A);
            graphics.fill(left, y + 8, left + TRACK, y + 11, 0xFFF0D9BC);
            graphics.fill(left, y + 8, knob, y + 11, 0xFF6A869F);
            graphics.fill(knob, y + 4, knob + 5, y + 14, CreateUi.TEXT_DARK);
            graphics.fill(knob + 1, y + 5, knob + 4, y + 13, hovered ? 0xFFF4D78A : 0xFFC9996B);
        }

        @Override
        void step(int direction) { move(get() + direction * notch); }

        @Override
        void press(double x, boolean right) {
            if (right || x < TEXT - 3) super.press(x, right);
            else drag(x);
        }

        @Override
        boolean draggable() { return true; }

        @Override
        void drag(double x) { move(low + (high - low) * Math.clamp((x - TEXT - 2.5) / (TRACK - 5), 0.0, 1.0)); }
    }

    static <E extends Enum<E>> Setting choice(String key, ModConfigSpec.EnumValue<E> value, Class<E> type) {
        E[] all = type.getEnumConstants();
        return new Setting(key, value) {
            @Override
            int width() { return 78; }

            @Override
            void draw(GuiGraphics graphics, Font font, int x, int y, boolean hovered) {
                CreateUi.field(graphics, x, y + 3, width(), hovered);
                E now = TrueScaleConfig.get(value);
                CreateUi.centred(graphics, font, name(now), x + width() / 2, y + 4, width() - 4, CreateUi.TEXT_DARK);
                // one dot per option
                int left = x + width() / 2 - all.length * 2;
                for (E option : all) graphics.fill(left + option.ordinal() * 4, y + 13, left + option.ordinal() * 4 + 3, y + 14, option == now ? CreateUi.TEXT_DARK : 0xFFD2B08A);
            }

            @Override
            void step(int direction) {
                int next = Math.floorMod(TrueScaleConfig.get(value).ordinal() + direction, all.length);
                change(value, all[next]);
                CreateUi.tick(next / (double) all.length);
            }
        };
    }

    /** A row of paint pots; a colour typed into the config file gets a pot of its own. */
    static Setting color(String key, ModConfigSpec.ConfigValue<String> value, int fallback, int... palette) {
        return new Setting(key, value) {
            private static final int POT = 9;

            private int selected() {
                int now = TrueScaleConfig.rgb(value, fallback);
                for (int i = 0; i < palette.length; i++) if (palette[i] == now) return i;
                return -1;
            }

            @Override
            int width() { return palette.length * POT; }

            @Override
            void draw(GuiGraphics graphics, Font font, int x, int y, boolean hovered) {
                int selected = selected();
                if (selected < 0) pot(graphics, x - POT - 3, y, TrueScaleConfig.rgb(value, fallback), true);
                for (int i = 0; i < palette.length; i++) pot(graphics, x + i * POT, y, palette[i], i == selected);
            }

            private void pot(GuiGraphics graphics, int x, int y, int rgb, boolean chosen) {
                int grow = chosen ? 2 : 0;
                graphics.fill(x, y + 5 - grow, x + 8, y + 13 + grow, chosen ? CreateUi.TEXT_DARK : 0xFFB59370);
                graphics.fill(x + 1, y + 6 - grow, x + 7, y + 12 + grow, 0xFF000000 | rgb);
            }

            private void choose(int index) {
                change(value, String.format(Locale.ROOT, "#%06X", palette[index]));
                CreateUi.tick(index / (double) palette.length);
            }

            @Override
            void step(int direction) { choose(Math.floorMod(selected() + direction, palette.length)); }

            @Override
            void press(double x, boolean right) {
                if (x < 0) super.press(x, right);
                else choose(Math.min(palette.length - 1, (int) (x / POT)));
            }
        };
    }
}
