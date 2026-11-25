package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;

/**
 * What a Stand that gives life may make of the kinds its user has recorded (Gold Experience's Create Lifeform, its tooth
 * lifeform, and add-on abilities that make lifeforms through them): caps on a kind's width, height, health and attack.
 * Gold Experience's grow with its Resolve (the owner: 「初始更嚴格小型線，隨覺悟進化逐步解鎖中小型到中型線，但大型線仍然維持封鎖，
 * 到黃鎮升級後完全解鎖」): the small line at its first level, the medium line at its last, the share of the way between
 * at each level; the numbers are on its Stands page. A Stand with no caps registered makes every recorded kind
 * (Requiem's, as before caps).
 */
public record LifeformCaps(double maxWidth, double maxHeight, double maxHealth, double maxAttack) {
	public static final LifeformCaps UNLIMITED = new LifeformCaps(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
			Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
	/** A kind this close over a cap still fits it (hitboxes are floats). */
	private static final double EPSILON = 1.0E-4D;
	private static final Map<ResourceLocation, Function<StandPower, LifeformCaps>> BY_STAND = new ConcurrentHashMap<>();

	static {
		register(JojoMod.resLoc("gold_experience"), LifeformCaps::goldExperience);
	}

	public enum Cap {
		WIDTH, HEIGHT, HEALTH, ATTACK
	}

	/** A kind over a cap: which, its value, the cap. */
	public record Excess(Cap cap, double value, double limit) {}

	/** The caps of this Stand's users, in place of none (an add-on's Stand: its constructor). */
	public static void register(ResourceLocation standId, Function<StandPower, LifeformCaps> caps) {
		BY_STAND.put(Objects.requireNonNull(standId, "standId"), Objects.requireNonNull(caps, "caps"));
	}

	/** The caps for this user's Stand: those registered for it, none for any other. */
	public static LifeformCaps of(@Nullable StandPower power) {
		ResourceLocation standId = power != null && power.getPowerType() != null ? power.getPowerType().getId() : null;
		Function<StandPower, LifeformCaps> caps = standId != null ? BY_STAND.get(standId) : null;
		return caps != null ? caps.apply(power) : UNLIMITED;
	}

	/** Gold Experience's caps at the power's Resolve level. */
	public static LifeformCaps goldExperience(@Nullable StandPower power) {
		int max = power != null ? power.getMaxResolveLevel() : 0;
		double share = max > 0 ? Mth.clamp(power.getResolveLevel() / (double) max, 0.0D, 1.0D) : 0.0D;
		return new LifeformCaps(
				Mth.lerp(share, StandSpecials.GE_LIFEFORM_SMALL_WIDTH.get(power), StandSpecials.GE_LIFEFORM_FULL_WIDTH.get(power)),
				Mth.lerp(share, StandSpecials.GE_LIFEFORM_SMALL_HEIGHT.get(power), StandSpecials.GE_LIFEFORM_FULL_HEIGHT.get(power)),
				Mth.lerp(share, StandSpecials.GE_LIFEFORM_SMALL_HEALTH.get(power), StandSpecials.GE_LIFEFORM_FULL_HEALTH.get(power)),
				Mth.lerp(share, StandSpecials.GE_LIFEFORM_SMALL_ATTACK.get(power), StandSpecials.GE_LIFEFORM_FULL_ATTACK.get(power)));
	}

	public boolean isUnlimited() {
		return this.equals(UNLIMITED);
	}

	/** The first cap the kind is over, or null when it fits all. */
	@Nullable
	public Excess excess(Mob kind) {
		double width = kind.getBbWidth();
		if (width > maxWidth + EPSILON) {
			return new Excess(Cap.WIDTH, width, maxWidth);
		}
		double height = kind.getBbHeight();
		if (height > maxHeight + EPSILON) {
			return new Excess(Cap.HEIGHT, height, maxHeight);
		}
		double health = kind.getMaxHealth();
		if (health > maxHealth + EPSILON) {
			return new Excess(Cap.HEALTH, health, maxHealth);
		}
		double attack = GoldExperienceLifeforms.getAttackStrength(kind);
		if (attack > maxAttack + EPSILON) {
			return new Excess(Cap.ATTACK, attack, maxAttack);
		}
		return null;
	}
}
