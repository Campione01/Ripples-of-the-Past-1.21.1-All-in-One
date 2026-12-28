package rotp.core.subsystems.scale;

import java.lang.reflect.Method;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.core.core.JojoMod;

/** The server owns the two persistent keys. The optional client's queries read its synced child state. */
public final class MaidMarriageStageDetector {
	private MaidMarriageStageDetector() {}

	public static int stage(LivingEntity entity) {
		if (entity.level().isClientSide() && ModList.get().isLoaded("maidmarriage")
				&& Synced.MAID != null && Synced.MAID.isInstance(entity)) {
			try {
				if (Boolean.TRUE.equals(Synced.ACTIVE.invoke(null, entity))) {
					return index(((Enum<?>) Synced.STAGE.invoke(null, entity)).name());
				}
				return -1;
			}
			catch (ReflectiveOperationException ex) {
				throw new IllegalStateException("Cannot read the synced maid growth stage", ex);
			}
		}
		CompoundTag data = entity.getPersistentData();
		return data.getBoolean("maidmarriage_child_active")
				? index(data.getString("maidmarriage_child_growth_stage")) : -1;
	}

	public static int index(String stage) {
		return switch (stage) {
		case "JUVENILE" -> 1;
		case "CHILD", "MIDDLE" -> 2;
		case "ADULT" -> -1;
		default -> 0; // MaidChildEntity.GrowthStage.byName defaults a new child to INFANT.
		};
	}

	private static final class Synced {
		static final Class<?> MAID;
		static final Method ACTIVE;
		static final Method STAGE;
		static {
			Class<?> maid = null;
			Method active = null;
			Method stage = null;
			try {
				Class<?> entity = Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
				Class<?> state = Class.forName("com.example.maidmarriage.entity.MaidChildEntity");
				active = state.getMethod("shouldStayChild", entity);
				stage = state.getMethod("resolveGrowthStage", entity);
				maid = entity;
			}
			catch (ReflectiveOperationException ex) {
				JojoMod.LOGGER.warn("Maid growth queries unavailable", ex);
			}
			MAID = maid;
			ACTIVE = active;
			STAGE = stage;
		}
	}
}
