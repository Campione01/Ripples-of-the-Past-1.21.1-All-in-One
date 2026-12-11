package rotp.addons.kingcrimson.client.shatter;

import static rotp.addons.kingcrimson.compat.render.KingCrimsonRenderHooks.AR_ACCELERATED;
import static rotp.addons.kingcrimson.compat.render.KingCrimsonRenderHooks.AR_ENTITY;
import static rotp.addons.kingcrimson.compat.render.KingCrimsonRenderHooks.AR_STACK;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Deque;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import rotp.addons.kingcrimson.client.KingCrimsonTemporalClientState;
import rotp.addons.kingcrimson.compat.render.KingCrimsonRenderHooks;
import rotp.addons.kingcrimson.compat.render.KingCrimsonRenderHooks.AcceleratedStackOwners;

public final class KingCrimsonShatterDiagnostics {
    private static final String PREFIX = "rotp.kingcrimson.shatter.";
    public static final boolean ENABLED = Boolean.getBoolean(PREFIX + "diagnostics");
    public static final boolean NIGHT_OFF = ENABLED && Boolean.getBoolean(PREFIX + "nightOff");
    public static final boolean VELOCITY_OFF = ENABLED && Boolean.getBoolean(PREFIX + "velocityOff");
    // Paired presses in one client: each new erase has the loose blocks on, then off, then on again.
    private static final boolean LOOSE_BLOCKS_ALTERNATE = Boolean.getBoolean(PREFIX + "looseAlternate");
    private static boolean looseBlocksOff;
    // The same for the universe's fade at the return on a pack that does not declare the void.
    private static final boolean RETURN_FADE_ALTERNATE = Boolean.getBoolean(PREFIX + "returnFadeAlternate");
    private static boolean returnFadeOff;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static String lastSample;
    private static boolean failed;
    private static ArReadback readback;

    private KingCrimsonShatterDiagnostics() {}

    static boolean looseBlocksOn() {
        return !looseBlocksOff;
    }

    static boolean returnFadeOn() {
        return !returnFadeOff;
    }

    /** A new erase's session: with an alternation on, its loose blocks or its return fade are the other way from the last one's. */
    static void nextErase() {
        if (LOOSE_BLOCKS_ALTERNATE) {
            looseBlocksOff = !looseBlocksOff;
            LOGGER.info("King Crimson shatter diagnostics: loose blocks {} for this erase", looseBlocksOff ? "off" : "on");
        }
        if (RETURN_FADE_ALTERNATE) {
            returnFadeOff = !returnFadeOff;
            LOGGER.info("King Crimson shatter diagnostics: return fade {} for this erase", returnFadeOff ? "off" : "on");
        }
    }

    public static void afterLevel() {
        var owners = KingCrimsonRenderHooks.acceleratedStackOwners();
        if (owners == null || !ENABLED || failed) return;
        try {
            if (readback == null) readback = ArReadback.bind(owners);
            boolean erase = KingCrimsonTemporalClientState.localTimeErase();
            String sample = erase + ":" + Minecraft.getInstance().smartCull + ":"
                    + ArReadback.depth(readback.entityStack) + ":" + ArReadback.depth(readback.itemStack)
                    + ":" + ArReadback.depth(readback.textStack) + ":" + (boolean) readback.accelerated.invokeExact();
            if (!sample.equals(lastSample)) {
                lastSample = sample;
                LOGGER.info("King Crimson shatter AR probe [erase:smartCull:entity:item:text:accelerated]={}", sample);
            }
        } catch (Throwable failure) {
            if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            failed = true;
            KingCrimsonRenderHooks.reportAcceleratedReadFailure(failure);
        }
    }

    private record ArReadback(MethodHandle entityStack, MethodHandle itemStack, MethodHandle textStack,
            MethodHandle accelerated) {
        private static ArReadback bind(AcceleratedStackOwners owners) throws ReflectiveOperationException {
            var entity = lookup(AR_ENTITY);
            return new ArReadback(stack(owners.entity()), stack(owners.item()), stack(owners.text()),
                    entity.findStatic(entity.lookupClass(), AR_ACCELERATED, MethodType.methodType(boolean.class)));
        }

        private static MethodHandles.Lookup lookup(String owner) throws ReflectiveOperationException {
            Class<?> type = KingCrimsonShatterDiagnostics.class.getClassLoader().loadClass(owner.replace('/', '.'));
            return MethodHandles.privateLookupIn(type, MethodHandles.lookup());
        }

        private static MethodHandle stack(String owner) throws ReflectiveOperationException {
            // The lookup needs private access to the declaring class found in the raw bytes.
            var lookup = lookup(owner);
            return lookup.findStaticGetter(lookup.lookupClass(), AR_STACK, Deque.class);
        }

        private static int depth(MethodHandle stack) throws Throwable {
            return ((Deque<?>) stack.invokeExact()).size();
        }
    }
}
