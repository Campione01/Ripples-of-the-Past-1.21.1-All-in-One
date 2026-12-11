package rotp.addons.whitesnake.api;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.ability.WhitesnakeDiscShowAction;
import rotp.addons.whitesnake.ability.WhitesnakeRemoveStandDiscAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Whitesnake's disc action played by a given Stand toward a given living target, for add-ons that move the data
 * themselves (RotP Maid in Heaven, R773): the same approach (the Stand stands one block before its target), aim, voice
 * line and perform sound as Whitesnake's own Stand disc removal, fired at the end of a fixed windup instead of a key
 * release, with no cooldown, no stamina and no disc of its own. Whitesnake's insertion uses the same action, so both
 * kinds look alike. Server side only.
 * <p>
 * The show ends early (Outcome CANCELLED) when its target dies, leaves the level or Whitesnake's range, when its user
 * dies or is hit by an entity (Whitesnake's cancelHeldOnGettingAttacked rule, applied here since no key holds the show),
 * or when the Stand is put away or set another action. The callback runs exactly once: PERFORMED at the perform tick
 * (where the caller checks its own conditions again and moves the data), or CANCELLED.
 */
@EventBusSubscriber(modid = WhitesnakeAddon.MOD_ID)
public final class WhitesnakeDiscShows {
    public static final String ABILITY = "whitesnake_remove_stand_disc";
    public static final int DEFAULT_WINDUP_TICKS = WhitesnakeRemoveStandDiscAbility.HOLD_TO_FIRE_TICKS;
    public static final int MAX_WINDUP_TICKS = 200;

    public enum Kind {
        /** A disc comes out of the target. */
        TAKE,
        /** A disc goes into the target. */
        GIVE
    }

    public enum Outcome {
        PERFORMED,
        CANCELLED
    }

    private WhitesnakeDiscShows() {}

    /**
     * Starts the show. The target may be the Stand's own user. Returns false, and never calls back, when the side is
     * the client, the Stand or its user is gone, its user's Stand has no Whitesnake disc action, a show already runs on
     * this Stand, or the target is not a living entity in Whitesnake's range.
     */
    public static boolean play(StandEntity whitesnake, LivingEntity target, Kind kind, int windupTicks,
            Consumer<Outcome> atPerform) {
        if (whitesnake == null || target == null || kind == null || atPerform == null) {
            return false;
        }
        int windup = Math.max(1, Math.min(MAX_WINDUP_TICKS, windupTicks));
        return WhitesnakeDiscShowAction.start(whitesnake, target, windup, atPerform);
    }

    /** Whether this Stand could start a show now (all of {@link #play}'s conditions but the target's). */
    public static boolean canPlay(@Nullable StandEntity whitesnake) {
        return WhitesnakeDiscShowAction.canStart(whitesnake);
    }

    /** Whether a show runs on this Stand. */
    public static boolean isPlaying(@Nullable StandEntity stand) {
        return WhitesnakeDiscShowAction.isRunning(stand);
    }

    /** Ends the show running on this Stand, if any (CANCELLED unless it already performed). */
    public static void cancel(@Nullable StandEntity stand) {
        WhitesnakeDiscShowAction.cancelOn(stand);
    }

    /**
     * Whitesnake's own range for its disc actions: the target within 20 blocks of the user's eyes and within the Stand's
     * reach from its performer (8 blocks, 4 without a line of sight). Always true for the user itself.
     */
    public static boolean inRange(LivingEntity user, LivingEntity target) {
        return WhitesnakeDiscShowAction.inRange(user, target);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onUserDamaged(LivingDamageEvent.Post event) {
        WhitesnakeDiscShowAction.onUserDamaged(event);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        WhitesnakeDiscShowAction.onEntityLeave(event.getEntity());
    }
}
