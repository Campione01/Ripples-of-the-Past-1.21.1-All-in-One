package rotp.core.client.cosmos;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.LightTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The entity id a shader pack reads from the vertices it is given, set around the drawing of an effect's own geometry: a pack that
 * declares a marker finds its pixels by that id. Only such a pack reads ids as the effect means them; any other could mean anything
 * by them, so it gets 0 and lights the geometry itself, from block light. Without the pack's capture nothing is set.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosEntityIds {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int NO_ENTITY_ID = 0;
    /** What geometry under a declaring pack takes: the pack lights it by its id alone. */
    public static final int EMISSIVE_LIGHT = LightTexture.pack(0, 0);
    /** What geometry under any other pack takes: lit as a plain entity, from full block light. */
    public static final int FALLBACK_LIGHT = LightTexture.pack(15, 0);
    private static boolean captureFailureLogged;

    @FunctionalInterface
    public interface Write<T> {
        /** @param captured whether the id is in effect for what is written */
        T write(boolean captured);
    }

    private CosmosEntityIds() {}

    /** Whether ids can be given at all: without it a declaring pack cannot find an effect's geometry. */
    public static boolean available() {
        return Capture.ACCESS != null;
    }

    /** Runs {@code write} with {@code entityId} captured in the vertices it writes; the id before stays for the next entity. */
    public static <T> T withEntityId(int entityId, Write<T> write) {
        Capture capture = Capture.ACCESS;
        if (capture == null) {
            return write.write(false);
        }
        int previousId;
        try {
            previousId = (int) capture.getter.invokeExact();
        } catch (Throwable error) {
            rethrowFatal(error);
            logCaptureFallback(error);
            return write.write(false);
        }
        try {
            set(capture, entityId);
            return write.write(true);
        } finally {
            set(capture, previousId);
        }
    }

    /** Inside {@link #withEntityId}, where the capture is in effect: the id the next vertices take. */
    public static void nextEntityId(int entityId) {
        set(Capture.ACCESS, entityId);
    }

    private static void set(Capture capture, int entityId) {
        try {
            capture.setter.invokeExact(entityId);
        } catch (Throwable error) {
            rethrowFatal(error);
            throw new IllegalStateException("Could not set the entity id for a cosmos effect's geometry", error);
        }
    }

    private static void rethrowFatal(Throwable error) {
        if (error instanceof Error fatal && !(fatal instanceof LinkageError)) {
            throw fatal;
        }
    }

    private static void logCaptureFallback(Throwable error) {
        if (!captureFailureLogged) {
            captureFailureLogged = true;
            LOGGER.warn("Cosmos effects cannot capture shader pack entity ids; using block-light emissiveness.", error);
        }
    }

    private record Capture(MethodHandle getter, MethodHandle setter) {
        private static final Capture ACCESS = resolve();

        private static Capture resolve() {
            try {
                Class<?> type = CosmosEntityIds.class.getClassLoader().loadClass("net.irisshaders.iris.uniforms.CapturedRenderingState");
                var lookup = MethodHandles.publicLookup();
                Object instance = lookup.findStaticGetter(type, "INSTANCE", type).invoke();
                return new Capture(
                        lookup.findVirtual(type, "getCurrentRenderedEntity", MethodType.methodType(int.class)).bindTo(instance),
                        lookup.findVirtual(type, "setCurrentEntity", MethodType.methodType(void.class, int.class)).bindTo(instance));
            } catch (Throwable error) {
                rethrowFatal(error);
                logCaptureFallback(error);
                return null;
            }
        }
    }
}
