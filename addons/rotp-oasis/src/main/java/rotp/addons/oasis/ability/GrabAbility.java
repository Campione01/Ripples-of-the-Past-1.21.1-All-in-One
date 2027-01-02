package rotp.addons.oasis.ability;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.Melting;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;

/** What the wearer's hand holds melts. From inside the ground it takes the held one under. */
public final class GrabAbility extends StandEntityAbility {
    public GrabAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Grab::new);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(OasisSpec.GRAB_COOLDOWN_TICKS);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return OasisSpec.GRAB_STAMINA_PER_TICK;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        return check.isPositive() ? StandAbilityStamina.check(this, context, OasisSpec.GRAB_STAMINA_PER_TICK, true) : check;
    }

    // Taken as he lets go of somebody: a hand that met nobody costs nothing.
    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    public boolean cancelHeldOnGettingAttacked(EntityActionInstance action, DamageSource source, float amount) {
        return amount >= OasisSpec.GRAB_BROKEN_BY_DAMAGE;
    }

    private static final class Grab extends EntityActionInstance {
        @Nullable private LivingEntity held;
        /** Where he goes when he is taken under; null for whom the ground does not take. */
        @Nullable private Vec3 under;
        private Vec3 at = Vec3.ZERO;
        private boolean moves;
        private BooleanSupplier hand = () -> false;

        Grab(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide()) {
                return;
            }
            LivingEntity wearer = getPowerUser();
            if (wearer == null || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()) {
                forceStop();
                return;
            }
            ActionTarget aim = StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY, false);
            LivingEntity body = aim.getMainEntity() instanceof LivingEntity living ? living : null;
            if (body == null || !reaches(wearer, body, OasisSpec.REACH_BLOCKS)) {
                forceStop();
                return;
            }
            held = body;
            at = body.position();
            moves = SunkenBodies.canTakeDown(stand, wearer, body);
            if (moves) {
                double surface = SunkenBodies.softSurface(wearer, body);
                under = Double.isNaN(surface) ? null
                        : new Vec3(at.x, surface - body.getBbHeight() - OasisSpec.GRAB_UNDER_BLOCKS, at.z);
                hand = () -> !isOver() && held == body;
                SunkenBodies.hold(body, wearer, hand, null);
            }
            level().playSound(null, at.x, at.y, at.z, OasisAddon.SINK.get(), body.getSoundSource(), 1, 0.9F);
        }

        private static boolean reaches(LivingEntity wearer, LivingEntity body, double blocks) {
            return body.getBoundingBox().distanceToSqr(wearer.getEyePosition()) <= blocks * blocks;
        }

        @Override
        public void actionTick() {
            LivingEntity body = held;
            LivingEntity wearer = getPowerUser();
            if (!(level() instanceof ServerLevel level) || body == null || getPhase() != ActionPhase.PERFORM) {
                return;
            }
            StandPower power = wearer != null ? StandPower.get(wearer) : null;
            int ticks = (int) getPhaseTick();
            if (power == null || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()
                    || ticks >= OasisSpec.GRAB_TICKS || !body.isAlive() || body.level() != level
                    || !reaches(wearer, body, OasisSpec.REACH_BLOCKS + OasisSpec.GRAB_SLACK_BLOCKS)
                    || !StandAbilityStamina.consume(ability, power, OasisSpec.GRAB_STAMINA_PER_TICK, true)) {
                startRecovery();
                return;
            }
            if (moves) {
                boolean below = under != null && stand.isInOwnGround();
                SunkenBodies.takeTo(body, hand, below ? under : at, OasisSpec.GRAB_BLOCKS_PER_TICK);
            }
            if (ticks > 0 && ticks % OasisSpec.GRAB_HURTS_EVERY_TICKS == 0) {
                Melting.hurt(level, body, wearer, OasisSpec.GRAB_DAMAGE_PER_SECOND * OasisSpec.GRAB_HURTS_EVERY_TICKS / 20);
            }
        }

        @Override
        public void onButtonStopHold() {
            startRecovery();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance newAction) {
            super.onActionCleared(newAction);
            letGo();
        }

        @Override
        public void onSetPhase(ActionPhase newPhase) {
            super.onSetPhase(newPhase);
            if (newPhase != ActionPhase.PERFORM) {
                letGo();
            }
        }

        private void letGo() {
            if (held == null || level().isClientSide()) {
                return;
            }
            held = null;
            StandPower power = getPowerUser() != null ? StandPower.get(getPowerUser()) : null;
            if (power != null && ability instanceof GrabAbility grab) {
                grab.setCooldownOnUse(power);
            }
        }

        @Override
        public boolean isHoldTypeStandAction() {
            return true;
        }

        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return true;
        }
    }
}
