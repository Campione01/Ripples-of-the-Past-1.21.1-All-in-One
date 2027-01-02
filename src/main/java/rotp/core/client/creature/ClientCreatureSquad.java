package rotp.core.client.creature;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** This client's player's squad (TrCreatureSquadPacket), by network id in the level it was sent in. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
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

	@SubscribeEvent
	static void onLevelUnload(LevelEvent.Unload event) {
		if (sentIn == event.getLevel()) sentIn = null;
		ClientTargetMarks.unload(event.getLevel());
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		MEMBERS.clear();
		sentIn = null;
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
