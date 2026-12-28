package rotp.addons.twoh.client.overwrite.fx;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.Entity;
import rotp.core.util.mod.LogOnce;

/**
 * The core's individual clock (FW-CORE 8ae45535): EntityTimeRates#personalRate(entity) and
 * isPersonallyFrozen(entity), synced to the client by the core's TrTimeFlowEntityPacket. An older core has no such
 * class, so it is looked up once by name; without it {@link #rate} is NaN and no individual time effect is drawn.
 */
public final class CoreClock {
    static final String CLASS = "rotp.core.api.time.EntityTimeRates";
    static final String RATE = "personalRate";
    static final String FROZEN = "isPersonallyFrozen";

    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static MethodHandle rate;
    @Nullable
    private static MethodHandle frozen;
    private static boolean looked;
    private static boolean failed;

    private CoreClock() {}

    private static void look() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            Class<?> c = Class.forName(CLASS, false, CoreClock.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            rate = lookup.findStatic(c, RATE, MethodType.methodType(float.class, Entity.class));
            frozen = lookup.findStatic(c, FROZEN, MethodType.methodType(boolean.class, Entity.class));
        }
        catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            rate = null;
            frozen = null;
        }
    }

    /** Whether this core has the individual clock. */
    public static boolean available() {
        look();
        return rate != null && frozen != null && !failed;
    }

    /** The entity's own rate as the core has it here (0 still, 1 none); NaN when this core cannot say. */
    public static float rate(Entity entity) {
        if (!available()) {
            return Float.NaN;
        }
        try {
            if ((boolean) frozen.invokeExact(entity)) {
                return 0F;
            }
            float r = (float) rate.invokeExact(entity);
            return Float.isFinite(r) && r >= 0F ? r : 1F;
        }
        catch (Throwable t) {
            // a core whose call breaks is treated as one without it, not retried every frame
            failed = true;
            LogOnce.warn(LOGGER, null, "The core's personal clock failed; effects run at normal speed", t);
            return Float.NaN;
        }
    }
}
