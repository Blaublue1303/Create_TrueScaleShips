package io.github.blaublue1303.truescaleships;

import java.lang.reflect.Method;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.sprocketgames.create_aeronautics_automated_logistics.AutomatedLogisticsClientConfig;

/** Map settings exist since Automated Logistics 0.7.0; with older versions the defaults are used. */
final class LogisticsCompat {
    private static final ModConfigSpec.BooleanValue JOURNEYMAP = findSwitch("ENABLE_JOURNEYMAP_INTEGRATION");
    private static final ModConfigSpec.BooleanValue XAERO = findSwitch("ENABLE_XAERO_MAPS_INTEGRATION");
    private static final Method LABEL_SCALE = findLabelScale();

    private LogisticsCompat() {}

    static boolean journeyMapEnabled() { return isOn(JOURNEYMAP); }

    static boolean xaeroEnabled() { return isOn(XAERO); }

    private static boolean isOn(ModConfigSpec.BooleanValue value) {
        if (value == null) return true;
        try {
            return value.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    static float labelScale() {
        if (LABEL_SCALE == null) return 1;
        try {
            return (float) LABEL_SCALE.invoke(null);
        } catch (ReflectiveOperationException exception) {
            return 1;
        }
    }

    private static ModConfigSpec.BooleanValue findSwitch(String name) {
        try {
            return (ModConfigSpec.BooleanValue) AutomatedLogisticsClientConfig.class.getField(name).get(null);
        } catch (ReflectiveOperationException | ClassCastException olderVersion) {
            return null;
        }
    }

    private static Method findLabelScale() {
        try {
            Method method = AutomatedLogisticsClientConfig.class.getMethod("mapMarkerLabelScale");
            return method.getReturnType() == float.class ? method : null;
        } catch (NoSuchMethodException olderVersion) {
            return null;
        }
    }
}
