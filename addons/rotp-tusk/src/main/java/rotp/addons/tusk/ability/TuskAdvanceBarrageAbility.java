package rotp.addons.tusk.ability;

import java.util.function.BooleanSupplier;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.client.sound.barrage.StandCrySoundHandler;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.JojoModUtil;

public final class TuskAdvanceBarrageAbility extends StandEntityBarrageAbility {
    public static final String NAME = "tusk_advance_barrage";
    public static final int GRAB_WINDUP = 5;
    private static final int PERFORM_TICKS = 157;
    private static final int RECOVERY_TICKS = 5;
    private static final ActionAnimIdentifier IDLE_ANIM = ActionAnimIdentifier.getOrCreate("idle", true);

    public TuskAdvanceBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, AdvanceBarrageAction::new);
        usageGroup = AbilityUsageGroup.SPECIAL;
        standAutoSummonMode(AutoSummonMode.DISABLED);
        standUserWalkSpeed(1.0F);
        setDefaultPhaseLength(ActionPhase.WINDUP, GRAB_WINDUP);
        setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY, RECOVERY_TICKS);
        barrageHitSound(TuskAddon.TUSK_PUNCH_LIGHT);
        barrageCrySound(TuskAddon.JOHNNY_BARRAGE);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        action.phasesLength.put(ActionPhase.PERFORM, PERFORM_TICKS);
        action.phasesLength.put(ActionPhase.RECOVERY, RECOVERY_TICKS);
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
    public boolean keepsTaskTarget(StandEntity stand, ActionTarget target) {
        return target != null
                && keepsTaskTargetType(stand, target.resolveEntityId(stand.level()));
    }

    @Override
    protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
        return target.getMainEntity() instanceof LivingEntity victim
                && victim != stand && victim.isAlive() && !victim.isRemoved() && stand.canAttackEntity(victim);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        if (action.getPhase() == ActionPhase.WINDUP && action.getPerformer() instanceof StandEntity stand) {
            return StandEntityBlockAbility.blockAnim(stand);
        }
        return action.getPhase() == ActionPhase.RECOVERY ? IDLE_ANIM : super.getEntityAnim(action);
    }

    private static final class AdvanceBarrageAction extends StandEntityBarrage {
        private boolean landedHit;

        private AdvanceBarrageAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected int getHoldDurationMax(StandEntity stand) {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean isHoldTypeStandAction() {
            return false;
        }

        @Override
        protected boolean shouldPlayBarrageCry(Level level, StandEntity stand) {
            return false;
        }

        @Override
        public void onSetPhase(ActionPhase phase) {
            super.onSetPhase(phase);
            if (phase == ActionPhase.RECOVERY) {
                phasesLength.put(ActionPhase.RECOVERY, RECOVERY_TICKS);
            } else if (phase == ActionPhase.PERFORM && level().isClientSide()
                    && getPerformer() instanceof StandEntity stand && !stand.isArmsOnlyMode()
                    && ClientGlobals.canHearStand(stand)) {
                playPhaseCry(stand);
            }
        }

        private void playPhaseCry(StandEntity stand) {
            BooleanSupplier stop = () -> isOver() || getPhase() != ActionPhase.PERFORM;
            if (usesEndlessBarrageCry(stand)) {
                StandCrySoundHandler.create(stand, getBarrageCrySound(), 1.0F, 1.0F, stop);
            } else {
                ClientsideSoundsHelper.playNonVanillaClassSound(new EntityStoppableSoundInstance(
                        ClientsideSoundsHelper.withStandSkin(getBarrageCrySound(), stand),
                        stand.getSoundSource(), 1.0F, 1.0F, stand, stand.getRandom().nextLong(), stop));
            }
        }

        @Override
        protected ActionTarget getPunchTarget(StandEntity stand) {
            return getTaskTarget(stand.level());
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
            if (!(stand instanceof TuskEntity tusk) || !(target.getMainEntity() instanceof LivingEntity victim)
                    || !victim.isAlive()) {
                impactSoundDue = false;
                return;
            }

            DamageSource source = makeBarrageDamageSource();
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(0.0F, 0.0F);
            modified.jojo_ripples$setStandInvulTicks(0);
            float damage = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision())
                    * hitsThisTick;
            boolean hurt = standEntityAttack(stand, TuskMultipartTargets.firstBodyPart(victim), source, damage);
            stand.addFinisherMeter(0.005F);
            impactSoundDue = hurt;
            if (!hurt) {
                return;
            }

            victim.invulnerableTime = 0;
            LivingEntity user = tusk.getUser();
            if (tusk.isAdvanceGolden() && level instanceof ServerLevel serverLevel) {
                sendGoldenImpact(serverLevel, tusk, victim);
                if (!landedHit) {
                    InfiniteSpinEffect.apply(victim, user, true);
                }
            }
            landedHit = true;

            if (getPhaseTick() >= PERFORM_TICKS - 1) {
                if (user != null) {
                    JojoModUtil.sayVoiceLine(user, TuskAddon.JOHNNY_BURST, 1.0F, 1.0F, 0, true);
                }
                Vec3 away = victim.position().subtract(stand.position()).multiply(1.0, 0.0, 1.0).normalize();
                victim.setDeltaMovement(away.scale(1.4).add(0.0, 0.2, 0.0));
                victim.hurtMarked = true;
            }
        }

        private static void sendGoldenImpact(ServerLevel level, TuskEntity stand, LivingEntity target) {
            SimpleParticleType particle = switch (level.getRandom().nextInt(3)) {
                case 0 -> TuskAddon.GOLD_IMPACT_A.get();
                case 1 -> TuskAddon.GOLD_IMPACT_B.get();
                default -> TuskAddon.GOLD_IMPACT_C.get();
            };
            double y = target.getY() + target.getBbHeight() * (0.5 + level.getRandom().nextDouble() * 0.4);
            TuskParticleEmitter.sendImpact(level, particle, stand, target.getRandomX(0.5), y, target.getRandomZ(0.5));
        }
    }
}
