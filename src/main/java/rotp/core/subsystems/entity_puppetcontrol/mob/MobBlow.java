package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.core.JojoMod;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MeleeAttackGoalInvoker;
import rotp.core.util.constants.EntityEvents;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

/** The left button: the creature's own blow at its own rhythm, half again as strong as it strikes by itself. */
final class MobBlow {
	private static final AttributeModifier STRONGER = new AttributeModifier(
			JojoMod.resLoc("steered_blow"), 0.5D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	/** From its eyes, like a player's; a creature that strikes further by itself still does. */
	private static final double REACH_BLOCKS = 3.0D;
	private static final float AIM_MARGIN_BLOCKS = 0.3F;
	private static final int REST_TICKS = 20;
	private static final int HOGLIN_REST_TICKS = 40;
	private static final int YOUNG_HOGLIN_REST_TICKS = 15;
	private static final int BEAR_RISES_TICKS = 8;

	private final SteeredMob steered;
	private final Mob mob;
	private final MobButtons buttons;
	private int bearRisesTicks;

	MobBlow(SteeredMob steered, MobButtons buttons) {
		this.steered = steered;
		this.mob = steered.mob();
		this.buttons = buttons;
	}

	void press(@Nullable HitResult aimed) {
		LivingEntity seen = MobCrosshair.beingIn(aimed);
		LivingEntity victim = seen != null && steered.crosshair().canBeAimedAt(seen) && isInReach(seen) ? seen : inFront();
		if (victim != null && SteeredHarm.mayHarm(steered.guide(), victim)) {
			strike(victim);
		}
		else {
			strikeAir();
		}
	}

	/** While the button is held it strikes whoever comes into reach. */
	void hold() {
		LivingEntity victim = inFront();
		if (victim != null && SteeredHarm.mayHarm(steered.guide(), victim)) {
			strike(victim);
		}
	}

	void tick() {
		if (bearRisesTicks > 0 && --bearRisesTicks == 0 && mob instanceof PolarBear bear) {
			bear.setStanding(false);
		}
	}

	void end() {
		if (bearRisesTicks > 0) {
			bearRisesTicks = 1;
			tick();
		}
	}

	@Nullable
	private LivingEntity inFront() {
		LivingEntity being = MobCrosshair.beingIn(steered.crosshair()
				.pick(REACH_BLOCKS + mob.getBbWidth() / 2.0F, AIM_MARGIN_BLOCKS, ClipContext.Block.COLLIDER));
		return being != null && isInReach(being) ? being : null;
	}

	private boolean isInReach(LivingEntity being) {
		return (mob.isWithinMeleeAttackRange(being)
				|| being.getBoundingBox().distanceToSqr(mob.getEyePosition()) <= REACH_BLOCKS * REACH_BLOCKS)
				&& mob.hasLineOfSight(being);
	}

	private void strike(LivingEntity victim) {
		AttributeInstance strength = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		int restTicks = restAfterOwnBlow();
		if (strength == null || mob instanceof Bee bee && bee.hasStung()) {
			mob.swing(InteractionHand.MAIN_HAND);
			ControlledMobBehaviorLeases.strikeUnarmed(mob, victim);
		}
		else {
			strength.addOrUpdateTransientModifier(STRONGER);
			try {
				restTicks = strikeAsItsKindDoes(victim, restTicks);
			}
			finally {
				strength.removeModifier(STRONGER.id());
			}
		}
		struck(restTicks);
	}

	private int strikeAsItsKindDoes(LivingEntity victim, int restTicks) {
		for (MeleeAttackGoal goal : steered.goalsOf(MeleeAttackGoal.class)) {
			MeleeAttackGoalInvoker melee = (MeleeAttackGoalInvoker) goal;
			melee.setTicksUntilNextAttack(0);
			if (melee.callCanPerformAttack(victim)) {
				melee.callCheckAndPerformAttack(victim);
				int ownRestTicks = melee.callGetTicksUntilNextAttack();
				return ownRestTicks > 0 ? ownRestTicks : restTicks;
			}
		}
		mob.swing(InteractionHand.MAIN_HAND);
		mob.doHurtTarget(victim);
		return restTicks;
	}

	private int restAfterOwnBlow() {
		if (mob instanceof HoglinBase) {
			return mob.isBaby() ? YOUNG_HOGLIN_REST_TICKS : HOGLIN_REST_TICKS;
		}
		return REST_TICKS;
	}

	private void strikeAir() {
		SoundEvent sound = switch (mob) {
			case IronGolem golem -> SoundEvents.IRON_GOLEM_ATTACK;
			case Hoglin hoglin -> SoundEvents.HOGLIN_ATTACK;
			case Zoglin zoglin -> SoundEvents.ZOGLIN_ATTACK;
			case Ravager ravager -> SoundEvents.RAVAGER_ATTACK;
			default -> null;
		};
		if (sound != null) {
			mob.makeSound(sound);
		}
		mob.swing(InteractionHand.MAIN_HAND);
		mob.level().broadcastEntityEvent(mob, EntityEvents.MOB_ATTACK_ANIMATION);
		struck(restAfterOwnBlow());
	}

	private void struck(int restTicks) {
		if (mob instanceof PolarBear bear) {
			bear.setStanding(true);
			bearRisesTicks = BEAR_RISES_TICKS;
		}
		buttons.restAfterBlow(restTicks);
		steered.showItStruck();
	}
}
