package rotp.core.impl.stands.starplatinum;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandSkillWalls;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.client.sound.sounds.EntityStoppableSoundInstance;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.MathUtil;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class StarInhaleAbility extends StandEntityAbility {
    private static final float INHALE_STAMINA_COST_TICK = 2F;
    private static final int INHALE_COOLDOWN = 80;
    private static final int INHALE_HOLD_DURATION_MAX = 80;
    public static final double FRONT_OFFSET = 1.5;

    public StarInhaleAbility(AbilityType<?> abilityType, AbilityId abilityId) {
    	super(abilityType, abilityId, InhaleAbilityInstance::new);
    	cooldown(INHALE_COOLDOWN);
    	setDefaultPhaseLength(ActionPhase.PERFORM, 80);
    	partsRequired(StandPart.MAIN_BODY);
    }

    // 1.16 StarPlatinumInhale had only a stamina cost per tick (staminaCostTick), which a Stand-bearing mob
    // did not compare with its stamina (getStaminaCost 0)
    @Override
    public float getStaminaCost(Power<?> context) {
        return 0.0F;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
    	return false;
    }

    // 1.16 holdType(80): PowerBaseImpl.tickHeldAction rechecked the inhale on each of its held ticks, the Stand's
    // body (partsRequired) among them, and a failed check sent the task into its recovery.
    @Override
    public boolean isActionHeld(EntityActionInstance action) {
    	return action.getPhase() == ActionPhase.PERFORM || super.isActionHeld(action);
    }

    @Override
    public boolean isHoldAction() {
    	return true;
    }

    @Override
    public int getCooldown(Power<?> context, int ticksHeld) {
    	int cooldown = super.getCooldown(context, ticksHeld);
    	if (cooldown <= 0) {
    		return 0;
    	}
    	int held = Mth.clamp(ticksHeld, 0, INHALE_HOLD_DURATION_MAX);
    	return cooldown * held / INHALE_HOLD_DURATION_MAX;
    }

    public static class InhaleAbilityInstance extends EntityActionInstance {
    	private boolean cooldownSet;
        private ActionPhase lastActivePhase;
        private boolean cooldownSetOnClear;
        private int cooldownBeforeClear;
        private int cooldownTotalBeforeClear;

        public InhaleAbilityInstance(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance prevAction) {
            super.onActionSet(prevAction);
            if (getPhase() != null) {
                lastActivePhase = getPhase();
            }
            // Input rollback reinstalls this same action after its removal callback ran.
            if (cooldownSetOnClear && !level().isClientSide()) {
                cooldownSetOnClear = false;
                cooldownSet = false;
                LivingEntity user = getPowerUser();
                StandPower standPower = user != null ? StandPower.get(user) : null;
                if (standPower != null && ability instanceof StarInhaleAbility inhaleAbility) {
                    standPower.restoreAbilityCooldown(inhaleAbility.name(), cooldownBeforeClear, cooldownTotalBeforeClear);
                }
            }
            // in front of the user along the look, where the official port has it: 1.16's 0.25 behind him overlapped his model
            setStandOffset(0, FRONT_OFFSET, StandOffsetFromUser.Rotations.HEAD_XY, false);
        }

        // where the Stand's mouth is drawn, as in 1.16, whose 0.75 was of a Stand 2.1 high: of the port's 1.8 that is the chest
        public static Vec3 mouthPosition(StandEntity standEntity) {
            return standEntity.position()
                    .add(0, standEntity.getBbHeight() * 0.9F, 0)
                    .add(new Vec3(0, standEntity.getBbHeight() / 16F, standEntity.getBbWidth() * 0.5F)
                            .xRot(-standEntity.getXRot() * MathUtil.DEG_TO_RAD)
                            .yRot(-standEntity.getYRot() * MathUtil.DEG_TO_RAD));
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance newAction) {
            super.onActionCleared(newAction);
            if (!canceledByAbsoluteStop && !cooldownSet && !level().isClientSide()) {
                LivingEntity user = getPowerUser();
                StandPower standPower = user != null ? StandPower.get(user) : null;
                if (standPower != null && ability instanceof StarInhaleAbility inhaleAbility) {
                    cooldownBeforeClear = standPower.getAbilityCooldown(inhaleAbility.name());
                    cooldownTotalBeforeClear = standPower.getAbilityCooldownTotal(inhaleAbility.name());
                    cooldownSetOnClear = true;
                    setCooldownFromHeldTicks();
                }
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM) {
                return;
            }

            Level level = level();
            if (!(performer instanceof StandEntity standEntity)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (!level.isClientSide()) {
                // 1.16 StandEntityTask paid each perform tick and ignored the result: an empty bar stays at 0
                StandPower standPower = user != null ? StandPower.get(user) : null;
                StandAbilityStamina.consume(ability, standPower, INHALE_STAMINA_COST_TICK, true);
            }

            Vec3 mouthPos = mouthPosition(standEntity);

            Vec3 spLookVec = standEntity.getLookAngle();
            float size = StandUserSize.of(standEntity).moveSizeScale();
            double range = StandSpecials.SP_INHALE_REACH.getFor(standEntity) * size;
            level.getEntities(standEntity, standEntity.getBoundingBox().inflate(range, range, range),
                    entity -> spLookVec.dot(entity.position().subtract(standEntity.position()).normalize()) > 0.886
                            && (!StandSkillWalls.wallsHideEntities(standEntity) || standEntity.hasLineOfSight(entity))
                            && entity.distanceToSqr(standEntity) > 0.5 * size * size
                            && !entity.is(user)
                            && canInhaleAffectEntity(level, entity)
            ).forEach(entity -> {
                // in the Stand's own blocks: the pull's falloff, where it holds and the suffocation follow the area's size
                double distance = entity.distanceTo(standEntity) / size;

                double efficiency = standEntity.getStandEfficiency();
                Vec3 suctionVec = mouthPos.subtract(entity.getBoundingBox().getCenter())
                        .normalize().scale(0.5 * efficiency);

                entity.setDeltaMovement(distance > 2 ?
                        entity.getDeltaMovement().add(suctionVec.scale(1 / distance))
                        : suctionVec.scale(Math.max(distance - 1, 0)));

                if (!level.isClientSide() && distance < 4 && entity instanceof LivingEntity livingEntity) {
					DamageUtil.suffocateTick(livingEntity, 0.025F);
                }
            });

            if (level.isClientSide()) {
                for (int i = 0; i < MathUtil.fractionRandomInc(2.5); i++) {
                    spawnAirStreamParticle(level, mouthPos, spLookVec, range, size);
                }
            }
        }

        private void spawnAirStreamParticle(Level level, Vec3 mouthPos, Vec3 lookVec, double range, float size) {
            Vec3 particlePos = mouthPos.add(lookVec.scale(range)
                    .xRot((float) ((Math.random() * 2 - 1) * Math.PI / 6))
                    .yRot((float) ((Math.random() * 2 - 1) * Math.PI / 6)));
            Vec3 vecToStand = mouthPos.subtract(particlePos).normalize().scale(0.75 * size);
            level.addParticle(ModParticles.AIR_STREAM.get(), particlePos.x, particlePos.y, particlePos.z, vecToStand.x, vecToStand.y, vecToStand.z);
        }

        private boolean canInhaleAffectEntity(Level level, Entity entity) {
            if (level instanceof ServerLevel serverLevel && serverLevel.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
                return !serverLevel.getData(ModDataAttachmentTypes.TIME_STOP.get()).shouldFreeze(entity);
            }
            return !level.isClientSide() || !TimeStopState.shouldFreezeClientEntity(entity);
        }

        // 1.16 StarPlatinumInhale was a holdType Stand action
        @Override
        public boolean isHoldTypeStandAction() {
            return true;
        }

        @Override
        public void onButtonStopHold() {
			startRecovery();
        }

        private void setCooldownFromHeldTicks() {
        	if (cooldownSet || level().isClientSide()) {
        		return;
        	}
        	LivingEntity user = getPowerUser();
        	StandPower standPower = user != null ? StandPower.get(user) : null;
        	if (standPower != null && ability instanceof StarInhaleAbility inhaleAbility) {
                float ticksPassed = getPhase() != null ? getFullTicksPassed()
                        : lastActivePhase != null ? calcFullTicks(lastActivePhase, getPhaseTick()) : 0;
                int ticksHeld = Mth.floor(Math.min(ticksPassed, INHALE_HOLD_DURATION_MAX));
        		inhaleAbility.setCooldownOnUse(standPower, ticksHeld);
        		cooldownSet = true;
        	}
        }

        @Override
        public void onSetPhase(ActionPhase newPhase) {
            super.onSetPhase(newPhase);
            if (newPhase == ActionPhase.RECOVERY) {
            	setCooldownFromHeldTicks();
            }
            if (newPhase != null) {
                lastActivePhase = newPhase;
            }
            Level level = level();
            if (!level.isClientSide()) {
                return;
            }

            if (newPhase == ActionPhase.PERFORM) {
                if (performer instanceof StandEntity stand) {
                	if (!stand.isVisibleForAll() && !ClientGlobals.canHearStands) {
                		return;
                	}
                    EntityStoppableSoundInstance soundInstance = new EntityStoppableSoundInstance(
                            ClientsideSoundsHelper.withStandSkin(ModSoundEvents.STAR_PLATINUM_INHALE.get(), stand),
                            stand.getSoundSource(),
                            1.0F,
                            1.0F,
                            stand,
                            this.id,
                            () -> this.isOver() || this.getPhase() != ActionPhase.PERFORM
                    );
                    ClientsideSoundsHelper.playNonVanillaClassSound(soundInstance);
                }
            }
        }
        
        @Override
    	public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
    		return true;
    	}

        // 1.16 StarPlatinumInhale was not chainable
        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return true;
        }
    }

}
