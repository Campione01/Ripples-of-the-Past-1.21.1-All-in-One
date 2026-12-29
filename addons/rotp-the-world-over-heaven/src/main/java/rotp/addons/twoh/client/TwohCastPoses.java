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
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The casts without a Stand action, from the add-on's own clip file
 * (assets/rotp_twoh/animations/the_world_over_heaven_casts.animation.json), as long as the Stand has no action of its
 * own; any move takes over at once. Both carry the original start game time, so a viewer who comes later enters the
 * current pose phase.
 * <p>
 * Heaven Peerless's flare (the armament simply comes on): when a user's timed armament starts, his summoned Stand plays
 * heaven_peerless_cast for its 18 ticks. Armament granted by a user's own realm has no cast pose.
 * <p>
 * A world write: his Stand holds overwrite_cast for as long as he speaks and lets it go as the world changes
 * ({@link WorldCastClip}).
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TwohCastPoses {
    static final ResourceLocation CLIPS = TheWorldOverHeavenAddon.id("the_world_over_heaven_casts");
    static final String PEERLESS = "heaven_peerless_cast";
    static final String WORLD = "overwrite_cast";
    static final float PEERLESS_TICKS = 18.0F;
    private record Cast(long startGameTime, boolean interrupted) {}
    private record WorldCast(long startGameTime, int ticks, long writtenGameTime) {}
    private static final long NOT_WRITTEN = Long.MIN_VALUE;

    private static final Map<Integer, Cast> PEERLESS_CASTS = new HashMap<>();
    private static final Map<Integer, WorldCast> WORLD_CASTS = new HashMap<>();
    // Entity IDs belong to a single client level.
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);

    private TwohCastPoses() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        AddonStandAnimations.register(TheWorldOverHeavenAddon.id("cast_poses"), TwohCastPoses::resolve);
    }

    private static void enter(ClientLevel scene) {
        if (level.get() != scene) {
            PEERLESS_CASTS.clear();
            WORLD_CASTS.clear();
            level = new WeakReference<>(scene);
        }
    }

    /** The pictures of a world write: he begins, the world changes, or he stops. Those of other writes have no pose. */
    public static void world(OverwriteFxPayload payload, ClientLevel scene) {
        if (payload.pose() != OverwriteFxPayload.Pose.WORLD) {
            return;
        }
        enter(scene);
        int user = payload.casterEntityId();
        switch (payload.kind()) {
            case CHARGE_START -> WORLD_CASTS.put(user, new WorldCast(payload.startGameTime(), payload.totalTicks(), NOT_WRITTEN));
            case SUCCESS -> WORLD_CASTS.computeIfPresent(user, (id, cast) -> cast.writtenGameTime() != NOT_WRITTEN ? cast
                    : new WorldCast(cast.startGameTime(), cast.ticks(), scene.getGameTime()));
            default -> WORLD_CASTS.remove(user);
        }
    }

    /** Applies the authority's original cast tick to both activation and tracking snapshots. */
    public static void armament(ArmamentPayload payload, ClientLevel scene) {
        enter(scene);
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
        if (PEERLESS_CASTS.isEmpty() && WORLD_CASTS.isEmpty() || level.get() != stand.level()) {
            return null;
        }
        LivingEntity user = stand.getUser();
        if (user == null) {
            return null;
        }
        StandAnimationState world = world(stand, user, partialTick);
        return world != null ? world : peerless(stand, user, partialTick);
    }

    /** Whether the Stand has something of its own to do, which goes before any of these poses. */
    public static boolean busy(StandEntity stand, LivingEntity user) {
        return LivingComponentAction.getCurEntityAction(stand) != null
                || LivingComponentAction.getCurEntityAction(user, PowerClass.STAND) != null;
    }

    /** Unlike the flare, this pose comes back after a move of the Stand: the charge itself went on. */
    @Nullable
    private static StandAnimationState world(StandEntity stand, LivingEntity user, float partialTick) {
        WorldCast cast = WORLD_CASTS.get(user.getId());
        if (cast == null) {
            return null;
        }
        long now = stand.level().getGameTime();
        float ticks = cast.writtenGameTime() == NOT_WRITTEN
                ? WorldCastClip.speaking(now - cast.startGameTime() + partialTick, cast.ticks())
                : WorldCastClip.written(now - cast.writtenGameTime() + partialTick);
        if (ticks < 0.0F) {
            WORLD_CASTS.remove(user.getId());
            return null;
        }
        return busy(stand, user) ? null : new StandAnimationState(CLIPS, WORLD, ticks);
    }

    @Nullable
    private static StandAnimationState peerless(StandEntity stand, LivingEntity user, float partialTick) {
        Cast cast = PEERLESS_CASTS.get(user.getId());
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
        if (busy(stand, user)) {
            PEERLESS_CASTS.put(user.getId(), new Cast(cast.startGameTime(), true));
            return null;
        }
        return new StandAnimationState(CLIPS, PEERLESS, ticks);
    }
}
