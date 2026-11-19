package rotp.core.impl.stands.boyiiman;

import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Boy II Man, whose user's moveset also holds the abilities he stole (BoyIIManTheft). */
public class BoyIIManStandType extends EntityStandType {

	public BoyIIManStandType(StandStats stats, MovesetBuilder moveset, ResourceLocation id,
			StandControlType standControlType, double effectiveRange, double rangeMax,
			boolean manualControl, boolean distanceStrengthDecay) {
		super(stats, moveset, id, standControlType, effectiveRange, rangeMax, manualControl, distanceStrengthDecay);
	}

	@Override
	public Moveset makeMoveset(Power<?> userPower) {
		Moveset moveset = super.makeMoveset(userPower);
		LivingEntity user = userPower != null ? userPower.getUser() : null;
		for (StolenRef ref : BoyIIManTheft.heldRefs(user)) {
			if (!moveset.abilities.containsKey(ref.name())) {
				Ability borrowed = BoyIIManTheft.borrow(ref, getId());
				if (borrowed != null) {
					moveset.abilities.put(ref.name(), borrowed);
				}
			}
		}
		return moveset;
	}
}
