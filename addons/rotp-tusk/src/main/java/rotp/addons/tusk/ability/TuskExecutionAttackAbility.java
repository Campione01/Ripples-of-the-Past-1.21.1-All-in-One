package rotp.addons.tusk.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.entity.TargetContact;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModSpecialActions;
import rotp.core.network.s2c.TrBarrageHitSoundPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;

public final class TuskExecutionAttackAbility extends StandEntityBarrageAbility {
    public static final String NAME = "tusk_execution_attack";
    private static final ActionAnimIdentifier ANIMATION = ActionAnimIdentifier.getOrCreate(NAME, true);

    public TuskExecutionAttackAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, ExecutionAttackAction::new);
        usageGroup = AbilityUsageGroup.SPECIAL;
        standAutoSummonMode(AutoSummonMode.DISABLED);
        standUserWalkSpeed(1.0F);
        setDefaultPhaseLength(ActionPhase.WINDUP, ExecutionCombatTiming.length(ExecutionCombatTiming.WINDUP));
        setDefaultPhaseLength(ActionPhase.PERFORM, performTicks(false));
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        barrageHitSound(TuskAddon.TUSK_PUNCH_LIGHT);
    }

    public static int performTicks(boolean breach) {
        return breach ? 260 : 200;
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        action.phasesLength.put(ActionPhase.PERFORM, performTicks(performer instanceof TuskEntity stand && stand.isBreachExecution()));
        action.phasesLength.put(ActionPhase.RECOVERY, 0);
    }

    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return ConditionCheck.NEGATIVE;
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
    protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.ENTITY;
    }

    @Override
    public boolean keepsTaskTarget(StandEntity stand, ActionTarget target) {
        return target != null && keepsTaskTargetType(stand, target);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ANIMATION;
    }

    public static final class ExecutionAttackAction extends StandEntityBarrage {
        private ExecutionAttackAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            // The execution controller owns placement and the kept target.
        }

        @Override
        public void updateStandOffset(StandEntity stand) {
        }

        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return cancellingAbility == ModSpecialActions.STAND_UNSUMMON.get();
        }

        @Override
        public void actionTick() {
            if (!(getPerformer() instanceof TuskEntity stand)) {
                return;
            }
            if (getPhase() != ActionPhase.PERFORM || stand.getExecutionCombatStage() != ExecutionCombatTiming.BARRAGE) {
                if (hitsThisTick != 0) {
                    hitsThisTick = 0;
                    stand.resetBarrageParry();
                }
                return;
            }

            Level level = stand.level();
            StandPower power = stand.getUserPower();
            if (power != null) {
                power.consumeStamina(4, true);
            }
            hitsThisTick = getHitsThisTick(level, stand);
            stand.setBarrageHitsThisTick(hitsThisTick);
            if (hitsThisTick == 0) {
                return;
            }
            if (level.isClientSide()) {
                if (ClientGlobals.canHearStand(stand)) {
                    level.playLocalSound(stand.getX(), stand.getEyeY(), stand.getZ(),
                            ClientsideSoundsHelper.withStandSkin(getBarrageSwingSound(), stand), stand.getSoundSource(),
                            getBarrageSwingVolume(stand), getBarrageSwingPitch(stand), false);
                }
            } else {
                stand.executionBarrageTick(this);
            }
        }

        public boolean strike(TuskEntity stand, LivingEntity victim) {
            return strikeEntity(stand, victim, TuskMultipartTargets.dragonHeadOrFirstBodyPart(victim));
        }

        public boolean strikeContact(TuskEntity stand, TargetContact hit) {
            return strikeEntity(stand, (LivingEntity) hit.owner(), hit.contact());
        }

        private boolean strikeEntity(TuskEntity stand, LivingEntity victim, Entity hitEntity) {
            DamageSource source = TuskNailImpactAbility.makePunchDamageSource(this, stand, victim);
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(0.0F, 0.0F);
            modified.jojo_ripples$setStandInvulTicks(0);
            modified.jojo_ripples$setBarrageHitsCount(hitsThisTick);
            float damage = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision()) * hitsThisTick;
            boolean hurt = standEntityAttack(stand, hitEntity, source, damage);
            // The donor delegates to the nail barrage's plain punch, which gives one increment per target.
            stand.addFinisherMeter(0.005F);
            if (hurt || modified.jojo_ripples$barrageHitsCount() < hitsThisTick) {
                TrBarrageHitSoundPacket.send(stand, true, getBarrageHitSound(), hitEntity.getBoundingBox().getCenter());
            }
            if (hurt && stand.level() instanceof ServerLevel level) {
                var particle = TuskNailImpactAbility.impactParticle(level);
                for (int i = 0; i < 2; i++) {
                    TuskParticleEmitter.sendImpact(level, particle, stand, hitEntity.getRandomX(1.15),
                            hitEntity.getY() + hitEntity.getBbHeight() * (0.08 + level.random.nextDouble() * 0.96),
                            hitEntity.getRandomZ(1.15), 1.3);
                }
            }
            return hurt;
        }

        public void stopBarrageSound(TuskEntity stand) {
            TrBarrageHitSoundPacket.send(stand, false, null, null);
        }

        public void strikeHeavy(TuskEntity stand, LivingEntity victim) {
            DamageSource source = TuskNailImpactAbility.makePunchDamageSource(this, stand, victim);
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(0.0F, 0.0F);
            modified.jojo_ripples$setStandInvulTicks(0);
            Entity hitEntity = TuskMultipartTargets.dragonHeadOrFirstBodyPart(victim);
            standEntityAttack(stand, hitEntity, source, StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage()));
            stand.level().playSound(null, victim.blockPosition(), TuskAddon.TUSK_PUNCH_HEAVY.get(),
                    stand.getSoundSource(), 1.0F, 1.0F);
        }
    }
}
