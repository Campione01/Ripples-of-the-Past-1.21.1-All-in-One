package rotp.core.mechanics;

import rotp.core.JojoModLivingVariables;
import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.init.ModEntityTypeTags;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.modcompat.OptionalDependencyHelper;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.horse.ZombieHorse;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;

public class JojoDefinitions {

	public static boolean isUndeadOrVampiric(LivingEntity entity) {
		return entity.getType().is(EntityTypeTags.UNDEAD) || isJojoVampiric(entity)
				|| OptionalDependencyHelper.vampirism().isEntityVampire(entity);
	}

//	/** 
//	 * You don't have to call this, it's just a condition to change the PlayerEntity's getMobType() to CreatureAttribute.UNDEAD via a mixin
//	 */
//	public static boolean playerUndeadAttribute(LivingEntity player) {
//		return INonStandPower.getNonStandPowerOptional(player).map(power -> {
//			NonStandPowerType<?> powerType = power.getType();
//			return powerType == ModPowers.VAMPIRISM.get() || powerType == ModPowers.ZOMBIE.get();
//		}).orElse(false);
//	}

	/**
	 * Is treated differently from the conventional vanilla "undead"
	 */
	public static boolean isPlayerJojoVampiric(Player player) {
		return isJojoVampiric(player);
	}

	/** Core vampiric races use the same power data on players and on other living entities. */
	public static boolean isJojoVampiric(LivingEntity entity) {
		PlayerPower power = PlayerPower.get(entity);
		if (power != null) {
			return power.getCurTypeData(
					ModPlayerPowers.VAMPIRISM).isPresent()
					|| power.getCurTypeData(
							ModPlayerPowers.PILLAR_MAN)
							.isPresent()
					|| power.getCurTypeData(
							ModPlayerPowers.ZOMBIE)
							.isPresent();
		}
		return false;
	}

	public static boolean isAffectedByHamon(LivingEntity entity) {
		return !CoreWeaknesses.isRemoved(entity, CoreWeaknesses.HAMON) && hasHamonWeakness(entity);
	}

	public static boolean hasHamonWeakness(LivingEntity entity) {
		// 1.16 JojoModUtil: entity type tags win over the undead check, no_hamon_damage first
		if (entity.getType().is(ModEntityTypeTags.NO_HAMON_DAMAGE)) {
			return false;
		}
		if (entity.getType().is(ModEntityTypeTags.HAMON_DAMAGE)) {
			return true;
		}
		return isUndeadOrVampiric(entity);
	}

	public static boolean canBleed(LivingEntity entity) {
		if (entity.getType().is(EntityTypeTags.UNDEAD)) {
			return entity instanceof Player
					|| entity instanceof PowerUserMobEntity
					|| entity instanceof Zombie && !(entity instanceof Husk)
					|| entity instanceof Zoglin
					|| entity instanceof ZombieHorse;
		}
		if (JojoModLivingVariables.get(entity).isDyingBody()) {
			return false;
		}
		return entity instanceof Player
				|| entity instanceof PowerUserMobEntity
				|| entity instanceof AgeableMob
				|| entity instanceof WaterAnimal
				|| isPerson(entity)
				|| entity.getType().is(ModEntityTypeTags.CAN_BLEED);
	}

	/** A person for whoever drinks blood: more of it than from an animal, and one more in the count of people drained. */
	public static boolean isPerson(LivingEntity entity) {
		return entity instanceof Player
				|| entity instanceof Npc
				|| entity instanceof AbstractIllager
				|| entity.getType().is(ModEntityTypeTags.PEOPLE);
	}

	public static boolean isDyingBody(LivingEntity entity) {
		return JojoModLivingVariables.get(entity).isDyingBody();
	}
	
}
