package rotp.addons.scarymonsters.entity.goal;

import java.util.Objects;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurRelations;

/**
 * Hit back at what hurts it (1.16), and a pack or herd kind calls its idle mates of the same owner within 10 blocks;
 * vanilla's alert would call every dinosaur of the same class, whoever owns it.
 */
public final class HerdHurtByTargetGoal extends HurtByTargetGoal {
    private static final double HERD_RANGE = 10.0D;
    private final ScaryDinosaurEntity dinosaur;

    public HerdHurtByTargetGoal(ScaryDinosaurEntity dinosaur) {
        super(dinosaur);
        this.dinosaur = dinosaur;
        setAlertOthers();
    }

    @Override
    protected void alertOthers() {
        LivingEntity attacker = dinosaur.getLastHurtByMob();
        if (attacker == null || !dinosaur.getKind().instinct().pack()) return;
        for (ScaryDinosaurEntity mate : dinosaur.level().getEntitiesOfClass(ScaryDinosaurEntity.class,
                dinosaur.getBoundingBox().inflate(HERD_RANGE, 4.0D, HERD_RANGE),
                other -> other != dinosaur && other.getTarget() == null && !other.isPlayerControlled()
                        && Objects.equals(other.getOwnerUuid(), dinosaur.getOwnerUuid())
                        && other.getKind().instinct().pack() && !DinosaurRelations.isFriend(other, attacker))) {
            mate.setTarget(attacker);
        }
    }
}
