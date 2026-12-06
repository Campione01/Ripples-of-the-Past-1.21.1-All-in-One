package rotp.core.subsystems.timestop;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;

import net.minecraft.server.level.ServerPlayer;

/**
 * A Stand a stop leaves moving (an add-on's movement authorizer or world-state exemption lets it) while the stop holds
 * its user: the user stands still and acts through it.
 */
public final class TimeStopStands {
	private TimeStopStands() {}

	/** Whether the stops of the Stand's level leave it moving; on the client, the stops that level was told of. */
	public static boolean moves(StandEntity stand) {
		return !stand.isRemoved()
				&& (stand.level().isClientSide()
						? !TimeStopState.shouldFreezeClientEntity(stand) : !TimeStopState.shouldFreezeOnServer(stand));
	}

	/** Whether the player controls his own Stand and it moves: through it he sees the stopped world. */
	public static boolean isControlledAndMoving(ServerPlayer player) {
		return EntityComponentController.getControlTarget(player) instanceof StandEntity stand
				&& stand.getUser() == player && stand.isAlive() && moves(stand);
	}
}
