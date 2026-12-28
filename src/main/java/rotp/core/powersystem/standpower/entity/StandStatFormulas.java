package rotp.core.powersystem.standpower.entity;

import java.util.Random;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class StandStatFormulas {

	/** The top of the ordinary power scale: above it only damage follows a Stand's power, so every other use reads this cap. */
	public static final double ORDINARY_POWER_CAP = 21;

	public static double ordinaryPower(double strength) {
		return Math.min(strength, ORDINARY_POWER_CAP);
	}

	public static float getHeavyAttackDamage(double strength) {
		float damage = Math.max((float) strength, 1F);
		return damage;
	}

	public static float getHeavyAttackKnockback(double strength, float finisherMeter) {
		return 0.5F + (float) ordinaryPower(strength) / (8 - finisherMeter * 4);
	}

	public static float getUppercutKnockback(double strength, float finisherMeter) {
		return 0.5F + (float) ordinaryPower(strength) / 16 * finisherMeter;
	}

	/** @deprecated Use {@link #getHeavyPunchBlastRadius(StandEntity)} for a live Stand. */
	@Deprecated
	public static float getHeavyPunchBlastRadius(double strength) {
		return Math.min((float) ordinaryPower(strength) * 0.175f, 10);
	}

	/** The blast uses the move's scale once, independently of the damage multiplier. */
	public static float getHeavyPunchBlastRadius(StandEntity stand) {
		return getHeavyPunchBlastRadius(stand.getUnscaledAttackDamage()) * StandUserSize.of(stand).moveSizeScale();
	}

	/** A wall impact loses half a block at normal size, in the same units as the punch's scaled blast. */
	public static float getHeavyImpactBlastRadius(StandEntity stand, float blastRadius) {
		return Math.max(blastRadius - 0.5F * StandUserSize.of(stand).moveSizeScale(), 0F);
	}

	/** @deprecated Use {@link #getChargedHeavyBlastRadius(StandEntity)} for a live Stand. */
	@Deprecated
	public static float getChargedHeavyBlastRadius(double strength) {
		return Math.min((float) ordinaryPower(strength) * 0.25F, 10);
	}

	public static float getChargedHeavyBlastRadius(StandEntity stand) {
		return getChargedHeavyBlastRadius(stand.getUnscaledAttackDamage()) * StandUserSize.of(stand).moveSizeScale();
	}

	public static float getBlockShardVelocity(double strength) {
		return 0.5f + (float) ordinaryPower(strength) * 0.05f;
	}
	
	public static int getHeavyAttackWindup(double speed, float finisherMeter) {
		float f = (40 - (float) speed * 1.25F);
		float min = f / 3;
		float max = f * 2 / 3;
		return Mth.ceil(Mth.lerp(finisherMeter, max, min));
	}
	
	public static int getHeavyAttackRecovery(double speed) {
		return getHeavyAttackRecovery(speed, 0);
	}
	
	public static int getHeavyAttackRecovery(double speed, float punchFinisherMeter) {
		float max = (40 - (float) speed * 1.25F) * 0.75F;
		float min = max / 2;
		return Mth.floor(Mth.lerp(punchFinisherMeter, max, min));
	}


	public static float getLightAttackDamage(double strength) {
		return (float) strength * 0.25F;
	}

	private static final Random RANDOM = new Random();

	/** The light windup in ticks before it is rounded to whole ticks: the mean of the ticks it takes. */
	public static double getLightAttackWindupMean(double speed, float finisherMeter, float guardCounter, boolean firstPunch) {
		double val = (24 - speed) / 4;
		if (val <= 0) return 0;

		if (val > 2) {
			val = Math.max(val * (1.0F - finisherMeter * 0.4F), 2);
		}
		val *= (1F - guardCounter);

		if (firstPunch) {
			val /= 2;
		}
		return val;
	}

	public static int getLightAttackWindup(double speed, float finisherMeter, float guardCounter, boolean firstPunch) {
		return roundAtRandom(getLightAttackWindupMean(speed, finisherMeter, guardCounter, firstPunch));
	}

	public static int getLightAttackWindup(double speed, float finisherMeter, boolean firstPunch) {
		return getLightAttackWindup(speed, finisherMeter, 0, firstPunch);
	}

	/**
	 * The light windup of a punch in a sequence of punches (owner, 2026-11-14). A first punch whose windup is above 0 and
	 * below a tick takes the tick, where rounding at random left it none as often as the windup fell short of the tick;
	 * what it takes beyond its windup, the carry, comes off the windups of the next punches of its sequence, and a windup
	 * of a tick or more never goes below a tick for it. Every other windup rounds as
	 * {@link #getLightAttackWindup(double, float, float, boolean)} rounds it, so a sequence keeps the formula's mean windup
	 * but for the carry still unpaid when it ends, which is below a tick.
	 * @param carry the carry the punch before this one in its sequence left; a first punch starts the sequence without one
	 */
	public static LightWindup getLightAttackWindup(double speed, float finisherMeter, float guardCounter, boolean firstPunch,
			double carry) {
		double mean = getLightAttackWindupMean(speed, finisherMeter, guardCounter, firstPunch);
		if (firstPunch) {
			return mean > 0 && mean < 1 ? new LightWindup(1, 1 - mean) : new LightWindup(roundAtRandom(mean), 0);
		}
		double least = mean >= 1 ? 1 : 0;
		double owed = Math.max(carry, 0);
		double paid = Math.min(owed, Math.max(mean - least, 0));
		return new LightWindup(roundAtRandom(Math.max(mean - paid, least)), owed - paid);
	}

	/** A light windup in whole ticks, and the carry its sequence's next punch takes off its own windup. */
	public record LightWindup(int ticks, double carry) {}

	// whole ticks, the part of a tick taken as often as it is long
	private static int roundAtRandom(double ticks) {
		if (ticks <= 0) return 0;
		int whole = Mth.floor(ticks);
		if (RANDOM.nextDouble() < ticks - whole) whole++;
		return whole;
	}
	
	public static int getLightAttackRecovery(double speed, float finisherMeter) {
		double val = (24 - speed) / 2;
		if (val <= 1) return 1;
		if (val > 4) {
			val = Math.max(val * (1.0F - finisherMeter * 0.4F), 4);
		}
		int ticks = Mth.ceil(val);
		return ticks;
	}


	public static float getBarrageHitDamage(double strength, double precision) {
		float damage = 0.04F + (float) strength * 0.01F;
		if (precision > 0) {
			double pr = precision / 16;
			damage *= 1 + pr * 0.5 * Math.min(pr, 0.5);
		}
		return damage;
	}

	public static float getBarrageHitDamage(double strength) {
		return getBarrageHitDamage(strength, 0);
	}

	/** The lowest pitch of a barrage swing; each swing adds up to 0.2. */
	public static float getBarrageSwingPitch(double strength) {
		return 1.8F - (float) ordinaryPower(strength) * 0.05F;
	}

	/** The share of the normal knockback a barrage hit gives. */
	public static float getBarrageKnockbackFactor(double strength) {
		return Mth.clamp((float) ordinaryPower(strength) * 0.0075F, 0, 1);
	}

	public static int getBarrageHitsPerSecond(double speed) {
		return Math.max((int) (speed * 8.0 - 20.0), 0);
	}

	public static int getBarrageRecovery(double speed) {
		return Mth.floor((40.0 - speed * 1.25) * 0.25);
	}

	public static int getBarrageMaxDuration(double durability) {
		return 20 + (int) (durability * 5.0);
	}


	/** The punch's own part of the charged heavy: power x 1.5, at least 1.5. */
	public static float getChargedHeavyAttackDamage(double strength) {
		float damage = Math.max((float) strength, 1F) * 1.5f;
		return damage;
	}

	public static final float CHARGED_HEAVY_OVER_BARRAGE = 1.1F;

	/**
	 * A fully charged heavy punch (owner, 2026-11): the larger of power x 1.5 and 1.1 x the barrage damage a second of
	 * the same stats, so it hits harder than a second of barrage at every Resolve level.
	 */
	public static float getChargedHeavyAttackDamage(double strength, double speed, double precision) {
		return Math.max(getChargedHeavyAttackDamage(strength),
				getBarrageDamagePerSecond(strength, speed, precision) * CHARGED_HEAVY_OVER_BARRAGE);
	}

	public static float getBarrageDamagePerSecond(double strength, double speed, double precision) {
		return getBarrageHitDamage(strength, precision) * getBarrageHitsPerSecond(speed);
	}

	public static float getChargedHeavyButtonWindup(double speed, float finisherMeter) {
		return getHeavyAttackWindup(speed, finisherMeter) * 1.5f;
	}

	public static float getChargedHeavyPunchWindup(double speed, float finisherMeter) {
		return getHeavyAttackWindup(speed, finisherMeter) * 0.5f;
	}


	public static float getPhysicalResistance(double durability, double strength, float blocked, float damageDealt) {
		double x = (durability * 2 + ordinaryPower(strength) * 1) / 3;
		double resistance = x / (x + 4); // simplified `1 - 1 / (x / 4 + 1)`
		double dmgCoeff = 1;

		if (blocked > 0) {
			dmgCoeff -= 0.8 * blocked;
			double furtherReductionCap = durability / 2;

			if (damageDealt < furtherReductionCap) {
				dmgCoeff *= damageDealt / furtherReductionCap;
			}
		}

		double config = JojoModConfig.getCommonConfigInstance(false).standResistanceMultiplier.get();
		if (config > 1) {
			dmgCoeff /= config;
		}

		resistance += (1 - resistance) * Mth.clamp(1 - dmgCoeff, 0, 1);
		return (float) resistance;
	}

	public static float getBlockingKnockbackMult(double durability) {
		return Mth.clamp((float) Math.pow(2, 1 - durability / 4), 0, 1);
	}

	public static float getStaminaMultiplier(double durability) {
		return 1 + (float) durability / 16;
	}

	public static int getSummonLockTicks(double speed) {
		return Math.max(20 - (int) (speed * 1.25), 0);
	}
	

	public static float getGuardStaminaCost(float incomingDamage) {
		return (float) Math.pow(incomingDamage, 2) / 2;
	}

	public static int getGuardBreakTicks(double durability) {
		return Math.max(240 - (int) (durability * 10), 1);
	}

	public static float getMaxBarrageParryTickDamage(double durability) {
		return Math.max(((float) durability - 4F) * 0.125F, 0);
	}
	

	public static float getLeapStrength(double strength) {
		return (float) ordinaryPower(strength) / 5F;
	}

	public static float getLeapChargeTime(double speed) {
		float pokaHz = 0;
		return pokaHz;
	}

	public static int leapCooldown(double movementSpeed) {
		return dashCooldown(movementSpeed) * 2 + 5;
	}

	public static int dashCooldown(double movementSpeed) {
		return Math.max((int) (30 - movementSpeed * 25), 2);
	}

	public static double getMovementSpeed(double speed) {
		return 0.1 + speed * 0.05;
	}
	

	public static float rangeStrengthFactor(double rangeEffective, double rangeMax, double distance) {
		if (distance <= rangeEffective || rangeEffective >= rangeMax) {
			return 1F;
		}
		float f = (float) ((rangeMax - rangeEffective) / (2 * rangeEffective - rangeMax - distance));
		return Math.max(f * f, 0.25f);
	}

	public static float rangeStrengthFactor(boolean distanceStrengthDecayEnabled,
			double rangeEffective, double rangeMax, double distance) {
		return distanceStrengthDecayEnabled
				? rangeStrengthFactor(rangeEffective, rangeMax, distance)
				: 1F;
	}

	/**
	 * The owner's reach rule for close-range Stands (2026-10-30): past the base reach, the larger of the user's reach and
	 * the Stand's max range, a margin of a quarter of it, at least a block, or of half of it under remote control, at least
	 * two blocks at normal size.
	 * @deprecated Use {@link #meleeReachMargin(double, boolean, double)} with the Stand's reach scale.
	 */
	@Deprecated
	public static double meleeReachMargin(double baseReach, boolean remoteControl) {
		return meleeReachMargin(baseReach, remoteControl, 1.0D);
	}

	/** The base reach already includes size. Only the minimum margin still needs scaling. */
	public static double meleeReachMargin(double baseReach, boolean remoteControl, double reachScale) {
		return remoteControl ? Math.max(baseReach * 0.5, 2 * reachScale) : Math.max(baseReach * 0.25, reachScale);
	}

	/** Full strength up to the base reach, then down in a line to a quarter at the end of the margin. */
	public static float meleeReachStrengthFactor(double distance, double baseReach, double margin) {
		if (distance <= baseReach || margin <= 0) {
			return 1F;
		}
		double past = Math.min((distance - baseReach) / margin, 1);
		return (float) (1 - 0.75 * past);
	}

	/**
	 * The owner's melee rule (2026-12-17): full strength up to the full-strength range; when that is short of the base reach
	 * (the user's reach), 85% from there to it; then down in a line to a quarter at the max reach.
	 */
	public static float meleeReachStrengthFactor(double distance, double fullStrengthRange, double baseReach, double maxReach) {
		if (distance <= fullStrengthRange) {
			return 1F;
		}
		double start = fullStrengthRange < baseReach ? 0.85D : 1D;
		if (distance <= baseReach || maxReach <= baseReach) {
			return (float) start;
		}
		double past = Math.min((distance - baseReach) / (maxReach - baseReach), 1);
		return (float) (start - (start - 0.25D) * past);
	}

	/**
	 * The server's strict melee distance (owner, 2026-12-17): full strength up to the full-strength range, then 50 points
	 * less a block (scaled with the Stand's size), a tenth at least.
	 */
	public static float strictMeleeStrengthFactor(double distance, double fullStrengthRange, double reachScale) {
		if (distance <= fullStrengthRange) {
			return 1F;
		}
		return (float) Math.max(1 - 0.5D * (distance - fullStrengthRange) / reachScale, 0.1D);
	}

	public static double getKnockedOutToothSpeed(double strength) {
		return Math.max(ordinaryPower(strength), 2.0D) * 0.05D;
	}

	// * 8.5618
	public static float projectileVelocityScaling(double strength, float velocity) {
		strength = ordinaryPower(strength);
		if (strength > 8) {
			float multiplier = ((float) strength - 8) / 12f + 1;
			velocity *= multiplier;
		}
		return velocity;
	}
	
	/**
	 * 1.16 StandEntity.getProjectileInaccuracy, which every Stand shot took (shootProjectile and its own calls): no spread
	 * from a precision of 8 times one more than the base up, a spread below it, a base of 0 included, and the most below
	 * a precision of 4. The precision is the Stand's own, its efficiency included ({@link StandEntity#getPrecision}).
	 */
	public static float standShotInaccuracy(double precision, float inaccuracyBase) {
		return Math.max((inaccuracyBase + 1) * 8 / Math.max((float) precision, 4) - 1, 0);
	}

	// the port's own curve, for the items a Stand throws or shoots (a port move)
	public static float projectileInaccuracyScaling(double precision, float inaccuracy) {
		// 8 - 1; 12 - 2/3; 16 - 1/3; 20 - 0
		float inaccuracyMultiplier = (float) Math.max((-precision / 12.0 + 5.0 / 3.0), 0);
		return inaccuracy * inaccuracyMultiplier;
	}

	public static double projectileFireRateScaling(StandEntity standEntity, StandPower standPower) {
		double baseSpeed = standPower != null && standPower.getPowerType() != null ? standPower.getPowerType().getStandStats().speed() : 0;
		return baseSpeed > 0 ? standEntity.getAttackSpeed() / baseSpeed : 1;
	}

//	public static double projectileFireRateScaling(StandEntity standEntity, StandPower standPower) {
//		return standEntity.getAttackSpeed() / standPower.getPowerType().getStandStats().speed();
//	}
	
	
	public static BlockMiningTier[] miningTiers = new BlockMiningTier[] {
			BlockMiningTier.EMPTY_ARMS, 
			new BlockMiningTier.VanillaTierWrapper(Tiers.WOOD), 
			new BlockMiningTier.VanillaTierWrapper(Tiers.STONE), 
			new BlockMiningTier.VanillaTierWrapper(Tiers.IRON), 
			new BlockMiningTier.VanillaTierWrapper(Tiers.DIAMOND), 
			new BlockMiningTier.VanillaTierWrapper(Tiers.NETHERITE),
			BlockMiningTier.ANY_BLOCK
	};
	
	@Nullable
	public static BlockMiningTier getStandHarvestLevel(double strength) {
		/* 2 - none
		 * 5 - wood
		 * 8 - stone
		 * 11 - iron
		 * 14 - diamond
		 * 17 - netherite
		 * 20 - netherite+
		 */
		int tier = (int) (ordinaryPower(strength) - 2) / 3;
		return miningTiers[Mth.clamp(tier, 0, miningTiers.length - 1)];
	}
	
	public static interface BlockMiningTier {
		boolean canMine(BlockState blockState);
		
		public static final BlockMiningTier EMPTY_ARMS = new BlockMiningTier.EmptyArms();
		public static final BlockMiningTier ANY_BLOCK = new BlockMiningTier.Any();
		
		public static class EmptyArms implements BlockMiningTier {
			@Override public boolean canMine(BlockState blockState) {
				return !blockState.requiresCorrectToolForDrops();
			}
		}
		
		public static record VanillaTierWrapper(Tier tier) implements BlockMiningTier {
			@Override public boolean canMine(BlockState blockState) {
				return !(blockState.requiresCorrectToolForDrops() && blockState.is(tier.getIncorrectBlocksForDrops()));
			}
		}
		
		public static class Any implements BlockMiningTier {
			@Override public boolean canMine(BlockState blockState) {
				return true;
			}
		}
	}
	
	public static float getBlockHardness(double strength, BlockState blockState, Level level, BlockPos blockPos) {
		return getBlockHardness(getStandHarvestLevel(strength), blockState, level, blockPos);
	}
	
	public static float getBlockHardness(@Nullable BlockMiningTier harvestTier, BlockState blockState, Level level, BlockPos blockPos) {
		float hardness = blockState.getDestroySpeed(level, blockPos);
		if (hardness < 0) {
			return -1;
		}
		
		if (harvestTier != null) {
			boolean canMineOnTier = harvestTier.canMine(blockState);
			
			if (canMineOnTier) {
				hardness *= 0.3f;
			}
		}
		
		return hardness;
	}
	
	public static float getBarrageBlockMiningEfficiency(double strength, double speed) {
		float multSpeed = getBarrageHitsPerSecond(speed) / 8F;
		float multStrength = getBlockMiningEfficiency(strength);
		return multStrength * multSpeed;
	}
	
	public static float getBlockMiningEfficiency(double strength) {
		strength = ordinaryPower(strength);
		return strength > 17 ? (float) (strength - 16.5) * 2 : 1;
	}
	
	public static double maxBreakableHardness(double strength) {
		return Math.exp(ordinaryPower(strength) / 4);
	}

	/** The index of the legacy (1.16) harvest tier a punch of this power reaches, before the clamp to the tier list. */
	public static int getLegacyHarvestTier(double strength) {
		return (int) ordinaryPower(strength) / 4;
	}

	public static boolean isBlockBreakable(double strength, BlockState blockState, Level level, BlockPos blockPos) {
		float hardness = blockState.getDestroySpeed(level, blockPos);
		if (hardness < 0) {
			return false;
		}
		BlockMiningTier harvestTier = getStandHarvestLevel(strength);
		return harvestTier.canMine(blockState) && hardness < maxBreakableHardness(strength);
	}

	public static boolean canGrabBlock(double strength, BlockState blockState, Level level, BlockPos blockPos) {
		float hardness = blockState.getDestroySpeed(level, blockPos);
		if (hardness < 0) {
			return false;
		}
		BlockMiningTier harvestTier = getStandHarvestLevel(strength);
		return harvestTier.canMine(blockState);
	}
	
}
