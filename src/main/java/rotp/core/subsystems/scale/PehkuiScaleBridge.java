package rotp.core.subsystems.scale;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleTypes;

/** Keep references to optional Pehkui classes off the core's load path. */
public final class PehkuiScaleBridge {
	private PehkuiScaleBridge() {}

	private static final boolean LOADED = ModList.get().isLoaded("pehkui");

	public static float baseScale(LivingEntity entity) {
		return LOADED ? Pehkui.base(entity) : 1;
	}

	static float health(LivingEntity entity) {
		return LOADED ? Pehkui.health(entity) : 1;
	}

	static float mining(LivingEntity entity) {
		return LOADED ? Pehkui.mining(entity) : 1;
	}

	static float knockback(LivingEntity entity) {
		return LOADED ? Pehkui.knockback(entity) : 1;
	}

	static float attack(LivingEntity entity) {
		return LOADED ? Pehkui.attack(entity) : 1;
	}

	static float defense(LivingEntity entity) {
		return LOADED ? Pehkui.defense(entity) : 1;
	}

	public static boolean step(LivingEntity entity, float maxStep) {
		return LOADED && Pehkui.step(entity, maxStep);
	}

	private static final class Pehkui {
		static float base(LivingEntity entity) {
			return ScaleTypes.BASE.getScaleData(entity).getScale();
		}

		static float attack(LivingEntity entity) {
			return ScaleTypes.ATTACK.getScaleData(entity).getScale();
		}

		static float defense(LivingEntity entity) {
			return ScaleTypes.DEFENSE.getScaleData(entity).getScale();
		}

		static float health(LivingEntity entity) {
			return ScaleTypes.HEALTH.getScaleData(entity).getScale();
		}

		static float mining(LivingEntity entity) {
			return ScaleTypes.MINING_SPEED.getScaleData(entity).getScale();
		}

		static float knockback(LivingEntity entity) {
			return ScaleTypes.KNOCKBACK.getScaleData(entity).getScale();
		}

		static boolean step(LivingEntity user, float maxStep) {
			ScaleData data = ScaleTypes.BASE.getScaleData(user);
			float value = data.getBaseScale();
			if (value == 1) return false;
			float next = BodyScaleMath.towardOne(value, maxStep);
			if (next == value) return false;
			data.setScale(next);
			return data.getBaseScale() != value;
		}
	}
}
