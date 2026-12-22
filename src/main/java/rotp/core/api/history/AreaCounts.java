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
 */
public record AreaCounts(int blocksChanged, int blocksTakenAway, int blocksLeft, int containersLeft, int blocksUnknown,
		Map<EntityType<?>, Integer> creaturesReturned) {
	public static final AreaCounts NONE = new AreaCounts(0, 0, 0, 0, 0, Map.of());

	public AreaCounts {
		creaturesReturned = Map.copyOf(creaturesReturned);
	}

	public int creatures() {
		return creaturesReturned.values().stream().mapToInt(Integer::intValue).sum();
	}
}
