package rotp.core.subsystems.history.area;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

import rotp.core.api.stand.StandProofItems;
import rotp.core.subsystems.history.image.Sampler;

import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

/** What a write has to know about a block state, looked up once for each state of a plan. */
final class StateTraits {
	/**
	 * @param untouchable the history service never writes it or over it
	 * @param poi         villagers and others look for it by its place
	 * @param part        it stands in two cells and breaks without the other one
	 * @param atRest      the same block with nobody using it: a bed nobody sleeps in, a barrel nobody looks into. A
	 *                    place is remembered like this, for whoever used it then does not come back to let go of it
	 */
	record Traits(boolean untouchable, boolean poi, boolean part, BlockState atRest) {}

	private final Reference2ObjectOpenHashMap<BlockState, Traits> known = new Reference2ObjectOpenHashMap<>();

	Traits of(BlockState state) {
		Traits traits = known.get(state);
		if (traits == null) {
			traits = new Traits(state.is(Sampler.EXEMPT_BLOCKS)
					|| StandProofItems.isProtected(new ItemStack(state.getBlock().asItem())),
					PoiTypes.hasPoi(state), AreaHalves.isPart(state), atRest(state));
			known.put(state, traits);
		}
		return traits;
	}

	private static BlockState atRest(BlockState state) {
		if (state.getBlock() instanceof BedBlock) {
			return state.setValue(BedBlock.OCCUPIED, false);
		}
		return state.getBlock() instanceof BarrelBlock ? state.setValue(BarrelBlock.OPEN, false) : state;
	}
}
