package rotp.core.client.creature;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** This client's player's squad (TrCreatureSquadPacket), by network id in the level it was sent in. */
public final class ClientCreatureSquad {
	private static final Set<Integer> MEMBERS = new HashSet<>();
	@Nullable private static Level sentIn;

	private ClientCreatureSquad() {}

	public static void set(int[] entityIds) {
		MEMBERS.clear();
		for (int id : entityIds) {
			MEMBERS.add(id);
		}
		sentIn = Minecraft.getInstance().level;
	}

	// network ids belong to one level: in another the squad shows nothing until the server sends it again
	private static boolean current() {
		Level level = Minecraft.getInstance().level;
		if (level == null || level != sentIn) {
			MEMBERS.clear();
			sentIn = null;
			return false;
		}
		return true;
	}

	public static boolean isEmpty() {
		return !current() || MEMBERS.isEmpty();
	}

	public static boolean contains(@Nullable Entity entity) {
		return entity != null && current() && MEMBERS.contains(entity.getId());
	}
}
