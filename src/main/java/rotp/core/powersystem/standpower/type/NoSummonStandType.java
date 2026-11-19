package rotp.core.powersystem.standpower.type;

import javax.annotation.Nullable;

import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.datapack.StandTypeClass;
import rotp.core.powersystem.standpower.entity.StandControlType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public class NoSummonStandType extends StandType {
	static {
		StandTypeClass.registerStandClass(NoSummonStandType.class, "nosummon", NoSummonStandType::new);
	}

	public NoSummonStandType(StandStats stats, MovesetBuilder moveset, ResourceLocation id) {
		super(stats, moveset, id);
		nonEntityStandControlPolicy(
				StandControlType.PHENOMENON,
				false,
				false);
	}

	@Override
	public boolean summon(LivingEntity user, StandPower standPower) {
		return false;
	}

	@Override
	public void unsummon(LivingEntity user, StandPower standPower) {}

	@Override
	public void forceUnsummon(LivingEntity user, StandPower standPower) {}

	/**
	 * The client's Stand HUD toggle after its user pressed the summon key. A Stand that never comes out shows its skill bar
	 * only in the toggled Stand HUD, so for it the key opens and closes that, as the Stand HUD key does.
	 */
	@Nullable
	public static PowerClass<?> hudToggleAfterSummonKey(@Nullable StandPower standPower, @Nullable PowerClass<?> toggle) {
		if (standPower != null && standPower.hasPower() && standPower.getPowerType() instanceof NoSummonStandType) {
			return toggle != PowerClass.STAND ? PowerClass.STAND : null;
		}
		if (standPower != null && standPower.hasPower() && !standPower.isSummoned()) {
			return null;
		}
		return toggle;
	}
}
