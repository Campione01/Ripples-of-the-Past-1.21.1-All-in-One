package rotp.core.api.stand;

import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * The growth a Stand user keeps for each Stand (exp, Resolve levels, skills, ability training, defeated characters and
 * Stands), stored on his own Stand power by Stand id whether or not that Stand is on him now. RotpAddonApi
 * #FEATURE_STAND_PROGRESSION_V1.
 */
public final class StandProgression {
	private StandProgression() {}

	/**
	 * A copy of what the power keeps for this Stand, as it saves it; empty when it keeps nothing. Reading never creates or
	 * changes an entry, and the copy is the caller's to change.
	 */
	public static Optional<CompoundTag> peek(StandPower power, @Nullable ResourceLocation standId) {
		return Objects.requireNonNull(power, "power").peekTypeDataNbt(standId);
	}

	/**
	 * Server: raises what the target keeps for this Stand to the source's (a {@link #peek} of another power) and never lowers
	 * it. Exp is weighed as what each earned in all, the exp left plus the cost of its unlocked skills: the skills are
	 * joined, the target's total becomes the higher of the two (at least what the joined skills cost), and its exp left is
	 * that total less the joined skills' cost. The Resolve level, the highest Resolve level and each ability's training
	 * take the higher value; defeated characters and Stands are joined; the time stop's day flags stay the target's. With
	 * nothing kept yet the target starts from the source. Only the target changes. When the Stand is the target's current
	 * one, its stats, Resolve unlocks and clients follow at once.
	 *
	 * @return whether anything changed; false on a client or for a Stand that is not registered
	 */
	public static boolean raiseTo(StandPower target, ResourceLocation standId, CompoundTag source) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(standId, "standId");
		Objects.requireNonNull(source, "source");
		LivingEntity user = target.getUser();
		StandType type = StandType.fromId(standId);
		if (user == null || user.level().isClientSide() || type == null) {
			return false;
		}
		StandTypePersistentData from = type.newDataInstance();
		from.deserializeNBT(user.registryAccess(), source.copy());
		StandTypePersistentData data = (StandTypePersistentData) target.getPowerTypeData(type);
		int levelBefore = data.getResolveLevel();
		if (!data.raiseTo(from)) {
			return false;
		}
		if (target.getPowerType() == type) {
			target.onCurrentProgressionRaised(data.getResolveLevel() > levelBefore);
		}
		return true;
	}
}
