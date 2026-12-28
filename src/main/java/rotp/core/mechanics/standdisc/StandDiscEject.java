package rotp.core.mechanics.standdisc;

import java.util.Optional;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Result;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;
import rotp.core.util.functions.ItemUtil;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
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
		Player holder = switch (user) {
			case Player player -> player;
			case EntityAsPlayerWrapper wrapper -> wrapper.asPlayer();
			default -> null;
		};
		if (user.level().isClientSide() || holder != null && holder.getInventory().getFreeSlot() >= 0) {
			Result result = StandPowerTransitions.extract(power, exactStand.getStandId(), context);
			if (result.applied()) {
				StandDiscItem.markPutOut(user, disc);
				ItemUtil.giveItemTo(user, disc, true);
			}
			return result;
		}
		// No room (a full Creative inventory would destroy the disc): it drops, and a mod may refuse the item entity, so the
		// disc is in the world before the Stand leaves.
		StandDiscItem.markPutOut(user, disc);
		ItemEntity dropped = ItemUtil.dropAt(user, disc);
		if (!user.level().addFreshEntity(dropped)) {
			StandDiscItem.takePutOut(user, disc);
			return new Result(Status.VETOED, Optional.empty(), Optional.empty());
		}
		Result result = StandPowerTransitions.extract(power, exactStand.getStandId(), context);
		if (!result.applied()) {
			dropped.discard();
			StandDiscItem.takePutOut(user, dropped.getItem());
		}
		return result;
	}
}
