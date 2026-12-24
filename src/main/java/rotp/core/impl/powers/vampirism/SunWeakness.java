package rotp.core.impl.powers.vampirism;

import rotp.core.JojoModConfig;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.interplay.InterplayConfig;
import rotp.core.block.WoodenCoffinBlock;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.mechanics.VampireSunBurnEffect;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.util.functions.DamageUtil;
import rotp.core.impl.powers.pillarman.PillarmanData;

import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;

public final class SunWeakness {
	public static final float SUN_DAMAGE = 4.0F;

	private SunWeakness() {
	}

	public static boolean isSunny(Level level) {
		if (level.isClientSide()) {
			return false;
		}
		return level.dimensionType().hasSkyLight()
				&& !level.dimensionType().hasCeiling()
				&& level.isDay()
				&& !level.isRaining()
				&& !level.isThundering();
	}

	public static void tickSunBurn(LivingEntity entity, Level level) {
		if (level.isClientSide() || entity.invulnerableTime > 10 || !entityTakesSunDamage(entity)) {
			return;
		}
		float sunDamage = getSunDamage(entity, level);
		if (sunDamage > 0.0F && entity.hurt(DamageUtil.make(level, ModDamageTypes.ULTRAVIOLET), sunDamage)) {
			incSunBurn(entity, 1);
		}
	}

	public static void incSunBurn(LivingEntity entity, int tickUpAmount) {
		MobEffectInstance sunBurnEffect = entity.getEffect(ModStatusEffects.VAMPIRE_SUN_BURN);
		int duration;
		int amplifier;
		if (sunBurnEffect == null) {
			duration = 60 * tickUpAmount;
			amplifier = tickUpAmount - 1;
		}
		else {
			int difficulty = Math.max(entity.level().getDifficulty().getId(), 1);
			duration = sunBurnEffect.getDuration() + 60 * tickUpAmount / difficulty;
			amplifier = duration / 60;
		}
		VampireSunBurnEffect.giveEffectTo(entity, duration, amplifier);
	}

	/** Local sunlight leaves the world's clock and the vanilla brightness test unchanged. */
	public static boolean isSunny(Level level, LivingEntity entity) {
		if (level.isClientSide() || entity.level() != level) {
			return false;
		}
		BlockPos pos = sunCheckPos(entity);
		boolean natural = isSunny(level) && entity.getLightLevelDependentMagicValue() > 0.5F;
		return (natural || inLocalSunlight(level, pos)) && level.canSeeSky(pos);
	}

	private static boolean inLocalSunlight(Level level, BlockPos pos) {
		return InterplayConfig.enabled("sun_weakness") && Interplay.fieldAt(level, pos, Element.LIGHT);
	}

	private static float getSunDamage(LivingEntity entity, Level level) {
		return isSunny(level, entity) ? SUN_DAMAGE : 0.0F;
	}

	private static BlockPos sunCheckPos(LivingEntity entity) {
		BlockPos pos = BlockPos.containing(entity.getX(), Math.round(entity.getY(1.0D)), entity.getZ());
		return entity.getVehicle() instanceof Boat ? pos.above() : pos;
	}

	private static boolean entityTakesSunDamage(LivingEntity entity) {
		if (!hasSunWeakness(entity) && !burnsInLocalSunlight(entity)
				|| isSunWeaknessRemoved(entity)
				|| WoodenCoffinBlock.isSleepingInCoffin(entity)
				|| entity.hasEffect(ModStatusEffects.SUN_RESISTANCE)) {
			return false;
		}
		return PlayerPower.getPowerData(entity, ModPlayerPowers.PILLAR_MAN)
				.map(PillarmanData::isStoneFormEnabled)
				.map(stoneForm -> !stoneForm)
				.orElse(true);
	}

	/** The sunlight of a Stand burns undead mobs even where {@code undeadMobsSunDamage} spares them by day. */
	private static boolean burnsInLocalSunlight(LivingEntity entity) {
		return inLocalSunlight(entity.level(), sunCheckPos(entity)) && canBurnInSunlight(entity);
	}

	// The record itself: isRemoved counts it only while hasSunWeakness holds, which for a mob is up to the setting.
	private static boolean isSunWeaknessRemoved(LivingEntity entity) {
		return CoreWeaknesses.FULL.equals(EntityWeaknesses.recorded(entity).get(CoreWeaknesses.SUNLIGHT));
	}

	private static boolean canBurnInSunlight(LivingEntity entity) {
		return entity.getType() != EntityType.WITHER && JojoDefinitions.isUndeadOrVampiric(entity);
	}

	/** The innate core weakness to the day, regardless of cover, weather, or temporary protection. */
	public static boolean hasSunWeakness(LivingEntity entity) {
		return canBurnInSunlight(entity)
				&& (entity instanceof Player
						|| JojoModConfig.getCommonConfigInstance(entity.level().isClientSide()).undeadMobsSunDamage.get());
	}
}
