package rotp.core.client.cosmos;

import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_FIELD;

import java.lang.invoke.MethodHandle;

import net.minecraft.client.renderer.LightTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

/**
 * The entity id a shader pack reads from the vertices it is given, set around the drawing of an effect's own geometry: a pack that
 * declares a marker finds its pixels by that id. Only such a pack reads ids as the effect means them; any other could mean anything
 * by them, so it gets 0 and lights the geometry itself, from block light. Without the pack's capture nothing is set.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosEntityIds {
    private static final String STATE = "net/irisshaders/iris/uniforms/CapturedRenderingState";
    private static final Member INSTANCE = new Member(STATIC_FIELD, STATE, "INSTANCE", "L" + STATE + ";");
    private static final Member GET = new Member(INSTANCE_METHOD, STATE, "getCurrentRenderedEntity", "()I");
    private static final Member SET = new Member(INSTANCE_METHOD, STATE, "setCurrentEntity", "(I)V");
    private static final RenderHook IDS = new RenderHook("cosmos-iris-entity-id", SET);

    public static final int NO_ENTITY_ID = 0;
    /** What geometry under a declaring pack takes: the pack lights it by its id alone. */
    public static final int EMISSIVE_LIGHT = LightTexture.pack(0, 0);
    /** What geometry under any other pack takes: lit as a plain entity, from full block light. */
    public static final int FALLBACK_LIGHT = LightTexture.pack(15, 0);

    @FunctionalInterface
    public interface Write<T> {
        /** @param captured whether the id is in effect for what is written */
        T write(boolean captured);
    }

    private CosmosEntityIds() {}

    /** Whether ids can be given at all: without it a declaring pack cannot find an effect's geometry. */
    public static boolean available() {
        return capture() != null;
    }

    /** Runs {@code write} with {@code entityId} captured in the vertices it writes; the id before stays for the next entity. */
    public static <T> T withEntityId(int entityId, Write<T> write) {
        Capture capture = capture();
        if (capture == null) {
            return write.write(false);
        }
        int previousId;
        try {
            previousId = (int) capture.getter.invokeExact();
        } catch (Throwable error) {
            IDS.failCall(GET, error);
            return write.write(false);
        }
        try {
            if (capture.set(entityId)) {
                return write.write(true);
            }
        } finally {
            // Restore after the callback and after a failed write attempt, even if the guard now has the branch off.
            capture.set(previousId);
        }
        return write.write(false);
    }

    /** Inside {@link #withEntityId}, where the capture is in effect: the id the next vertices take. */
    public static void nextEntityId(int entityId) {
        Capture capture = capture();
        if (capture != null) {
            capture.set(entityId);
        }
    }

    private static Capture capture() {
        return !IDS.isUnavailable() && RenderHook.isLoaded("iris") ? Capture.ACCESS : null;
    }

    private record Capture(MethodHandle getter, MethodHandle setter) {
        private static final Capture ACCESS = resolve();

        private static Capture resolve() {
            try {
                MethodHandle instanceGetter = INSTANCE.resolve();
                MethodHandle getter = GET.resolve();
                MethodHandle setter = SET.resolve();
                Object instance = instanceGetter.invoke();
                if (instance != null) {
                    return new Capture(getter.bindTo(instance), setter.bindTo(instance));
                }
                IDS.fail("null " + INSTANCE.label());
            } catch (ReflectiveOperationException error) {
                IDS.fail(error.getMessage());
            } catch (Throwable error) {
                IDS.failCall(INSTANCE, error);
            }
            return null;
        }

        private boolean set(int entityId) {
            try {
                setter.invokeExact(entityId);
                return true;
            } catch (Throwable error) {
                IDS.failCall(SET, error);
                return false;
            }
        }
    }
}
