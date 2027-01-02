package rotp.core.impl.stands.silverchariot;

import javax.annotation.Nullable;

import rotp.core.api.entity.TargetContact;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandSkillWalls;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.api.world.FinishedChunks;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.AimingEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.entity.StandWeaponHands;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class SilverChariotSweepingAttackAbility extends StandEntityAbility {

	private static final int STAMINA_COST = 50;
	private static final int PERFORM_TICKS = 3;

	public SilverChariotSweepingAttackAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, SweepingStrike::new);
		partsRequired(StandPart.ARMS);
		setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM_TICKS);
	}

	/** 1.16 SilverChariotSweepingAttack was a StandEntityHeavyAttack, whose standKeepsTarget kept only an entity. */
	@Override
	public boolean takesPressedTarget(StandEntity standEntity, ActionTarget target) {
		return target.getType() == ActionTarget.TargetType.ENTITY && super.takesPressedTarget(standEntity, target);
	}

	// 1.16 StandEntityHeavyAttack.standKeepsTarget: the task keeps the entity, checked on every tick
	@Override
	protected boolean keepsTaskTargetType(StandEntity standEntity, ActionTarget target) {
		return target.getType() == ActionTarget.TargetType.ENTITY;
	}

	// 1.16 StandEntityHeavyAttack.lockOnTargetPosition: the sweep turns the Stand to its target, never its offset
	@Override
	public boolean lockOnTargetPosition(StandPower standPower, StandEntity standEntity, EntityActionInstance action) {
		return false;
	}

	@Override
	public void initActionFromConfig(EntityActionInstance action, Level level, 
			LivingEntity powerUser, LivingEntity performer) {
		super.initActionFromConfig(action, level, powerUser, performer);
		if (!level.isClientSide() && performer instanceof StandEntity stand) {
			action.phasesLength.put(ActionPhase.WINDUP, Math.max(StandStatFormulas.getHeavyAttackWindup(
					stand.getPunchSpeed(), stand.getFinisherMeter()) - PERFORM_TICKS / 2, 1));
			// recovery is set in onActionSet from the finisher snapshot
		}
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		if (!check.isPositive()) {
			return check;
		}
		if (lacksBlade(context)) {
			return ConditionCheck.createNegative("chariot_rapier");
		}
		return check;
	}

	private static boolean lacksBlade(Power<?> context) {
		// Client-aware: the HUD greys the move from the Stand's synced flag
		return !SilverChariotState.hasBlade(PowerClass.STAND.cast(context));
	}

	public static class SweepingStrike extends EntityActionInstance {
		@Override
		protected boolean usesStandAttackContacts() {
			return true;
		}

		private boolean playedSwingSound;
		private boolean recoveryReread;

		public SweepingStrike(EntityActionType ability) {
			super(ability);
		}

		@Override
		@Nullable
		public InteractionHand getStrikingHand() {
			return getPerformer() instanceof StandEntity stand ? StandWeaponHands.silverChariotCut(stand) : null;
		}

		@Override
		public void setPhase(ActionPhase newPhase, int tick) {
			recoveryReread = false;
			super.setPhase(newPhase, tick);
			if (recoveryReread) {
				recoveryReread = false;
				syncPhaseChanges();
			}
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			recoveryReread = SilverChariotDashAttackAbility.readRecoveryAtEntry(this, newPhase);
		}

		@Override
		public void onActionSet(EntityActionInstance prevAction) {
			playedSwingSound = false;
			aimAs = AimingEntity.STAND;
			if (performer instanceof StandEntity stand) {
				double minOffset = Math.min(0.5, stand.getEffectiveRange());
				double maxOffset = Math.min(2, stand.getMaxRange());
				ActionTarget target = captureActionTargetFromAim(stand);
				keepStandAimedAtTarget(target);
				setStandFrontOffsetFromTarget(stand, target, minOffset, maxOffset);
				SilverChariotDashAttackAbility.setHeavyFinisher(this, stand);
			}
			else {
				keepStandAimedAtTarget();
			}
		}

		// 1.16 StandEntityHeavyAttack.getOffsetFromUser, asked on every tick of the task: front3dOffset of its target
		@Override
		public void updateStandOffset(StandEntity stand) {
			StandEntityBarrageAbility.refreshFrontOffset(this, stand, getTaskTarget(stand.level()),
					Math.min(0.5, stand.getEffectiveRange()), Math.min(2, stand.getMaxRange()));
		}

		@Override
		public void actionTick() {
			if (playedSwingSound || getPhase() != ActionPhase.WINDUP || getPhaseTicksLeft() > 1) {
				return;
			}
			Level level = level();
			if (!level.isClientSide() || !(getPerformer() instanceof StandEntity stand) || !ClientGlobals.canHearStand(stand)) {
				return;
			}
			LivingEntity user = getPowerUser();
			Vec3 lookXZ = stand.getLookAngle().multiply(1.0, 0.0, 1.0);
			if (lookXZ.lengthSqr() < 1.0E-6 && user != null) {
				lookXZ = straightAhead(stand, user);
			}
			if (lookXZ.lengthSqr() < 1.0E-6) {
				lookXZ = new Vec3(0.0, 0.0, 1.0);
			}
			lookXZ = lookXZ.normalize();
			level.playLocalSound(stand.getX(), stand.getEyeY(), stand.getZ(),
					ClientsideSoundsHelper.withStandSkin(StandWeaponHands.swingSound(stand, StandBlow.HEAVY, getStrikingHand(),
							ModSoundEvents.SILVER_CHARIOT_SWEEP_HEAVY.get()), stand),
					stand.getSoundSource(), 1.0F, 1.0F, false);
			float size = StandUserSize.of(stand).visualScale();
			level.addParticle(ParticleTypes.SWEEP_ATTACK,
					stand.getX() + lookXZ.x * size,
					stand.getY(0.5),
					stand.getZ() + lookXZ.z * size,
					lookXZ.x, 0.0, lookXZ.z);
			playedSwingSound = true;
		}

		// for a Stand that looks straight up or down, whose look has no direction along the ground: a steered one keeps its own
		private static Vec3 straightAhead(StandEntity stand, LivingEntity user) {
			LivingEntity looker = ActionTargetRange.standLooker(stand, user);
			return looker == stand ? Vec3.directionFromRotation(0.0F, stand.getYRot())
					: user.getLookAngle().multiply(1.0, 0.0, 1.0);
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			if (level.isClientSide()) {
				return;
			}
			LivingEntity user = getPowerUser();
			if (user == null) {
				return;
			}
			if (!(getPerformer() instanceof StandEntity stand)) {
				return;
			}
			SilverChariotState state = SilverChariotState.get(user);
			if (state != null && !state.hasRapier() && StandWeaponProfiles.held(stand) == null) {
				return;
			}
			Vec3 lookVec = stand.getLookAngle();
			if (lookVec.lengthSqr() < 1.0E-6) {
				lookVec = user.getLookAngle();
			}
			if (lookVec.lengthSqr() < 1.0E-6) {
				lookVec = new Vec3(0.0, 0.0, 1.0);
			}
			Vec3 sweepLook = lookVec.normalize();

			Vec3 lookXZ = sweepLook.multiply(1.0, 0.0, 1.0);
			if (lookXZ.lengthSqr() < 1.0E-6) {
				lookXZ = straightAhead(stand, user);
			}
			if (lookXZ.lengthSqr() < 1.0E-6) {
				lookXZ = new Vec3(0.0, 0.0, 1.0);
			}
			lookXZ = lookXZ.normalize();
			double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
			AABB area = stand.getBoundingBox().inflate(reach, 0.0, reach);
			boolean wallsHide = StandSkillWalls.wallsHideEntities(level, this);
			boolean burningAtStart = stand.isSilverChariotRapierOnFire();
			boolean struck = false;
			for (TargetContact hit : TargetContacts.partContacts(level, area, stand.position(),
					(contact, owner) -> owner instanceof LivingEntity living && living != user && living != stand
							&& !living.isSpectator() && living.isAlive() && contact.isPickable() && stand.canAttack(living)
							&& sweepCosine(stand, sweepLook, contact.position()) > -0.5
							&& !(wallsHide && StandEntityHeavyPunchAbility.wallHidesFromStand(stand, contact)))) {
				double cos = sweepCosine(stand, sweepLook, hit.contact().position());
				if (cos <= -0.5) continue;
				float dmgAmount = StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage());
				if (cos < 0.5) {
					dmgAmount *= (float) StandSpecials.SC_SWEEP_SHARE.getFor(stand);
				}
				DamageSource dmgSource = makePunchDamageSource();
				((DamageSourceModified) dmgSource).jojo_ripples$modifyKnockback(1F, 1);
				((DamageSourceModified) dmgSource).jojo_ripples$setStandInvulTicks(10);
				if (standEntityAttack(stand, hit.contact(), dmgSource, dmgAmount)) {
					if (!struck) {
						StandWeaponHands.playHitSound(stand, StandBlow.HEAVY, getStrikingHand(), hit.contact().getBoundingBox().getCenter());
						struck = true;
					}
					SilverChariotDashAttackAbility.afterHeavyHit(stand, hit.owner());
				}
			}
			// 1.16 StandEntityTask paid after the sweep and ignored the result: a short bar just drops to 0
			StandAbilityStamina.consume(ability, StandPower.get(user), STAMINA_COST, false);

			level.addParticle(ParticleTypes.SWEEP_ATTACK,
					stand.getX() + lookXZ.x,
					stand.getY(0.5),
					stand.getZ() + lookXZ.z,
					lookXZ.x, 0.0, lookXZ.z);

			// Only spend a flame the blade already carried into this sweep.
			if (burningAtStart && stand.isSilverChariotRapierOnFire()) {
				SCFlameSwingEntity flame = new SCFlameSwingEntity(stand, level);
				flame.shootFromRotation(stand, 1.5F, 0.0F);
				addProjectileWithStandStats(flame);
				stand.removeSilverChariotRapierFire();
			}
			else if (stand.canCatchSilverChariotFire()) {
				sweepFireSources(stand, area, sweepLook, wallsHide);
			}
		}

		private static double sweepCosine(StandEntity stand, Vec3 look, Vec3 pos) {
			Vec3 delta = pos.subtract(stand.position());
			return delta.lengthSqr() < 1.0E-6 ? -1.0 : look.dot(delta.normalize());
		}

		private static void sweepFireSources(StandEntity stand, AABB area, Vec3 look, boolean wallsHide) {
			Level level = stand.level();
			for (Projectile shot : level.getEntitiesOfClass(Projectile.class, area, Projectile::isAlive)) {
				if (insideSweep(stand, look, shot.position())
						&& !(wallsHide && StandEntityHeavyPunchAbility.wallHidesFromStand(stand, shot))
						&& stand.catchSilverChariotProjectileFire(shot)) {
					return;
				}
			}

			BlockPos min = BlockPos.containing(area.minX, area.minY, area.minZ);
			BlockPos max = BlockPos.containing(Math.nextDown(area.maxX), Math.nextDown(area.maxY), Math.nextDown(area.maxZ));
			for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
				if (!FinishedChunks.isReady(level, pos)) continue;
				BlockState state = level.getBlockState(pos);
				if (!(state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA)
						|| state.is(BlockTags.CAMPFIRES) && state.getOptionalValue(BlockStateProperties.LIT).orElse(false))) {
					continue;
				}
				Vec3 center = Vec3.atCenterOf(pos);
				if (!insideSweep(stand, look, center)) continue;
				if (wallsHide) {
					BlockHitResult hit = HitResultUtil.clipBlocks(new ClipContext(stand.getEyePosition(), center,
							ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, stand), level);
					if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) continue;
				}
				if (stand.catchSilverChariotBlockFire(pos)) return;
			}
		}

		private static boolean insideSweep(StandEntity stand, Vec3 look, Vec3 pos) {
			Vec3 delta = pos.subtract(stand.position());
			return delta.lengthSqr() < 1.0E-6 || look.dot(delta.normalize()) > -0.5;
		}
	}

	@Override
	public float getStaminaCost(Power<?> context) {
		return STAMINA_COST;
	}
}
