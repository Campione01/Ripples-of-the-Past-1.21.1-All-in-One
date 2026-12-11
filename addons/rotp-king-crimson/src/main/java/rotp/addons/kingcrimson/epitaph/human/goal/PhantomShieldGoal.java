package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ShieldItem;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.HumanAwareness;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * A human phantom of the manga form raises the shield in its off hand as a player does (revision 3, H4): when a foe it
 * has seen is about to strike it from close by, or a shot it has seen is coming within reach, each after a person's
 * delay; it holds it a second at most, and lowers it to strike.
 */
public final class PhantomShieldGoal extends Goal {
    private static final double CLOSE = 4.0D;
    private static final double SHOT_RANGE = 8.0D;
    private static final int LONGEST = 20;
    private static final int AGAIN = 10;

    private final PhantomBrain mind;
    private final SandboxRoom room;
    private final HumanAwareness awareness;
    private int raisedAt = -1;
    private int loweredAt = -AGAIN;

    public PhantomShieldGoal(PhantomBrain mind, SandboxRoom room, HumanAwareness awareness) {
        this.mind = mind;
        this.room = room;
        this.awareness = awareness;
        setFlags(EnumSet.noneOf(Goal.Flag.class));
    }

    @Override
    public boolean canUse() {
        EpitaphPlayerPhantom body = mind.body();
        return body != null && body.getOffhandItem().getItem() instanceof ShieldItem;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        lower();
    }

    @Override
    public void tick() {
        EpitaphPlayerPhantom body = mind.body();
        if (body == null) {
            return;
        }
        int now = room.workingTick();
        boolean raised = raisedAt >= 0;
        if (raised && (now - raisedAt >= LONGEST || !threatened(body))) {
            lower();
            loweredAt = now;
            return;
        }
        if (!raised && now - loweredAt >= AGAIN && !body.isUsingItem() && threatened(body)) {
            body.startUsingItem(InteractionHand.OFF_HAND);
            raisedAt = now;
        }
    }

    private void lower() {
        EpitaphPlayerPhantom body = mind.body();
        if (raisedAt >= 0 && body != null && body.isUsingItem() && body.getUseItem().getItem() instanceof ShieldItem) {
            body.stopUsingItem();
        }
        raisedAt = -1;
    }

    // A foe it knows close by and about to strike (its arm cocked, or a creature set on it), or a shot it sees coming.
    private boolean threatened(EpitaphPlayerPhantom body) {
        for (Entity other : room.phantoms()) {
            if (other == body || !awareness.reactsTo(other)) {
                continue;
            }
            if (other instanceof Projectile shot && shot.getOwner() != body && shot.distanceToSqr(body) <= SHOT_RANGE * SHOT_RANGE
                    && shot.getDeltaMovement().dot(body.position().subtract(shot.position())) > 0.0D) {
                return true;
            }
            if (other instanceof LivingEntity foe && foe == mind.getTarget() && foe.distanceToSqr(body) <= CLOSE * CLOSE
                    && (foe instanceof Mob mob ? mob.getTarget() == body && mob.isAggressive()
                            : foe instanceof EpitaphPlayerPhantom human && human.mind() != null && human.mind().getTarget() == body)
                    && body.getAttackStrengthScale(0.5F) < 0.9F) {
                return true;
            }
        }
        return false;
    }
}
