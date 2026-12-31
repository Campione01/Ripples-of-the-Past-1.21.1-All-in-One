package rotp.core.impl.powers.hamon.sunburst;

import javax.annotation.Nullable;

import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.world.entity.LivingEntity;

/**
 * The bodies Hamon burns from within when they use it themselves, in order of hardiness, and what it costs them.
 * All losses are shares of the maximum health.
 */
public enum SunburstBody {
	ZOMBIE(20, 0.60F, 0.15F, 0.20F, 0.25F),
	VAMPIRE(40, 0.50F, 0.10F, 0.13F, 0.16F),
	PILLAR_MAN(60, 0.40F, 0.06F, 0.08F, 0.10F);

	/** The loss while breathing grows a little faster towards the end. */
	private static final double BREATH_LOSS_CURVE = 1.25D;

	private final int breathTicks;
	private final float fullBreathLoss;
	private final float lightLoss;
	private final float middleLoss;
	private final float heavyLoss;

	SunburstBody(int breathTicks, float fullBreathLoss, float lightLoss, float middleLoss, float heavyLoss) {
		this.breathTicks = breathTicks;
		this.fullBreathLoss = fullBreathLoss;
		this.lightLoss = lightLoss;
		this.middleLoss = middleLoss;
		this.heavyLoss = heavyLoss;
	}

	/** So many ticks of breathing Hamon, begun whole, burst the body. */
	public int breathTicks() {
		return breathTicks;
	}

	/** The share of the maximum health lost by breathing from whole up to the given openness (0 to 1). */
	public float breathLoss(float openness) {
		return fullBreathLoss * (float) Math.pow(openness, BREATH_LOSS_CURVE);
	}

	/** The share of the maximum health one move of that weight costs. */
	public float moveLoss(Weight weight) {
		return switch (weight) {
			case LIGHT -> lightLoss;
			case MIDDLE -> middleLoss;
			case HEAVY -> heavyLoss;
		};
	}

	/** Between a light and a heavy move, by how much of its charge went into it (0 to 1). */
	public float chargedMoveLoss(float charge) {
		return lightLoss + (heavyLoss - lightLoss) * Math.clamp(charge, 0.0F, 1.0F);
	}

	/**
	 * The hardiest of the entity's bodies that its own Hamon burns; null for none, and for one whose weakness to Hamon has
	 * been taken away. The one place that asks this.
	 */
	@Nullable
	public static SunburstBody of(@Nullable LivingEntity entity) {
		if (entity == null || CoreWeaknesses.isRemoved(entity, CoreWeaknesses.HAMON)) {
			return null;
		}
		if (PlayerPower.getPowerData(entity, ModPlayerPowers.PILLAR_MAN).isPresent()) {
			return PILLAR_MAN;
		}
		if (PlayerPower.getPowerData(entity, ModPlayerPowers.VAMPIRISM).isPresent()) {
			return VAMPIRE;
		}
		return PlayerPower.getPowerData(entity, ModPlayerPowers.ZOMBIE).isPresent() ? ZOMBIE : null;
	}
}
