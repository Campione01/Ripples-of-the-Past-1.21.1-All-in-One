package rotp.core.mechanics.standdisc;

import java.util.Optional;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Result;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.ItemUtil;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 1.16 putOutStand: the user's Stand taken out onto a disc of exactly that Stand, which goes into his inventory or drops at
 * his feet. The Stand stays counted as taken and its progress stays with the user. The Stand Eject item and a player's own
 * eject from the Stand info page (PlayerStandEject) both eject here.
 */
public final class StandDiscEject {
	private StandDiscEject() {}

	public static Result eject(StandPower power, LivingEntity user, TransitionContext context) {
		Optional<StandInstance> current = power.getStandInstance().map(StandInstance::copy);
		if (current.isEmpty()) {
			return new Result(Status.NO_STAND, Optional.empty(), Optional.empty());
		}
		StandInstance exactStand = current.get();
		ItemStack disc = StandDiscItem.withStand(exactStand);
		Result result = StandPowerTransitions.extract(power, exactStand.getStandId(), context);
		if (result.applied()) {
			StandDiscItem.markPutOut(user, disc);
			give(user, disc);
		}
		return result;
	}

	// Inventory.add takes an item into a full Creative inventory and destroys it: the disc drops instead
	private static void give(LivingEntity user, ItemStack disc) {
		if (user instanceof Player player && player.hasInfiniteMaterials() && player.getInventory().getFreeSlot() < 0) {
			user.level().addFreshEntity(ItemUtil.dropAt(user, disc));
		}
		else {
			ItemUtil.giveItemTo(user, disc, true);
		}
	}
}
