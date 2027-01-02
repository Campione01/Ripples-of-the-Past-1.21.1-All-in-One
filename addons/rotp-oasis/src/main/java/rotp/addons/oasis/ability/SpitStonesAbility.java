package rotp.addons.oasis.ability;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SpatStoneEntity;
import rotp.addons.oasis.entity.Volley;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** Three pieces of the ground he stands on, spat at whatever he looks at. */
public final class SpitStonesAbility extends StandEntityAbility {
    public SpitStonesAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Spit::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, OasisSpec.SPIT_RECOVERY_TICKS);
        cooldown(OasisSpec.SPIT_COOLDOWN_TICKS);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return OasisSpec.SPIT_STAMINA;
    }

    @Override
    protected ConditionCheck checkStandEntityConditions(StandPower power, StandEntity stand) {
        ConditionCheck check = super.checkStandEntityConditions(power, stand);
        if (!check.isPositive()) {
            return check;
        }
        LivingEntity wearer = power.getUser();
        return wearer != null && SoftGround.underFoot(wearer.level(), wearer, pos -> false) != null
                ? StandAbilityStamina.check(this, power, OasisSpec.SPIT_STAMINA, false) : ConditionCheck.NEGATIVE;
    }

    private static final class Spit extends EntityActionInstance {
        Spit(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            LivingEntity wearer = getPowerUser();
            if (level().isClientSide() || wearer == null || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()) {
                return;
            }
            Level level = level();
            BlockState ground = SoftGround.underFoot(level, wearer, pos -> false);
            if (ground == null || !StandAbilityStamina.consumeOrMessage(ability, StandPower.get(wearer), wearer, OasisSpec.SPIT_STAMINA)) {
                return;
            }
            Volley volley = new Volley(OasisSpec.STONES_FOR_EACH);
            for (int i = 0; i < OasisSpec.STONES; i++) {
                SpatStoneEntity stone = new SpatStoneEntity(wearer, level, ground, volley);
                // By the head: a creature's own yaw is where its body points.
                stone.setPos(wearer.getEyePosition().add(wearer.getViewVector(1).scale(0.3)));
                float aside = (i - (OasisSpec.STONES - 1) / 2F) * OasisSpec.STONES_APART_DEGREES;
                stone.shootFromRotation(wearer, wearer.getViewXRot(1), wearer.getViewYRot(1) + aside, 0, (float) OasisSpec.STONE_BLOCKS_PER_TICK, 0);
                level.addFreshEntity(stone);
            }
            level.playSound(null, wearer.getX(), wearer.getEyeY(), wearer.getZ(), OasisAddon.SPIT.get(), stand.getSoundSource(), 1, 1);
        }
    }
}
