package rotp.core.api.creature;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.init.power.ModStands;

import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.animal.Turtle;

/** What a creature can do, as bits an order requires ({@link CreatureOrderType.Builder#requires}). */
public final class CreatureTraits {
	/** An attack damage above 0, or a ranged attacker. */
	public static final long CAN_ATTACK = 1L;
	public static final long HAS_STAND = 1L << 1;
	public static final long FLIES = 1L << 2;
	public static final long SWIMS = 1L << 3;
	/** Horses and their kin, camels, pigs and striders. */
	public static final long RIDEABLE = 1L << 4;
	public static final long AGEABLE_BABY = 1L << 5;
	/** Driven by a brain (memories) rather than by goals. */
	public static final long BRAIN = 1L << 6;
	/** Walks: neither a flier nor a water-only creature. */
	public static final long GROUND = 1L << 7;
	/** Smaller than medium ({@link CreatureSize#isBelowMedium()}). */
	public static final long BELOW_MEDIUM = 1L << 8;
	public static final long MR_PRESIDENT = 1L << 9;

	private CreatureTraits() {}

	public static long of(Mob mob) {
		long traits = 0L;
		if (mob instanceof RangedAttackMob || mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
				&& mob.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0.0D) {
			traits |= CAN_ATTACK;
		}
		StandPower power = StandPower.get(mob);
		if (power != null && power.hasPower()) {
			traits |= HAS_STAND;
			if (power.getPowerType() == ModStands.MR_PRESIDENT.get()) traits |= MR_PRESIDENT;
		}
		PathNavigation navigation = mob.getNavigation();
		boolean flies = mob instanceof FlyingAnimal || mob instanceof FlyingMob || mob instanceof Bat
				|| navigation instanceof FlyingPathNavigation;
		if (flies) {
			traits |= FLIES;
		}
		boolean waterOnly = mob instanceof WaterAnimal || navigation instanceof WaterBoundPathNavigation;
		if (waterOnly || mob instanceof Axolotl || mob instanceof Turtle || mob instanceof Frog
				|| navigation instanceof AmphibiousPathNavigation) {
			traits |= SWIMS;
		}
		if (mob instanceof AbstractHorse || mob instanceof Pig || mob instanceof Strider) {
			traits |= RIDEABLE;
		}
		if (mob instanceof AgeableMob ageable && ageable.isBaby()) {
			traits |= AGEABLE_BABY;
		}
		if (!mob.getBrain().getMemories().isEmpty()) {
			traits |= BRAIN;
		}
		if (!flies && !waterOnly) {
			traits |= GROUND;
		}
		if (CreatureSize.of(mob).isBelowMedium()) {
			traits |= BELOW_MEDIUM;
		}
		return traits;
	}

	public static boolean hasAll(long traits, long required) {
		return (traits & required) == required;
	}

	public static boolean hasAny(long traits, long anyOf) {
		return anyOf == 0L || (traits & anyOf) != 0L;
	}
}
