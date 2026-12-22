package server.ghostship;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.world.entity.player.Player;

public final class BoardingAccess {
	public final Set<Player> aboard = new HashSet<>();

	public boolean permits(ShipEntity ship, Player player) { return aboard.contains(player); }
}
