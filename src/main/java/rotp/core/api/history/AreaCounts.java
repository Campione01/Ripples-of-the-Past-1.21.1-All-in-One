package rotp.core.api.history;

import java.util.Map;

import net.minecraft.world.entity.EntityType;

/**
 * What an area write would change or has changed, in numbers.
 *
 * @param blocksChanged     cells that get another block
 * @param blocksTakenAway   of those, cells with a block in them now that will hold none
 * @param blocksLeft        cells that differ and stay as they are now all the same
 * @param containersLeft    of those, the ones that stay because there is something in them
 * @param blocksUnknown     cells whose block belongs to a mod that is no longer there; they stay as they are now
 * @param creaturesReturned creatures and things that come back, by type
 * @param creaturesLeft     creatures and things that are gone and do not come back all the same: something else hangs
 *                          where they hung, nothing can be made of them any more, or the game or a mod with a say in it
 *                          does not take them. The last of these shows only when the place is written
 */
public record AreaCounts(int blocksChanged, int blocksTakenAway, int blocksLeft, int containersLeft, int blocksUnknown,
		Map<EntityType<?>, Integer> creaturesReturned, int creaturesLeft) {
	public static final AreaCounts NONE = new AreaCounts(0, 0, 0, 0, 0, Map.of(), 0);

	public AreaCounts {
		creaturesReturned = Map.copyOf(creaturesReturned);
	}

	public int creatures() {
		return creaturesReturned.values().stream().mapToInt(Integer::intValue).sum();
	}
}
