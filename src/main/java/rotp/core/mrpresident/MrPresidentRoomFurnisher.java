package rotp.core.mrpresident;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/**
 * The rotp_mrpresident add-on's furniture of a player's room, placed once as the room is made, in the room's own
 * coordinates (the floor's air layer at y 5): a rug, a sofa, a television, a bed, a fridge with supplies and four lanterns.
 * Only air is filled, but for the rug's centrepiece.
 */
public final class MrPresidentRoomFurnisher {
	private MrPresidentRoomFurnisher() {}

	public static void furnish(ServerLevel level, BlockPos corner) {
		rug(level, corner);
		sofa(level, corner);
		tv(level, corner);
		bed(level, corner);
		fridge(level, corner);
		lights(level, corner);
	}

	private static void rug(ServerLevel level, BlockPos c) {
		for (int x = 5; x <= 9; x++) {
			for (int z = 7; z <= 10; z++) {
				place(level, c, x, 5, z, Blocks.RED_CARPET.defaultBlockState());
			}
		}
		set(level, c, 7, 5, 9, Blocks.ALLIUM.defaultBlockState());
	}

	private static void sofa(ServerLevel level, BlockPos c) {
		BlockState seat = Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
		for (int x = 6; x <= 8; x++) {
			place(level, c, x, 5, 12, seat);
		}
		place(level, c, 5, 5, 12, Blocks.MAGENTA_WOOL.defaultBlockState());
		place(level, c, 9, 5, 12, Blocks.MAGENTA_WOOL.defaultBlockState());
	}

	private static void tv(ServerLevel level, BlockPos c) {
		for (int x = 6; x <= 9; x++) {
			place(level, c, x, 5, 3, Blocks.SPRUCE_PLANKS.defaultBlockState());
			place(level, c, x, 6, 3, Blocks.SPRUCE_PLANKS.defaultBlockState());
			for (int y = 7; y <= 9; y++) {
				place(level, c, x, y, 3, Blocks.BLACK_CONCRETE.defaultBlockState());
			}
		}
		set(level, c, 7, 8, 3, Blocks.SEA_LANTERN.defaultBlockState());
		set(level, c, 8, 8, 3, Blocks.SEA_LANTERN.defaultBlockState());
	}

	private static void bed(ServerLevel level, BlockPos c) {
		BlockState bed = Blocks.YELLOW_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST);
		place(level, c, 4, 5, 6, bed.setValue(BedBlock.PART, BedPart.FOOT));
		place(level, c, 3, 5, 6, bed.setValue(BedBlock.PART, BedPart.HEAD));
	}

	private static void fridge(ServerLevel level, BlockPos c) {
		place(level, c, 12, 5, 11, Blocks.IRON_BLOCK.defaultBlockState());
		BlockPos barrelPos = c.offset(12, 6, 11);
		if (place(level, c, 12, 6, 11, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST))) {
			BlockEntity blockEntity = level.getBlockEntity(barrelPos);
			if (blockEntity instanceof Container container) {
				container.setItem(0, new ItemStack(Items.HONEY_BOTTLE, 8));
				container.setItem(1, new ItemStack(Items.MILK_BUCKET));
				container.setItem(2, PotionContents.createItemStack(Items.POTION, Potions.REGENERATION));
				container.setItem(3, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
				container.setItem(4, PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS));
			}
		}
	}

	private static void lights(ServerLevel level, BlockPos c) {
		BlockState lantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		place(level, c, 5, 10, 5, lantern);
		place(level, c, 10, 10, 10, lantern);
		place(level, c, 5, 10, 10, lantern);
		place(level, c, 10, 10, 5, lantern);
	}

	private static boolean place(ServerLevel level, BlockPos c, int x, int y, int z, BlockState state) {
		BlockPos pos = c.offset(x, y, z);
		return level.getBlockState(pos).isAir() && level.setBlock(pos, state, 2);
	}

	private static void set(ServerLevel level, BlockPos c, int x, int y, int z, BlockState state) {
		level.setBlock(c.offset(x, y, z), state, 2);
	}
}
