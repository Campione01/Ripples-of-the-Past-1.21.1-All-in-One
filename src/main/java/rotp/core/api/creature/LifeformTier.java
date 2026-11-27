package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.effect.UserStandEffects;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * How a Stand that gives life keeps the lifeforms it makes while they count (the owner: Requiem is better in kind and
 * in numbers), read from the creator's Stand at the moment it matters:
 *
 * @param pointCap           how many lifeform points its user can hold
 * @param leash              how far from him one may go in its dimension before it turns back ({@link #NO_LEASH})
 * @param tieStaminaFactor   the stamina one costs him each tick, as a share of Gold Experience's
 * @param creationTimeFactor the time one takes to form, as a share of Gold Experience's
 * @param birthHealthFactor  its maximum health at birth, as a multiple of its kind's
 * @param defenceRadius      how far it defends him without orders, in blocks (its bond's {@link Bond#defenceRadius})
 * @param effectBoost        added to the strength of its Venom's poison and its Frenzy's strength
 * @param effectTimeFactor   its Venom's poison time, as a multiple of Gold Experience's
 * @param orderTimeFactor    the time its automatic and birth orders may last, as a multiple of Gold Experience's
 * @param createsHumanoids   whether the Stand can create humanoid kinds
 */
public record LifeformTier(int pointCap, double leash, float tieStaminaFactor, float creationTimeFactor,
		float birthHealthFactor, double defenceRadius, int effectBoost, float effectTimeFactor, float orderTimeFactor,
		boolean createsHumanoids) {
	public static final double NO_LEASH = Double.POSITIVE_INFINITY;
	public static final int MAX_POINT_CAP = 256;
	public static final double MAX_DEFENCE_RADIUS = 64.0D;
	/** Gold Experience's, and any Stand's without a tier of its own. */
	public static final LifeformTier GOLD_EXPERIENCE = new LifeformTier(4, 128.0, 1.0F, 1.0F, 1.0F,
			Bond.DEFAULT_DEFENCE_RADIUS, 0, 1.0F, 1.0F, false);

	private static final Map<ResourceLocation, Function<StandPower, LifeformTier>> TIERS = new ConcurrentHashMap<>();

	public LifeformTier {
		if (pointCap < 1 || pointCap > MAX_POINT_CAP || !(leash > 0.0D) || !finiteAtLeast(tieStaminaFactor, 0.0F)
				|| !finiteAtLeast(creationTimeFactor, 0.01F) || !finiteAtLeast(birthHealthFactor, 0.1F)
				|| !(defenceRadius >= 0.0D && defenceRadius <= MAX_DEFENCE_RADIUS) || effectBoost < 0 || effectBoost > 4
				|| !finiteAtLeast(effectTimeFactor, 0.01F) || !finiteAtLeast(orderTimeFactor, 0.01F)) {
			throw new IllegalArgumentException("Bad lifeform tier: " + pointCap + ", " + leash + ", " + tieStaminaFactor
					+ ", " + creationTimeFactor + ", " + birthHealthFactor + ", " + defenceRadius + ", " + effectBoost + ", "
					+ effectTimeFactor + ", " + orderTimeFactor);
		}
	}

	public LifeformTier(int pointCap, double leash, float tieStaminaFactor, float creationTimeFactor,
			float birthHealthFactor, double defenceRadius, int effectBoost, float effectTimeFactor, float orderTimeFactor) {
		this(pointCap, leash, tieStaminaFactor, creationTimeFactor, birthHealthFactor, defenceRadius, effectBoost,
				effectTimeFactor, orderTimeFactor, false);
	}

	/** @deprecated Use {@link #pointCap()} for the tier's lifeform point budget. */
	@Deprecated
	public int maxCounted() {
		return pointCap();
	}

	private static boolean finiteAtLeast(float value, float min) {
		return Float.isFinite(value) && value >= min && value <= 100.0F;
	}

	/** Both sides, in the mod constructor: this Stand's users' lifeforms (an add-on's Requiem). */
	public static void register(ResourceLocation standId, Function<StandPower, LifeformTier> tier) {
		TIERS.put(Objects.requireNonNull(standId, "standId"), Objects.requireNonNull(tier, "tier"));
	}

	public static void forget(ResourceLocation standId) {
		TIERS.remove(standId);
	}

	/** The tier of this creator's Stand now: its own, else Gold Experience's. */
	public static LifeformTier of(@Nullable StandPower creator) {
		if (creator != null && creator.hasPower() && creator.getPowerType() != null) {
			Function<StandPower, LifeformTier> tier = TIERS.get(creator.getPowerType().getId());
			LifeformTier found = tier != null ? tier.apply(creator) : null;
			if (found != null) {
				return found;
			}
		}
		return goldExperience(creator);
	}

	private static LifeformTier goldExperience(@Nullable StandPower power) {
		int max = power != null ? power.getMaxResolveLevel() : 0;
		double share = max > 0 ? Mth.clamp(power.getResolveLevel() / (double) max, 0.0, 1.0) : 0.0;
		int points = (int) Math.round(Mth.lerp(share, StandSpecials.GE_LIFEFORM_POINTS_FIRST.getInt(power),
				StandSpecials.GE_LIFEFORM_POINTS_FULL.getInt(power)));
		return new LifeformTier(points, 128.0, 1.0F, 1.0F, 1.0F, Bond.DEFAULT_DEFENCE_RADIUS, 0, 1.0F, 1.0F, false);
	}

	/** The tier of the creator of this lifeform while it counts, else Gold Experience's. */
	public static LifeformTier ofLifeform(Entity entity) {
		if (!(entity instanceof LivingEntity lifeform)) {
			return GOLD_EXPERIENCE;
		}
		long now = lifeform.level().getGameTime();
		return of(UserStandEffects.getEffectsTargetedBy(lifeform, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
				.filter(record -> record instanceof GECreatedLifeformEffect counted && !counted.isStopped()
						&& counted.countsTowardLimit(now))
				.map(record -> ((GECreatedLifeformEffect) record).getUserPower())
				.findFirst().orElse(null));
	}
}
