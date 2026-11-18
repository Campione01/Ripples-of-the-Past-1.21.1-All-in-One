package rotp.core.client.cosmos;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Function;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/**
 * Occlusion culling switched off while an effect's own geometry replaces the terrain under a shader pack: the terrain that would
 * hide entities is not drawn, so vanilla's smart cull and EntityCulling must not hide them either. One switch for the client.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosCulling {
    private static final Logger LOGGER = LogUtils.getLogger();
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
    public static void registerEntityCullingWhitelist() {
        if (whitelistRegistered) {
            return;
        }
        whitelistRegistered = true;
        if (ModList.get().isLoaded("entityculling")) {
            EntityCulling.register();
        }
    }

    private static final class EntityCulling {
        private static void register() {
            try {
                ClassLoader loader = CosmosCulling.class.getClassLoader();
                Class<?> type = loader.loadClass("dev.tr7zw.entityculling.EntityCullingModBase");
                Class<?> cullable = loader.loadClass("dev.tr7zw.entityculling.access.Cullable");
                var lookup = MethodHandles.publicLookup();
                Object instance = lookup.findStaticGetter(type, "instance", type).invoke();
                MethodHandle isCulled = lookup.findVirtual(cullable, "isCulled", MethodType.methodType(boolean.class))
                        .asType(MethodType.methodType(boolean.class, Entity.class));
                MethodHandle setCulled = lookup.findVirtual(cullable, "setCulled",
                        MethodType.methodType(void.class, boolean.class))
                        .asType(MethodType.methodType(void.class, Entity.class, boolean.class));
                Function<Entity, Boolean> whitelist = entity -> {
                    if (!cullOverridden || !cullable.isInstance(entity)) {
                        return false;
                    }
                    try {
                        // The whitelist skips a new occlusion test but does not clear an existing result.
                        if ((boolean) isCulled.invokeExact(entity)) {
                            setCulled.invokeExact(entity, false);
                        }
                        return true;
                    } catch (Throwable error) {
                        if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
                        return false;
                    }
                };
                lookup.findVirtual(type, "addDynamicEntityWhitelist", MethodType.methodType(void.class, Function.class))
                        .bindTo(instance).invokeExact(whitelist);
            } catch (Throwable error) {
                if (error instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
                LOGGER.warn("Cosmos effects could not register the EntityCulling whitelist.", error);
            }
        }
    }
}
