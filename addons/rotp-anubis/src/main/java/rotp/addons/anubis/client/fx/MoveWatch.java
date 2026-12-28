package rotp.addons.anubis.client.fx;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.client.render.Grains;
import rotp.addons.anubis.client.render.OurModels;
import rotp.addons.anubis.strike.MoveView;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What bodies begin to do with a blade. No word of it comes from the server, because everybody can see it for themselves; so each tick
 * is compared with the one before. Render thread only.
 */
final class MoveWatch {
    /** Later than that after a stroke has begun it is no longer its beginning. */
    private static final int FRESH_TICKS = 2;
    /** So long after a stroke has begun this client may still be told whom it has cut. */
    private static final int HITS_WITHIN_TICKS = 4;
    /** At each of the first two stages of rust a flake falls off in so many more of ten strokes; at the last always one or two. */
    private static final int FLAKES_IN_TEN_STROKES_PER_STAGE = 3;
    private static final int DASH_GROUND_BITS = 3;
    private static final int DASH_GROUND_BITS_UP_TO_MORE = 2;

    /**
     * @param cutsSince as {@link Strokes#since} has it
     * @param hasHit whether everybody has heard that this stroke has cut somebody
     */
    private record Seen(@Nullable MoveView move, float cutsSince, boolean hasHit) {
        static Seen of(LivingEntity body, InteractionHand hand) {
            return new Seen(SwordHand.move(body, hand, 0), Strokes.since(body, hand, 0), false);
        }

        @Nullable
        HolderAct act() {
            return move == null ? null : move.act();
        }

        @Nullable
        ActionPhase phase() {
            return move == null ? null : move.phase();
        }

        boolean isNewStrokeAfter(Seen last) {
            return cutsSince >= 0 && cutsSince < FRESH_TICKS && (last.cutsSince < 0 || cutsSince < last.cutsSince);
        }

        Seen havingHit() {
            return new Seen(move, cutsSince, true);
        }
    }

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, Seen> LAST = new IdentityHashMap<>();

    private MoveWatch() {}

    static void clear() {
        LAST.clear();
    }

    static void tick(ClientLevel level) {
        LAST.keySet().removeIf(body -> body.isRemoved() || body.level() != level);
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof LivingEntity body && !FxTime.standsStillFor(body)) {
                InteractionHand hand = SwordHand.ofAnyBlade(body);
                Seen last = LAST.get(body);
                if (hand == null) {
                    LAST.remove(body);
                } else {
                    Seen now = Seen.of(body, hand);
                    LAST.put(body, last == null ? now : compare(body, hand, last, now));
                }
            }
        }
    }

    /** @return what is known of this body from now on */
    private static Seen compare(LivingEntity body, InteractionHand hand, Seen last, Seen now) {
        boolean strikesAnew = now.isNewStrokeAfter(last);
        if (last.act() == HolderAct.GUARD && now.act() == null) {
            Moods.of(body).begin(Moment.GUARD_ENDS);
        }
        if (now.act() == HolderAct.DRAW_SLASH && now.phase() != last.phase() && now.phase() != ActionPhase.WINDUP) {
            // They kick off, and brake.
            Vec3 ahead = Vec3.directionFromRotation(0, body instanceof Mob ? body.getYHeadRot() : body.getYRot());
            Grains.ground(body, DASH_GROUND_BITS + body.getRandom().nextInt(DASH_GROUND_BITS_UP_TO_MORE + 1),
                    now.phase() == ActionPhase.PERFORM ? ahead.reverse() : ahead);
        }
        if (strikesAnew) {
            ItemStack blade = body.getItemInHand(hand);
            if (OurModels.isOurs(blade)) {
                Grains.flakes(body, flakes(AntiqueSwordState.of(blade).rustStage(), body.getRandom()));
            } else {
                Jackals.stroke(Moods.of(body), body);
            }
        }
        if (now.move == null) {
            return now;
        }
        BladeSounds.of(body, last.move, now.move, strikesAnew);
        if (!strikesAnew && last.hasHit) {
            return now.cutsSince < 0 ? now : now.havingHit();
        }
        // The phasing slash of a Stand says itself what it hits.
        boolean saysItself = body instanceof StandEntity && now.act() == HolderAct.PHASING;
        if (now.cutsSince >= 0 && now.cutsSince <= HITS_WITHIN_TICKS && !saysItself && BladeSounds.hasJustHit(body)) {
            BladeSounds.hits(body);
            return now.havingHit();
        }
        return now;
    }

    private static int flakes(int rustStage, RandomSource random) {
        return rustStage == AntiqueSwordState.MAX_RUST_STAGE ? 1 + random.nextInt(2)
                : random.nextInt(10) < rustStage * FLAKES_IN_TEN_STROKES_PER_STAGE ? 1 : 0;
    }
}
