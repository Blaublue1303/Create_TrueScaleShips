package io.github.blaublue1303.truescaleships;

import java.lang.reflect.Method;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.sprocketgames.create_aeronautics_automated_logistics.AutomatedLogisticsClientConfig;

/** Map settings exist since Automated Logistics 0.7.0; with 0.6.2 the defaults are used. */
final class LogisticsCompat {
    private static final ModConfigSpec.BooleanValue ENABLED = findSwitch();
    private static final Method LABEL_SCALE = findLabelScale();

    private LogisticsCompat() {}

    static boolean journeyMapEnabled() {
        if (ENABLED == null) return true;
        try {
            return ENABLED.get();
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

    private static ModConfigSpec.BooleanValue findSwitch() {
        try {
            return (ModConfigSpec.BooleanValue) AutomatedLogisticsClientConfig.class.getField("ENABLE_JOURNEYMAP_INTEGRATION").get(null);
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
