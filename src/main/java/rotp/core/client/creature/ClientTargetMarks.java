package rotp.core.client.creature;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/**
 * The beings the server marked for this client's player alone (TrTargetMarksPacket: Scout's spotted foes), by network id
 * in the level they were marked in, with their colour and the game time their mark ends; the creature outline pass
 * draws them.
 */
public final class ClientTargetMarks {
	private record Mark(int rgb, long until) {}

	private static final Map<Integer, Mark> MARKS = new LinkedHashMap<>();
	@Nullable private static Level markedIn;

	private ClientTargetMarks() {}

	public static void add(int[] entityIds, int ticks, int rgb) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		// network ids belong to one level
		if (markedIn != minecraft.level) {
			MARKS.clear();
			markedIn = minecraft.level;
		}
		long until = minecraft.level.getGameTime() + ticks;
		for (int id : entityIds) {
			MARKS.put(id, new Mark(rgb, until));
		}
	}

	public static boolean any() {
		return !MARKS.isEmpty();
	}

	/** Gives each marked being this client has, with its colour; drops the marks that ended or lost their being. */
	public static void forEach(Minecraft minecraft, ObjIntConsumer<Entity> marked) {
		if (minecraft.level == null || markedIn != minecraft.level) {
			clear();
			return;
		}
		long now = minecraft.level.getGameTime();
		for (Iterator<Map.Entry<Integer, Mark>> marks = MARKS.entrySet().iterator(); marks.hasNext(); ) {
			Map.Entry<Integer, Mark> mark = marks.next();
			Entity entity = minecraft.level.getEntity(mark.getKey());
			if (now >= mark.getValue().until() || entity == null || entity.isRemoved()) {
				marks.remove();
				continue;
			}
			marked.accept(entity, mark.getValue().rgb());
		}
	}

	static void unload(LevelAccessor level) {
		if (markedIn == level) clear();
	}

	public static void clear() {
		MARKS.clear();
		markedIn = null;
	}
}
