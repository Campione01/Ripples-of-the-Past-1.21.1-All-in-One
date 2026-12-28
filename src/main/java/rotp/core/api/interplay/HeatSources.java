package rotp.core.api.interplay;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Relative attraction, not degrees. Zero leaves automatic targeting to the ordinary goals. */
final class HeatSources {
	private HeatSources() {}

	static int heatOf(Entity entity) {
		int charge = Interplay.chargeOf(entity, Element.FIRE).map(ElementCharge::strength).orElse(0);
		int heat = charge > 0 ? charge + 1 : 0;
		if (entity instanceof Blaze || entity instanceof MagmaCube || entity.getType().is(ElementTags.entity(Element.FIRE))) {
			heat = Math.max(heat, 3);
		}
		if (!entity.isOnFire() && heat == 0 && Interplay.elementsOf(entity).contains(Element.FIRE)) return 2;
		return entity.isOnFire() ? Math.max(heat, 1) : heat;
	}

	static int heatOf(BlockState state) {
		if (state.getFluidState().is(FluidTags.LAVA)) {
			return 4;
		}
		if (state.is(BlockTags.FIRE)) {
			return 3;
		}
		if (state.is(BlockTags.CAMPFIRES) || state.getBlock() instanceof AbstractFurnaceBlock) {
			return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) ? 2 : 0;
		}
		return 0;
	}
}
