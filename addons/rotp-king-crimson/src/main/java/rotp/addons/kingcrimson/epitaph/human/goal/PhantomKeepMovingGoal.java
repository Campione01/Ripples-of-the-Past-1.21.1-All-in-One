package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;

/**
 * A player of the manga form who is no foe of the one who foresees (revision 3, §11.11 P2) goes on as he went at the
 * press, along his way for two seconds at most, then stands: the mind guesses no errand for him.
 */
public final class PhantomKeepMovingGoal extends Goal {
    private static final int KEEPS_ON = 40;
    private static final double MOVING = 0.003D;

    private final PhantomBrain mind;
    private int ticks;
    private boolean started;

    public PhantomKeepMovingGoal(PhantomBrain mind) {
        this.mind = mind;
        setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return !started && mind.getTarget() == null && mind.body() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return ticks < KEEPS_ON && mind.getTarget() == null && !mind.getNavigation().isDone();
    }

    @Override
    public void start() {
        started = true;
        EpitaphPlayerPhantom body = mind.body();
        Vec3 going = body.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D);
        if (going.lengthSqr() < MOVING) {
            return;
        }
        // his pace a tick, kept for the whole while, clipped to where the paths go
        Vec3 to = body.position().add(going.scale(KEEPS_ON));
        mind.getNavigation().moveTo(to.x, to.y, to.z, body.isSprinting() ? PhantomBrain.RUN : PhantomBrain.WALK);
    }

    @Override
    public void tick() {
        ticks++;
    }

    @Override
    public void stop() {
        mind.getNavigation().stop();
    }
}
