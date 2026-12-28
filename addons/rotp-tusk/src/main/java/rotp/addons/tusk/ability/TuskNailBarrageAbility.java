package rotp.addons.tusk.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;

public final class TuskNailBarrageAbility extends StandEntityBarrageAbility {
    public static final String NAME = "tusk_nail_barrage";
    public static final int PERFORM_TICKS = 40;
    private static final int RECOVERY_TICKS = TuskNailImpactAbility.PERFORM_TICKS + TuskNailImpactAbility.RECOVERY_TICKS;
    private static final ActionAnimIdentifier ANIMATION = ActionAnimIdentifier.getOrCreate(NAME, true);

    public TuskNailBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, BarrageAction::new);
        usageGroup = AbilityUsageGroup.SPECIAL;
        barrageHitSound(TuskAddon.TUSK_PUNCH_LIGHT);
        barrageCrySound(TuskAddon.JOHNNY_BARRAGE2);
    }

    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    public boolean isHoldAction() {
        return false;
    }

    @Override
    public boolean isActionHeld(EntityActionInstance action) {
        return false;
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level,
            LivingEntity powerUser, LivingEntity performer) {
        super.initActionFromConfig(action, level, powerUser, performer);
        action.phasesLength.put(ActionPhase.PERFORM, PERFORM_TICKS);
        action.phasesLength.put(ActionPhase.RECOVERY, RECOVERY_TICKS);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return action.getPhase() == ActionPhase.RECOVERY ? TuskNailImpactAbility.ANIMATION : ANIMATION;
    }

    @Override
    protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.ENTITY;
    }

    @Override
    public boolean keepsTaskTarget(StandEntity stand, ActionTarget target) {
        return target != null && target.copy().resolveEntityId(stand.level()).getEntity() instanceof LivingEntity victim
                && victim.isAlive() && stand.canAttack(victim);
    }

    private static final class BarrageAction extends StandEntityBarrage {
        private BarrageAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected int getHoldDurationMax(StandEntity stand) {
            return PERFORM_TICKS;
        }

        @Override
        protected ActionTarget getPunchTarget(StandEntity stand) {
            return getTaskTarget(stand.level());
        }

        @Override
        public float getAnimFullTicksPassed(float partialTick) {
            return getPhase() == ActionPhase.RECOVERY ? getAnimPhaseTick(partialTick)
                    : super.getAnimFullTicksPassed(partialTick);
        }

        @Override
        protected boolean usesEndlessBarrageCry(StandEntity stand) {
            return false;
        }

        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return cancellingAbility == ModSpecialActions.STAND_UNSUMMON.get();
        }

        @Override
        public void onSetPhase(ActionPhase phase) {
            super.onSetPhase(phase);
            if (phase == ActionPhase.RECOVERY) {
                phasesLength.put(ActionPhase.RECOVERY, RECOVERY_TICKS);
                if (getPhase() == ActionPhase.PERFORM && performer instanceof StandEntity stand) {
                    TuskNailImpactAbility.perform(this, stand, getPunchTarget(stand));
                }
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() == ActionPhase.PERFORM && performer instanceof StandEntity stand
                    && getPunchTarget(stand).getMainEntity() instanceof LivingEntity victim && victim.isAlive()) {
                Vec3 velocity = victim.getDeltaMovement();
                super.actionTick();
                if (!level().isClientSide() && getPhase() == ActionPhase.PERFORM) {
                    victim.setDeltaMovement(0, velocity.y, 0);
                }
            }
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
            if (!(target.getMainEntity() instanceof LivingEntity victim) || !(level instanceof ServerLevel server)) {
                return;
            }
            DamageSource source = TuskNailImpactAbility.makePunchDamageSource(this, stand, victim);
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(0, 0);
            modified.jojo_ripples$setStandInvulTicks(0);
            modified.jojo_ripples$setBarrageHitsCount(hitsThisTick);
            float damage = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision()) * hitsThisTick;
            Entity hitEntity = TuskMultipartTargets.dragonHeadOrFirstBodyPart(victim);
            boolean hurt = standEntityAttack(stand, hitEntity, source, damage);
            impactSoundDue = hurt || modified.jojo_ripples$barrageHitsCount() < hitsThisTick;
            addBarrageFinisher(stand, source);
            if (hurt) {
                if (stand instanceof TuskEntity tusk) {
                    tusk.stoppedNailBarrageHit(victim);
                }
                TuskParticleEmitter.sendImpact(server, TuskNailImpactAbility.impactParticle(server), stand,
                        victim.getRandomX(0.5), victim.getY() + victim.getBbHeight() * (0.5 + server.random.nextDouble() * 0.4),
                        victim.getRandomZ(0.5));
            }
        }
    }
}
