package rotp.core.subsystems.entity_puppetcontrol;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The body of a player who steers their Stand from afar ({@link StandEntity#isManuallyControlled()}): it looks straight ahead,
 * the head and the body in the yaw its player looked in as they took the Stand over, until they come back into it (the owner,
 * 2026-12-31). Every side does it for itself: the server, the player's own client, which sends that look on, and those of
 * the others, who reckon the body's yaw themselves and know from the Stand that it is steered.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SteeringUserBody {
	/** From any look into the level one within four ticks. */
	private static final float TURN_DEGREES_PER_TICK = 22.5F;

	private SteeringUserBody() {}

	// last, after whatever else turned the body in this tick
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onPlayerTick(PlayerTickEvent.Post event) {
		Player player = event.getEntity();
		if (steersTheirStand(player) && !isHeldBySomebody(player)) {
			level(player, TURN_DEGREES_PER_TICK);
		}
	}

	/** The player comes back into the body: their view goes on from the level look, however short they were away. Client side. */
	public static void comeBack(Player player) {
		if (!isHeldBySomebody(player)) {
			level(player, 180.0F);
			player.xRotO = player.getXRot();
		}
	}

	/** Whether a Stand of the player, in whichever slot, is steered from afar. Both sides. */
	public static boolean steersTheirStand(Player player) {
		if (EntityComponentController.getControlTarget(player) instanceof StandEntity steered) {
			if (steered.getUser() == player && !steered.isRemoved() && steered.isManuallyControlled()) {
				return true;
			}
		}
		StandEntity stand = StandUtil.getSummonedStand(player);
		return stand != null && stand.isManuallyControlled();
	}

	// whose hands hold the body, or who steers it, says how it is turned
	private static boolean isHeldBySomebody(Player player) {
		return LivingComponentGrab.getEntityGrabbing(player) != null || EntityComponentController.getCurrentController(player) != null;
	}

	private static void level(Player player, float atMostDegrees) {
		player.setXRot(Mth.approach(player.getXRot(), 0.0F, atMostDegrees));
		// a vehicle turns whom it carries by its own rules
		if (!player.isPassenger()) {
			player.setYBodyRot(Mth.approachDegrees(player.yBodyRot, player.getYHeadRot(), atMostDegrees));
		}
	}
}
