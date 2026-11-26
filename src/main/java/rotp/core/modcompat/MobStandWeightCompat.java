package rotp.core.modcompat;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.type.StandType;

/** Optional use of the mob pool's current weights, including its configuration overrides. */
public final class MobStandWeightCompat {
	private MobStandWeightCompat() {}

	private static final class Lookup {
		@Nullable static final Method WEIGHT = find();
		static boolean warned;

		@Nullable
		private static Method find() {
			if (!ModInteractionUtil.isModLoaded("rotp_mwp")) return null;
			try {
				return Class.forName("rotp.addons.stand_bearing_creatures.util.MobPowerUtil")
						.getMethod("randomStandWeight", StandType.class);
			}
			catch (ReflectiveOperationException | LinkageError error) {
				JojoMod.getLogger().warn("Could not resolve the mob Stand pool's weight API. Using core weights for gene lifeforms.", error);
				return null;
			}
		}
	}

	public static double weight(StandType stand) {
		if (Lookup.WEIGHT != null) {
			try { return ((Number) Lookup.WEIGHT.invoke(null, stand)).doubleValue(); }
			catch (ReflectiveOperationException | LinkageError error) {
				if (!Lookup.warned) {
					Lookup.warned = true;
					JojoMod.getLogger().warn("Could not read a mob Stand weight for gene lifeforms. Using the core weight.", error);
				}
			}
		}
		return stand.getStandStats().getRandomWeight() * 5.0;
	}
}
