package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MobInvoker;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.RangedAttackGoalAccessor;
import rotp.core.subsystems.entity_puppetcontrol.BodyCrosshair;
import rotp.core.subsystems.entity_puppetcontrol.SteeredHarm;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a creature shoots or throws by itself: a bow is drawn, a crossbow loaded and then shot, everything else thrown as long
 * as the button is held. It flies to where the guide looks and half again as fast.
 */
final class MobWeapon implements RightButtonWay {
	private static final double SIGHT_BLOCKS = 128.0D;
	private static final float AIM_MARGIN_BLOCKS = 0.3F;
	private static final float SPEED_SHARE = 1.5F;
	private static final float LEAST_BOW_POWER = 0.1F;
	private static final int LOADS_AGAIN_TICKS = 4;

	private enum Kind { BOW, CROSSBOW, THROWN }

	private final SteeredMob steered;
	private final Mob mob;
	private final MobButtons buttons;
	private Kind kind = Kind.THROWN;
	@Nullable private RangedAttackGoal thrower;
	private int ticksSinceShot;
	@Nullable private Aim aim;

	MobWeapon(SteeredMob steered, MobButtons buttons) {
		this.steered = steered;
		this.mob = steered.mob();
		this.buttons = buttons;
	}

	@Override
	public boolean press(@Nullable HitResult aimed) {
		if (mob instanceof RangedAttackMob && !steered.goalsOf(RangedBowAttackGoal.class).isEmpty()
				&& mob.isHolding(held -> held.getItem() instanceof BowItem)) {
			kind = Kind.BOW;
			mob.startUsingItem(ProjectileUtil.getWeaponHoldingHand(mob, item -> item instanceof BowItem));
			mob.setAggressive(true);
			return true;
		}
		if (mob instanceof CrossbowAttackMob && mob.isHolding(held -> held.getItem() instanceof CrossbowItem)) {
			kind = Kind.CROSSBOW;
			ticksSinceShot = LOADS_AGAIN_TICKS;
			if (CrossbowItem.isCharged(crossbow())) {
				shootCrossbow();
			}
			return true;
		}
		thrower = findThrower();
		if (thrower == null) {
			return false;
		}
		kind = Kind.THROWN;
		thrower.start();
		throwOne();
		return true;
	}

	@Override
	public void hold(int heldTicks) {
		switch (kind) {
			case BOW -> {}
			case CROSSBOW -> loadCrossbow();
			case THROWN -> throwOne();
		}
	}

	@Override
	public void release(boolean acts) {
		switch (kind) {
			case BOW -> {
				float power = BowItem.getPowerForTime(mob.getTicksUsingItem());
				boolean drawn = acts && mob.getUseItem().getItem() instanceof BowItem && power >= LEAST_BOW_POWER;
				if (drawn) {
					letFly(SPEED_SHARE * power, target -> ((RangedAttackMob) mob).performRangedAttack(target, power));
				}
				mob.stopUsingItem();
				mob.setAggressive(false);
			}
			case CROSSBOW -> {
				if (mob.isUsingItem()) {
					mob.stopUsingItem();
				}
				((CrossbowAttackMob) mob).setChargingCrossbow(false);
			}
			case THROWN -> {
				if (thrower != null) {
					thrower.stop();
					thrower = null;
				}
			}
		}
	}

	// ---- crossbow

	private ItemStack crossbow() {
		return mob.getItemInHand(crossbowHand());
	}

	private InteractionHand crossbowHand() {
		return ProjectileUtil.getWeaponHoldingHand(mob, item -> item instanceof CrossbowItem);
	}

	private void loadCrossbow() {
		ItemStack crossbow = crossbow();
		if (++ticksSinceShot < LOADS_AGAIN_TICKS || !(crossbow.getItem() instanceof CrossbowItem)
				|| CrossbowItem.isCharged(crossbow)) {
			return;
		}
		CrossbowAttackMob shooter = (CrossbowAttackMob) mob;
		if (!mob.isUsingItem()) {
			mob.startUsingItem(crossbowHand());
			shooter.setChargingCrossbow(true);
		}
		else if (mob.getTicksUsingItem() >= CrossbowItem.getChargeDuration(crossbow, mob)) {
			mob.releaseUsingItem();
			shooter.setChargingCrossbow(false);
		}
	}

	private void shootCrossbow() {
		ItemStack crossbow = crossbow();
		// without somebody to shoot at it takes the way the creature looks
		((CrossbowItem) crossbow.getItem()).performShooting(mob.level(), mob, crossbowHand(), crossbow,
				CrossbowItem.MOB_ARROW_POWER * SPEED_SHARE, 1.0F, null);
		((CrossbowAttackMob) mob).onCrossbowAttackPerformed();
		ticksSinceShot = 0;
	}

	// ---- what it throws

	@Nullable
	private RangedAttackGoal findThrower() {
		LivingEntity nobody = nobodyAt(mob.getEyePosition());
		for (RangedAttackGoal goal : steered.goalsOf(RangedAttackGoal.class)) {
			if (mob instanceof RangedAttackMob && isReady(goal, nobody)) {
				return goal;
			}
		}
		return null;
	}

	/** A drowned, for one, only throws with a trident in its hand. */
	private boolean isReady(RangedAttackGoal goal, LivingEntity target) {
		MobInvoker will = (MobInvoker) mob;
		will.setTargetQuietly(target);
		try {
			return goal.canUse();
		}
		finally {
			will.setTargetQuietly(null);
		}
	}

	private void throwOne() {
		if (thrower == null || buttons.restsRight() || !isReady(thrower, nobodyAt(mob.getEyePosition()))) {
			return;
		}
		letFly(SPEED_SHARE, target -> ((RangedAttackMob) mob).performRangedAttack(target, 1.0F));
		RangedAttackGoalAccessor rhythm = (RangedAttackGoalAccessor) thrower;
		buttons.restAfterRight((rhythm.getAttackIntervalMin() + rhythm.getAttackIntervalMax()) / 2);
	}

	// ---- where it flies

	private interface Shot {
		void at(LivingEntity target);
	}

	private void letFly(float speedShare, Shot shot) {
		HitResult ahead = steered.crosshair().pick(SIGHT_BLOCKS, AIM_MARGIN_BLOCKS, ClipContext.Block.COLLIDER);
		LivingEntity being = BodyCrosshair.beingIn(ahead);
		boolean shootsAtThem = being != null && SteeredHarm.mayHarm(steered.guide(), being);
		aim = new Aim(ahead.getLocation(), steered.crosshair().look(), speedShare);
		try {
			shot.at(shootsAtThem ? being : nobodyAt(ahead.getLocation()));
		}
		finally {
			aim = null;
		}
	}

	// its species only knows how to shoot at somebody
	private LivingEntity nobodyAt(Vec3 place) {
		return new ArmorStand(mob.level(), place.x, place.y, place.z);
	}

	void aim(Projectile shot) {
		if (aim != null) {
			aim.turn(shot);
		}
	}

	private static final class Aim {
		private static final double TOO_NEAR_BLOCKS = 0.5D;
		private final Vec3 place;
		private final Vec3 look;
		private final float speedShare;
		/** Turns the first of a shot to the place aimed at; those beside it keep their angle to the first. */
		@Nullable private Quaternionf turn;

		Aim(Vec3 place, Vec3 look, float speedShare) {
			this.place = place;
			this.look = look;
			this.speedShare = speedShare;
		}

		void turn(Projectile shot) {
			Vec3 motion = shot.getDeltaMovement();
			float speed = (float) motion.length();
			if (speed < 1.0E-3F) {
				return;
			}
			Vector3f way = motion.toVector3f().normalize();
			if (turn == null) {
				Vec3 there = place.subtract(shot.position());
				Vec3 wished = there.length() > TOO_NEAR_BLOCKS ? there.normalize() : look;
				turn = new Quaternionf().rotationTo(way, wished.toVector3f());
			}
			turn.transform(way);
			shot.shoot(way.x(), way.y(), way.z(), speed * speedShare, 0.0F);
		}
	}
}
