package rotp.core.client.cosmos;

import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_FIELD;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.function.Function;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

/**
 * Occlusion culling switched off while an effect's own geometry replaces the terrain under a shader pack: the terrain that would
 * hide entities is not drawn, so vanilla's smart cull and EntityCulling must not hide them either. One switch for the client.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosCulling {
    private static final String BASE = "dev/tr7zw/entityculling/EntityCullingModBase";
    private static final String CULLABLE = "dev/tr7zw/entityculling/access/Cullable";
    private static final Member INSTANCE = new Member(STATIC_FIELD, BASE, "instance", "L" + BASE + ";");
    private static final Member REGISTER = new Member(INSTANCE_METHOD, BASE, "addDynamicEntityWhitelist",
            "(Ljava/util/function/Function;)V");
    private static final Member GET_CULLED = new Member(INSTANCE_METHOD, CULLABLE, "isCulled", "()Z");
    private static final Member SET_CULLED = new Member(INSTANCE_METHOD, CULLABLE, "setCulled", "(Z)V");
    private static final RenderHook WHITELIST = new RenderHook("cosmos-entity-culling-whitelist", REGISTER);

    // EntityCulling may evaluate its predicate on its own thread.
    private static volatile boolean cullOverridden;
    private static boolean previousSmartCull;
    private static boolean cullGraphDirty;
    private static boolean whitelistRegistered;

    private CosmosCulling() {}

    public static void sync(boolean active) {
        if (active == cullOverridden) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (active) {
            previousSmartCull = minecraft.smartCull;
            minecraft.smartCull = false;
        } else {
            minecraft.smartCull = previousSmartCull;
        }
        cullOverridden = active;
        cullGraphDirty = minecraft.level != null;
    }

    /** At AFTER_SKY, once Iris has finished its shadows: invalidates the terrain visibility before the main pass. */
    public static void refreshTerrainVisibility() {
        if (!cullGraphDirty) return;
        cullGraphDirty = false;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) minecraft.levelRenderer.needsUpdate();
    }

    /** At client setup, once: EntityCulling then leaves every entity drawn while the override is on. */
    public static synchronized void registerEntityCullingWhitelist() {
        if (whitelistRegistered || WHITELIST.isUnavailable() || !RenderHook.isLoaded("entityculling")) {
            return;
        }
        whitelistRegistered = EntityCulling.register();
    }

    private static final class EntityCulling {
        private static boolean register() {
            try {
                MethodHandle instanceGetter = INSTANCE.resolve();
                MethodHandle register = REGISTER.resolve();
                MethodHandle get = GET_CULLED.resolve();
                Class<?> cullable = get.type().parameterType(0);
                MethodHandle isCulled = get.asType(MethodType.methodType(boolean.class, Entity.class));
                MethodHandle setCulled = SET_CULLED.resolve().asType(MethodType.methodType(void.class, Entity.class, boolean.class));
                Object instance = instanceGetter.invoke();
                if (instance == null) {
                    WHITELIST.fail("null " + INSTANCE.label());
                    return false;
                }
                Function<Entity, Boolean> whitelist = entity -> {
                    if (!cullOverridden || WHITELIST.isUnavailable() || !cullable.isInstance(entity)) {
                        return false;
                    }
                    try {
                        // The whitelist skips a new occlusion test but does not clear an existing result.
                        if ((boolean) isCulled.invokeExact(entity)) {
                            setCulled.invokeExact(entity, false);
                        }
                        return true;
                    } catch (Throwable error) {
                        WHITELIST.failCall(REGISTER, error);
                        return false;
                    }
                };
                register.bindTo(instance).invokeExact(whitelist);
                return true;
            } catch (ReflectiveOperationException error) {
                WHITELIST.fail(error.getMessage());
            } catch (Throwable error) {
                WHITELIST.failCall(REGISTER, error);
            }
            return false;
        }
    }
}
