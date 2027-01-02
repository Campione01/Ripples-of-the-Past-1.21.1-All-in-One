package rotp.core.impl.powers.hamon.abilities;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.hamon.HamonForm;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.sound.HamonSparksLoopSound;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions.MathUtil;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

public class HamonSendoWaveKickAbility extends HamonActionRuntimeAbility {
	private static final float ENERGY_COST = 1000.0F;
	private static final float HAMON_DAMAGE = 3.0F;
	private static final float KNOCKBACK_STRENGTH = 0.75F;
	private static final ActionAnimIdentifier SENDO_WAVE_KICK_ANIM = ActionAnimIdentifier.getOrCreate("sendo_wave_kick", false);
	private static final ActionAnimIdentifier SENDO_WAVE_KICK_LEFT_ITEM_ANIM = ActionAnimIdentifier.getOrCreate("sendo_wave_kick_l", false);
	private static final ActionAnimIdentifier SENDO_WAVE_KICK_RIGHT_ITEM_ANIM = ActionAnimIdentifier.getOrCreate("sendo_wave_kick_r", false);
	private static final ActionAnimIdentifier SENDO_WAVE_KICK_BOTH_ITEMS_ANIM = ActionAnimIdentifier.getOrCreate("sendo_wave_kick_lr", false);
	private static final ActionAnimIdentifier[] SENDO_WAVE_KICK_ANIMS = new ActionAnimIdentifier[] {
			SENDO_WAVE_KICK_ANIM,
			SENDO_WAVE_KICK_LEFT_ITEM_ANIM,
			SENDO_WAVE_KICK_RIGHT_ITEM_ANIM,
			SENDO_WAVE_KICK_BOTH_ITEMS_ANIM
	};

	public HamonSendoWaveKickAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, SendoWaveKickInstance::new);
		setDefaultPhaseLength(ActionPhase.WINDUP, 0);
		setDefaultPhaseLength(ActionPhase.PERFORM, SendoWaveKickInstance.USUAL_SENDO_WAVE_KICK_DURATION);
		setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
	}

	@Override
	protected Limb usedLimb() {
		return Limb.LEGS;
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		if (!check.isPositive()) {
			return check;
		}
		LivingEntity user = context != null ? context.getUser() : null;
		return user != null && user.onGround() ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
	}

	@Override
	public boolean canContinueAction(EntityActionInstance action) {
		LivingEntity user = action.getPowerUser();
		return user != null && user.isAlive() && super.canContinueAction(action);
	}

	@Override
	public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
		LivingEntity user = action != null ? action.getPowerUser() : null;
		return user != null ? SENDO_WAVE_KICK_ANIMS[getSendoWaveKickAnimIndex(user)] : super.getEntityAnim(action);
	}

	private static int getSendoWaveKickAnimIndex(LivingEntity user) {
		boolean leftHandHasItem = !user.getItemInHand(handForSide(user, HumanoidArm.LEFT)).isEmpty();
		boolean rightHandHasItem = !user.getItemInHand(handForSide(user, HumanoidArm.RIGHT)).isEmpty();
		return (leftHandHasItem ? 1 : 0) + (rightHandHasItem ? 2 : 0);
	}

	private static InteractionHand handForSide(LivingEntity user, HumanoidArm side) {
		return user.getMainArm() == side ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
	}

	public static boolean onUserIncomingDamage(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide() || !target.isAlive()) {
			return false;
		}
		EntityActionInstance action = LivingComponentAction.getCurEntityAction(target);
		return action instanceof SendoWaveKickInstance
				&& action.getPhase() == ActionPhase.PERFORM
				&& isMeleeAttack(event.getSource());
	}

	private static boolean isMeleeAttack(DamageSource damageSource) {
		return damageSource.getEntity() instanceof LivingEntity
				&& damageSource.getDirectEntity() != null
				&& damageSource.getDirectEntity().is(damageSource.getEntity());
	}

	public static class SendoWaveKickInstance extends HamonActionRuntimeAbility.HamonRuntimeActionInstance {
		private static final int USUAL_SENDO_WAVE_KICK_DURATION = 10;
		private static final int MAX_LEAP_DELAY_TICKS = 40;
		private final Set<UUID> damagedEntities = new HashSet<>();
		private int positionWaitingTimer = 0;
		private boolean gavePoints;
		private boolean capturedHamonPointsEnergy;
		private float hamonPointsEnergy;
		private float initialYRot;

		public SendoWaveKickInstance(EntityActionType ability) { super(ability); }

		// 1.16 HamonSendoWaveKick was a continuous player action (IPlayerAction)
		@Override
		public boolean isPlayerAction() {
			return true;
		}

		@Override
		public void onActionSet(EntityActionInstance prevAction) {
			LivingEntity user = getPowerUser();
			if (user != null) {
				initialYRot = user.getYRot();
			}
		}

		public float getInitialYRot() {
			return initialYRot;
		}

		@Override
		protected boolean shouldHoldPhaseAtEnd() {
			// Landing/fluid contact ends the flight, not the nominal pose phase length.
			return getPhase() == ActionPhase.PERFORM;
		}

		@Override
		protected void _onTick() {
			captureHamonPointsEnergy();
			super._onTick();
		}

		// 1.16 picks the side knockback from the server's own body yaw, which lags behind the look yaw.
		// The client keeps the shared alignment, so the pose does not change.
		@Override
		protected boolean alignsBodyYawToLook() {
			return level().isClientSide();
		}

		private void captureHamonPointsEnergy() {
			if (capturedHamonPointsEnergy || getPhase() != ActionPhase.PERFORM || getPhaseTick() >= 1
					|| level().isClientSide()) {
				return;
			}
			LivingEntity user = getPowerUser();
			if (user == null) {
				return;
			}
			PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).ifPresent(hamon -> {
				float pointsEnergy = Math.min(ENERGY_COST, hamon.getEnergy());
				float efficiency = hamon.getActionEfficiency(pointsEnergy, true, ModHamonSkills.SENDO_WAVE_KICK.get(), user);
				hamonPointsEnergy = pointsEnergy * efficiency;
				capturedHamonPointsEnergy = true;
			});
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			LivingEntity user = getPowerUser();
			if (user == null) return;
			damagedEntities.clear();
			user.setOnGround(false);
			if (level.isClientSide()) {
				HamonForm form = HamonData.formOf(user);
				Vec3 leap = Vec3.directionFromRotation(Mth.clamp(user.getXRot(), -45.0F, -18.0F), user.getYRot())
						.scale(1.0D + user.getAttributeValue(Attributes.MOVEMENT_SPEED) * form.kickLeapSpeedShare(5.0D));
				user.setDeltaMovement(leap.x, leap.y * form.kickLeapRiseShare(0.5D), leap.z);
				user.hurtMarked = true;
			}
			else {
				positionWaitingTimer = 0;
				hitTargets(user, level);
			}
		}

		@Override
		public void actionTick() {
			LivingEntity user = getPowerUser();
			if (user == null || getPhase() != ActionPhase.PERFORM) {
				return;
			}
			user.fallDistance = 0;
			if (level().isClientSide()) {
				HamonSparksLoopSound.playSparkSound(user, user.position().add(0.0D, user.getBbHeight() * 0.25D, 0.0D), 1.0F, true);
				return;
			}
			if (getPhaseTick() < 1) {
				return;
			}
			if (shouldStop(user)) {
				if (hasFlown()) {
					sendLandingWave(user);
				}
				forceStop();
				syncPhaseChanges();
				return;
			}
			hitTargets(user, level());
		}

		private void sendLandingWave(LivingEntity user) {
			HamonForm form = HamonData.formOf(user);
			if (form.kickLandingWaves() <= 0) {
				return;
			}
			BlockPos ground = user.blockPosition().below();
			HamonSendoOverdriveEntity wave = new HamonSendoOverdriveEntity(level(), user, Direction.Axis.Y)
					.setRadius(form.kickLandingRadius(), StandUserSize.power(user))
					.setWaveDamage(HamonSendoOverdriveAbility.WAVE_DAMAGE)
					.setWavesCount(form.kickLandingWaves());
			wave.moveTo(Vec3.atCenterOf(ground).subtract(0.0D, wave.getBbHeight() * 0.5D, 0.0D));
			wave.setBlockTarget(ground, Direction.UP);
			level().addFreshEntity(wave);
		}

		// The user's client leaps once the action has reached it. Until its first position off the ground arrives here, the
		// server's own tick of a player finds them on the ground, which is no landing. 1.16's client leapt on the press.
		private boolean shouldStop(LivingEntity user) {
			if (!hasFlown()) {
				if (user.onGround()) {
					return ++positionWaitingTimer >= USUAL_SENDO_WAVE_KICK_DURATION + leapDelayTicks(user);
				}
				positionWaitingTimer = -1;
			}
			return user.onGround() || !user.level().getFluidState(user.blockPosition()).isEmpty();
		}

		private boolean hasFlown() {
			return positionWaitingTimer < 0;
		}

		// Twice what the game has measured: its latency is an average that starts at 0 when the player joins and follows slowly.
		// A client can stretch it by late answers, and nobody strikes the user as long as the kick waits.
		private static int leapDelayTicks(LivingEntity user) {
			return user instanceof ServerPlayer player ? Math.min(MAX_LEAP_DELAY_TICKS,
					Mth.ceil(2.0F * player.connection.latency() / SharedConstants.MILLIS_PER_TICK)) : 0;
		}

		private void hitTargets(LivingEntity user, Level level) {
			boolean points = false;
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, kickHitbox(user),
					entity -> entity != user && entity.isAlive() && JojoModUtil.canHarm(user, entity))) {
				if (damagedEntities.add(target.getUUID())) {
					boolean kickDamage = dealPhysicalDamage(level, user, target);
					boolean hamonDamage = HamonAbilityHelpers.hamonHurt(target, user, HAMON_DAMAGE);
					if (kickDamage || hamonDamage) {
						knockbackSideways(user, target);
						if (user instanceof Player player) {
							HamonUtil.emitHamonSparkParticles(player, target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D), 1.0F);
						}
					}
					if (hamonDamage) {
						points = true;
					}
				}
			}
			if (!gavePoints && points) {
				PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).ifPresent(hamon -> {
					hamon.hamonPointsFromAction(HamonData.HamonStat.STRENGTH, hamonPointsEnergy);
					hamon.syncOnUpdate(user);
				});
				gavePoints = true;
			}
		}

		private static boolean dealPhysicalDamage(Level level, LivingEntity user, LivingEntity target) {
			DamageSource damageSource = user instanceof Player player
					? level.damageSources().playerAttack(player)
					: level.damageSources().mobAttack(user);
			return LimitBreakingHits.hurt(target, damageSource, DamageUtil.getDamageWithoutHeldItem(user));
		}

		private static void knockbackSideways(LivingEntity user, LivingEntity target) {
			Vec3 vecToTarget = target.position().subtract(user.position());
			boolean left = Mth.wrapDegrees(user.yBodyRot - MathUtil.yRotDegFromVec(vecToTarget)) < 0.0F;
			float knockbackYRot = (60.0F + user.getRandom().nextFloat() * 30.0F) * (left ? 1.0F : -1.0F);
			knockbackYRot += (float) -Mth.atan2(vecToTarget.x, vecToTarget.z) * MathUtil.RAD_TO_DEG;
			target.knockback(KNOCKBACK_STRENGTH * StandUserSize.power(user).statScale(),
					Mth.sin(knockbackYRot * MathUtil.DEG_TO_RAD),
					-Mth.cos(knockbackYRot * MathUtil.DEG_TO_RAD));
		}

		@Override
		public void onActionCleared(EntityActionInstance newAction) {
			LivingEntity user = getPowerUser();
			if (user != null) {
				user.fallDistance = 0;
			}
		}
	}

	public static AABB kickHitbox(LivingEntity user) {
		float xzAngle = -user.getYRot() * MathUtil.DEG_TO_RAD;
		Vec3 lookVec = new Vec3(Math.sin(xzAngle), 0.0D, Math.cos(xzAngle));
		Vec3 hitboxXZCenter = user.position().add(lookVec.scale(user.getBbWidth() * 0.75F));
		return new AABB(hitboxXZCenter, hitboxXZCenter)
				.inflate(user.getBbWidth() * 1.25F, 0.125D * StandUserSize.power(user).moveSizeScale(), user.getBbWidth() * 1.25F)
				.expandTowards(0.0D, user.getBbHeight() / 2.0D, 0.0D);
	}
}

