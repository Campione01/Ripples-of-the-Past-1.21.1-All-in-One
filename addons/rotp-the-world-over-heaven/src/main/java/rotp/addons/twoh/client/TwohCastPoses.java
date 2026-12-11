package rotp.addons.twoh.client;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Heaven Peerless's flare (the cast has no Stand action: the armament simply comes on): when a user's timed armament
 * starts, his summoned Stand plays heaven_peerless_cast from the add-on's own clip file
 * (assets/rotp_twoh/animations/the_world_over_heaven_casts.animation.json) for its 18 ticks, as long as the Stand has no
 * action of its own; any move takes over at once. Tracking snapshots carry the original cast game time so a viewer
 * enters the current pose phase. Armament granted by a user's own realm has no cast pose.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TwohCastPoses {
    static final ResourceLocation CLIPS = TheWorldOverHeavenAddon.id("the_world_over_heaven_casts");
    static final String PEERLESS = "heaven_peerless_cast";
    static final float PEERLESS_TICKS = 18.0F;
    private record Cast(long startGameTime, boolean interrupted) {}

    private static final Map<Integer, Cast> PEERLESS_CASTS = new HashMap<>();
    // Entity IDs belong to a single client level.
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);

    private TwohCastPoses() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        AddonStandAnimations.register(TheWorldOverHeavenAddon.id("cast_poses"), TwohCastPoses::resolve);
    }

    /** Applies the authority's original cast tick to both activation and tracking snapshots. */
    public static void armament(ArmamentPayload payload, ClientLevel scene) {
        if (level.get() != scene) {
            PEERLESS_CASTS.clear();
            level = new WeakReference<>(scene);
        }
        int user = payload.userEntityId();
        long start = payload.castStartGameTime();
        if (!payload.active() || payload.permanent() || start == ArmamentPayload.NO_CAST
                || scene.getGameTime() - start >= PEERLESS_TICKS) {
            PEERLESS_CASTS.remove(user);
            return;
        }
        Cast current = PEERLESS_CASTS.get(user);
        if (current == null || start > current.startGameTime()) {
            PEERLESS_CASTS.put(user, new Cast(start, false));
        }
    }

    @Nullable
    static StandAnimationState resolve(StandEntity stand, float partialTick) {
        if (PEERLESS_CASTS.isEmpty() || level.get() != stand.level()) {
            return null;
        }
        LivingEntity user = stand.getUser();
        Cast cast = user != null ? PEERLESS_CASTS.get(user.getId()) : null;
        if (cast == null) {
            return null;
        }
        float ticks = stand.level().getGameTime() - cast.startGameTime() + partialTick;
        if (ticks >= PEERLESS_TICKS) {
            PEERLESS_CASTS.remove(user.getId());
            return null;
        }
        if (ticks < 0.0F || cast.interrupted()) {
            return null;
        }
        boolean busy = LivingComponentAction.getCurEntityAction(stand) != null
                || LivingComponentAction.getCurEntityAction(user, PowerClass.STAND) != null;
        if (busy) {
            PEERLESS_CASTS.put(user.getId(), new Cast(cast.startGameTime(), true));
            return null;
        }
        return new StandAnimationState(CLIPS, PEERLESS, ticks);
    }
}
