package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * Whom a human phantom fights: only what is a foe of the player it stands for, the nearest of them. For the one who
 * foresees these are the creatures that hunt him and, when it is hostile or a player, what was under his crosshair.
 * Whatever else stands in the room is left alone.
 */
public final class PhantomTargetGoal extends Goal {
    private static final int LOOK_AGAIN = 10;

    private final PhantomBrain mind;
    private final SandboxRoom room;
    private final Predicate<LivingEntity> foe;
    /** Whom it goes on fighting once it has set on him: the full form's foe, or a foe a manga mind has seen at all. */
    private final Predicate<LivingEntity> keep;
    private int wait;

    public PhantomTargetGoal(PhantomBrain mind, SandboxRoom room, Predicate<LivingEntity> foe) {
        this(mind, room, foe, foe);
    }

    /**
     * @param acquire whom it may set on (a manga mind: a foe it has had in view for a person's reaction time)
     * @param keep    whom it keeps fighting (a manga mind: a foe it has seen, even out of sight now)
     */
    public PhantomTargetGoal(PhantomBrain mind, SandboxRoom room, Predicate<LivingEntity> acquire, Predicate<LivingEntity> keep) {
        this.mind = mind;
        this.room = room;
        this.foe = acquire;
        this.keep = keep;
        setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (wait-- > 0) {
            return false;
        }
        wait = LOOK_AGAIN;
        LivingEntity found = nearest(foe);
        if (found == null && keep != foe && nearest(keep) != null) {
            // a foe in view it has not yet reacted to: it looks again next tick, not ten ticks on
            wait = 0;
        }
        return found != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = mind.getTarget();
        return target != null && target.isAlive() && !target.isRemoved() && keep.test(target);
    }

    @Override
    public void start() {
        mind.setTarget(nearest(foe));
    }

    @Override
    public void stop() {
        mind.setTarget(null);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (wait-- <= 0) {
            wait = LOOK_AGAIN;
            LivingEntity nearer = nearest(foe);
            if (nearer != null && nearer != mind.getTarget()) {
                mind.setTarget(nearer);
            }
        }
    }

    @Nullable
    private LivingEntity nearest(Predicate<LivingEntity> foe) {
        Entity body = mind.body();
        LivingEntity found = null;
        double best = Double.MAX_VALUE;
        for (Entity phantom : room.phantoms()) {
            if (phantom != body && phantom instanceof LivingEntity living && living.isAlive() && foe.test(living)) {
                double distance = living.distanceToSqr(body);
                if (distance < best) {
                    best = distance;
                    found = living;
                }
            }
        }
        return found;
    }
}
