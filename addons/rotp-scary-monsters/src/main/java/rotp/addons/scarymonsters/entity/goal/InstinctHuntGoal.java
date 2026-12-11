package rotp.addons.scarymonsters.entity.goal;

import java.util.Objects;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurInstincts;

/**
 * A dinosaur hunts what its kind hunts (DinosaurInstincts) within 16 blocks, only while it has no target of its own,
 * so its owner's fight and its own retaliation are never replaced. A pack kind calls its idle pack mates (same owner)
 * within 12 blocks onto the same prey.
 */
public final class InstinctHuntGoal extends NearestAttackableTargetGoal<LivingEntity> {
    static final double RANGE = 16.0D;
    private static final double PACK_RANGE = 12.0D;
    private final ScaryDinosaurEntity dinosaur;

    public InstinctHuntGoal(ScaryDinosaurEntity dinosaur) {
        super(dinosaur, LivingEntity.class, 10, true, false, null);
        this.dinosaur = dinosaur;
        targetConditions = TargetingConditions.forCombat().range(RANGE)
                .selector(target -> DinosaurInstincts.isPrey(dinosaur, target));
    }

    @Override
    protected double getFollowDistance() {
        return RANGE;
    }

    @Override
    public boolean canUse() {
        LivingEntity current = dinosaur.getTarget();
        return (current == null || !current.isAlive()) && !dinosaur.isPlayerControlled()
                && dinosaur.getKind().instinct().active() && super.canUse();
    }

    @Override
    public void start() {
        super.start();
        LivingEntity prey = target;
        if (prey == null || !dinosaur.getKind().instinct().pack()) return;
        var pack = dinosaur.level().getEntitiesOfClass(ScaryDinosaurEntity.class,
                dinosaur.getBoundingBox().inflate(PACK_RANGE, 4.0D, PACK_RANGE),
                other -> other != dinosaur && other.isAlive() && !other.isPlayerControlled()
                        && Objects.equals(other.getOwnerUuid(), dinosaur.getOwnerUuid()) && other.getKind().instinct().pack());
        if (!dinosaur.isPackAlpha() && pack.stream().anyMatch(ScaryDinosaurEntity::isPackAlpha)) return;
        for (ScaryDinosaurEntity mate : pack) {
            if (mate.getTarget() == null && DinosaurInstincts.isPrey(mate, prey)) mate.setTarget(prey);
        }
    }
}
