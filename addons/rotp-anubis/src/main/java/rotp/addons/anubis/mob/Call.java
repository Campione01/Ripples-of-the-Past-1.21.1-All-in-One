package rotp.addons.anubis.mob;

import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.LookDirective;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;

/**
 * What a bare sword that stands in the ground does by itself: it calls the nearest creature it could take, which leaves everything and
 * comes. One for each sword, in its own ticks. Server thread only.
 */
final class Call {
    /** Whoever has just struck it out of a hand has so long to take it themself. */
    static final int FIRST_AFTER_TICKS = 100;
    private static final int LISTENS_EVERY_TICKS = 20;
    static final double HEARD_WITHIN_BLOCKS = 7;
    private static final double AT_HAND_WITHIN_BLOCKS = 1.75;
    /** So many blocks beside its end the game takes a way for walked. */
    private static final int WAY_ENDS_BESIDE_BLOCKS = 1;
    private static final double STANDS_WITHIN_BLOCKS = 1;
    private static final int GIVES_UP_AFTER_TICKS = 200;
    private static final int GIVES_UP_AFTER_PATHS = 3;
    private static final int SILENT_WHEN_NOBODY_COMES_TICKS = 200;
    /** Slowly, as in sleep. */
    private static final double PACE = 0.22;
    private static final ResourceLocation KEY = AnubisAddon.id("call");

    private int silentTicks = FIRST_AFTER_TICKS;
    @Nullable
    private Mob called;
    private int comingTicks;
    /** Theirs as long as somebody is called. */
    private List<ControlHandle> steps = List.of();

    void tick(LooseBlade sword) {
        if (called == null) {
            if (--silentTicks <= 0) {
                silentTicks = LISTENS_EVERY_TICKS;
                call(sword);
            }
            return;
        }
        Mob mob = called;
        boolean comes = ++comingTicks <= GIVES_UP_AFTER_TICKS && mob.level() == sword.level() && Takers.canTake(mob)
                && steps.stream().allMatch(step -> step.isLive() && step.failedPaths() < GIVES_UP_AFTER_PATHS);
        boolean there = comes && mob.closerThan(sword, AT_HAND_WITHIN_BLOCKS);
        if (!comes || there) {
            fallSilent();
        } else if (mob.blockPosition().distManhattan(sword.blockPosition()) <= WAY_ENDS_BESIDE_BLOCKS) {
            // From the far side of that block no hand reaches it.
            mob.getMoveControl().setWantedPosition(sword.getX(), sword.getY(), sword.getZ(), Swordsman.speedFor(mob, PACE));
        }
        if (there) {
            Takers.takeUp(mob, sword);
        }
    }

    private void call(LooseBlade sword) {
        called = sword.level().getEntitiesOfClass(Mob.class, sword.getBoundingBox().inflate(HEARD_WITHIN_BLOCKS), Takers::canTake).stream()
                .filter(mob -> mob.closerThan(sword, HEARD_WITHIN_BLOCKS) && mob.hasLineOfSight(sword))
                .min(Comparator.comparingDouble(sword::distanceToSqr)).orElse(null);
        if (called != null) {
            comingTicks = 0;
            steps = List.of(
                    MobControl.request(called, ControlSlot.MOVE, ControlBand.ORDER,
                            MoveDirective.to(sword.position(), Swordsman.speedFor(called, PACE), STANDS_WITHIN_BLOCKS), KEY),
                    MobControl.request(called, ControlSlot.LOOK, ControlBand.ORDER, LookDirective.at(sword), KEY));
        }
    }

    /** Whoever was on their way goes where they like again. Nothing when it calls nobody. */
    void fallSilent() {
        steps.forEach(ControlHandle::release);
        steps = List.of();
        called = null;
        silentTicks = SILENT_WHEN_NOBODY_COMES_TICKS;
    }
}
