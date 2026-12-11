package rotp.addons.tusk.client.breach;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Who is being broken out of Love Train now, for the client: the D4C user each breaching Tusk ACT4 holds. It drives
 * the scene's clips (Tusk's own animation set rotp_t:tusk_scenes, on Tusk and on the defender's D4C) and the hold
 * on D4C's own light wall (rotp-d4c's D4CLoveTrainVisualHooks, found reflectively: there is no compile dependency).
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class BreachScene {
    public static final ResourceLocation SCENES = TuskAddon.id("tusk_scenes");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String D4C = "rotp_d4c";
    // D4CLoveTrainVisualHooks.LIGHT_WALL (no compile dependency on D4C)
    static final String D4C_LIGHT_WALL = "light_wall";
    private static final float NO_EXECUTION_END = 103.0F;
    private static final Map<Integer, TuskEntity> STAGED = new HashMap<>();
    @Nullable private static ClientLevel level;

    private BreachScene() {}

    /** Client setup. */
    public static void register() {
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1)) {
            AddonStandAnimations.register(TuskAddon.id("love_train_breach"), 10, BreachScene::clip);
        } else {
            LOGGER.warn("The core has no add-on Stand clips; Tusk's Love Train breach keeps the Stands' own poses.");
        }
        if (ModList.get().isLoaded(D4C)) {
            holdD4CVisuals();
        }
    }

    /** The breach holds D4C's light wall, of a user in the level the scene is staged in, and nothing else. */
    static boolean holdsD4CVisual(@Nullable String visual, @Nullable Player owner) {
        if (!D4C_LIGHT_WALL.equals(visual) || owner == null || level == null || owner.level() != level) {
            return false;
        }
        TuskEntity breach = STAGED.get(owner.getId());
        return breach != null && breach.level() == level;
    }

    private static void holdD4CVisuals() {
        BiPredicate<String, Player> hold = BreachScene::holdsD4CVisual;
        try {
            Class<?> hooks = Class.forName("rotp.addons.d4c.D4CLoveTrainVisualHooks");
            Method register = hooks.getMethod("register", ResourceLocation.class, BiPredicate.class);
            register.invoke(null, TuskAddon.id("love_train_breach"), hold);
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("D4C's Love Train visuals cannot be held during Tusk's breach; its wall stays drawn.", error);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world != level) {
            level = world;
        }
        STAGED.clear();
        if (world == null) {
            return;
        }
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (TuskSceneIndex.live(stand) && stand.isLoveTrainBreach()) {
                STAGED.put(stand.getNailEntityId(), stand);
            }
        }
    }

    /** The breaching Tusk that holds this Love Train user (or this user's Stand), if any. */
    @Nullable
    public static TuskEntity stagedBy(@Nullable Entity entity) {
        if (entity == null || entity.level() != level) {
            return null;
        }
        Entity victim = entity instanceof StandEntity stand ? stand.getUser() : entity;
        return victim != null ? STAGED.get(victim.getId()) : null;
    }

    public static boolean isD4C(Entity entity) {
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return D4C.equals(type.getNamespace());
    }

    /** The scene's age as 0.8.0 drew it: a breach that does not lead into the execution holds before the barrage. */
    public static float age(TuskEntity stand, float partial) {
        float age = Math.max(0.0F, stand.getNailAnimationTicks(partial));
        return stand.isExecutionBreach() ? age : Math.min(age, NO_EXECUTION_END);
    }

    @Nullable
    private static StandAnimationState clip(StandEntity stand, float partial) {
        if (stand instanceof TuskEntity tusk) {
            return tusk.isLoveTrainBreach() && tusk.getAct() == TuskAddon.ACT_4
                    ? new StandAnimationState(SCENES, "act4_breach", age(tusk, partial)) : null;
        }
        LivingEntity user = stand.getUser();
        TuskEntity breach = user != null ? STAGED.get(user.getId()) : null;
        return breach != null && isD4C(stand)
                ? new StandAnimationState(SCENES, "d4c_breach_defender",
                        Math.max(0.0F, breach.getNailAnimationTicks(partial)))
                : null;
    }
}
