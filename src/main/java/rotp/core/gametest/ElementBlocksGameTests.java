package rotp.core.gametest;

import java.util.List;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementBlocks;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility.BlockToFix;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.impl.stands.crazydiamond.brokenblocks.PrevBlockInfo;
import rotp.core.init.ModGamerules;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ElementBlocksGameTests {
	private ElementBlocksGameTests() {}

	@GameTest(template = "empty", batch = "interplay_blocks")
	public static void elementContactsRespectRulesAndRestoreExactStates(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
		LivingEntity actor = EntityType.PIG.create(level);
		level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
		BlockState campfire = Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false);
		BlockState candle = Blocks.RED_CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3);
		BlockState fire = Blocks.FIRE.defaultBlockState();
		BlockState water = Blocks.WATER.defaultBlockState();
		BlockState air = Blocks.AIR.defaultBlockState();
		try {
			check(helper, pos, actor, Element.FIRE, campfire, campfire.setValue(BlockStateProperties.LIT, true));
			check(helper, pos, actor, Element.FIRE, candle, candle.setValue(BlockStateProperties.LIT, true));
			check(helper, pos, actor, Element.FIRE, Blocks.ICE.defaultBlockState(), water);
			check(helper, pos, actor, Element.FIRE, Blocks.SNOW.defaultBlockState(), air);
			check(helper, pos, actor, Element.FIRE, Blocks.POWDER_SNOW.defaultBlockState(), air);
			check(helper, pos, actor, Element.FIRE, Blocks.TNT.defaultBlockState(), air);
			check(helper, pos, actor, Element.COLD, water, Blocks.FROSTED_ICE.defaultBlockState());
			for (Element element : List.of(Element.COLD, Element.WATER)) {
				check(helper, pos, actor, element, fire, air);
				check(helper, pos, actor, element, campfire.setValue(BlockStateProperties.LIT, true), campfire);
				check(helper, pos, actor, element, candle.setValue(BlockStateProperties.LIT, true), candle);
			}
			check(helper, pos, actor, Element.WATER, Blocks.CAULDRON.defaultBlockState(),
					Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
			check(helper, pos, actor, Element.WATER, Blocks.SPONGE.defaultBlockState(), Blocks.WET_SPONGE.defaultBlockState());
			check(helper, pos, actor, Element.WATER, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 2),
					Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
			level.setBlockAndUpdate(pos, water.setValue(LiquidBlock.LEVEL, 1));
			helper.assertTrue(ElementBlocks.apply(level, pos, Element.COLD, actor, 0) == 0, "Froze flowing water");
			level.setBlockAndUpdate(pos, campfire);
			helper.assertTrue(ElementBlocks.apply(level, pos, Element.FIRE, actor, 0) == 1, "Did not light the fixture");
			PrevBlockInfo old = BrokenBlocksChunkData.getChunkData(level, pos).getBrokenBlockAt(pos);
			level.setBlockAndUpdate(pos, air);
			helper.assertTrue(!restore(level, pos, actor, old, false) && level.isEmptyBlock(pos),
					"Recreated a campfire that had since been removed");
		}
		finally {
			level.getEntitiesOfClass(PrimedTnt.class, new AABB(pos)).forEach(PrimedTnt::discard);
			CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			level.setBlockAndUpdate(pos, air);
		}
		helper.succeed();
	}

	private static void check(GameTestHelper helper, BlockPos pos, LivingEntity actor, Element element,
			BlockState before, BlockState after) {
		ServerLevel level = helper.getLevel();
		level.setBlockAndUpdate(pos, before);
		BrokenBlocksChunkData data = BrokenBlocksChunkData.getChunkData(level, pos);
		for (var key : List.of(GameRules.RULE_MOBGRIEFING, ModGamerules.BREAK_BLOCKS)) {
			GameRules.BooleanValue rule = level.getGameRules().getRule(key);
			boolean previous = rule.get();
			try {
				rule.set(false, level.getServer());
				helper.assertTrue(ElementBlocks.apply(level, pos, element, actor, 0) == 0
						&& level.getBlockState(pos) == before && !data.wasBlockBroken(pos),
						key + " did not protect " + before + " from " + element);
			}
			finally {
				rule.set(previous, level.getServer());
			}
		}
		helper.assertTrue(ElementBlocks.apply(level, pos, element, actor, 0) == 1 && level.getBlockState(pos) == after,
				element + " on " + before + " yielded " + level.getBlockState(pos) + ", expected " + after);
		PrevBlockInfo info = data.getBrokenBlockAt(pos);
		helper.assertTrue(info != null && info.state == before, "Missing original state " + before);
		if (before.is(Blocks.TNT)) {
			helper.assertTrue(level.getEntitiesOfClass(PrimedTnt.class, new AABB(pos)).size() == 1, "Expected one primed TNT");
		}
		else {
			var nbt = info.toNBT(level.registryAccess(), true);
			info = PrevBlockInfo.fromNBT(nbt, level.registryAccess(), true);
			helper.assertTrue(info != null && info.isElementChange() && info.matchesElementResult(after),
					"Lost the exact result on a chunk save for " + before);
			data.saveBrokenBlock(info);
		}
		helper.assertTrue(restore(level, pos, actor, info, !before.is(Blocks.TNT))
				&& level.getBlockState(pos) == before && !data.wasBlockBroken(pos),
				"Crazy Diamond failed to return " + after + " to " + before);
		helper.assertTrue(level.getEntitiesOfClass(PrimedTnt.class, new AABB(pos)).isEmpty(),
				"Crazy Diamond left a second copy of the restored TNT ticking");
	}

	private static boolean restore(ServerLevel level, BlockPos pos, LivingEntity actor, PrevBlockInfo info, boolean resolve) {
		return CrazyDRestoreTerrainAbility.restoreBlocks(level, actor, Stream.of(new BlockToFix<>(info, pos)),
				1, pos, false, resolve, true, null, List.of()).isRestoring;
	}

	@GameTest(template = "empty", batch = "interplay_blocks", timeoutTicks = 300)
	public static void coldFreezesSourceThenVanillaThawsIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
		level.setBlockAndUpdate(pos.below(), Blocks.GLOWSTONE.defaultBlockState());
		for (Direction face : Direction.Plane.HORIZONTAL) {
			level.setBlockAndUpdate(pos.relative(face), Blocks.GLOWSTONE.defaultBlockState());
		}
		level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
		helper.assertTrue(ElementBlocks.apply(level, pos, Element.COLD, EntityType.PIG.create(level), 0) == 1
				&& level.getBlockState(pos).is(Blocks.FROSTED_ICE)
				&& level.getBlockTicks().hasScheduledTick(pos, Blocks.FROSTED_ICE),
				"Did not create temporary frosted ice with a scheduled tick");
		// A GameTest chunk need not be ticking blocks. Let its light engine settle, then execute
		// the four scheduled vanilla age steps without depending on a player ticket.
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.getMaxLocalRawBrightness(pos) > 11,
				"Glowstone must illuminate the ice before the thaw check"))
				.thenExecute(() -> {
					for (int step = 0; step < 4 && level.getBlockState(pos).is(Blocks.FROSTED_ICE); step++) {
						level.getBlockState(pos).tick(level, pos, level.random);
					}
					helper.assertTrue(level.getBlockState(pos) == Blocks.WATER.defaultBlockState(),
							"Vanilla frosted ice did not thaw in bright light: " + level.getBlockState(pos));
					CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
				}).thenSucceed();
	}

	@GameTest(template = "empty", batch = "interplay_block_budget")
	public static void repeatedContactsShareOneTickBudget(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
		LivingEntity actor = EntityType.PIG.create(level);
		level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		for (int i = 0; i < 4096; i++) {
			ElementBlocks.apply(level, pos, Element.WATER, actor, 0);
		}
		level.setBlockAndUpdate(pos, Blocks.SPONGE.defaultBlockState());
		helper.assertTrue(!ElementBlocks.applyWater(level, pos, actor) && level.getBlockState(pos).is(Blocks.SPONGE),
				"An extra contact escaped the per-tick scan budget");
		helper.runAfterDelay(1, () -> {
			try {
				helper.assertTrue(ElementBlocks.apply(level, pos, Element.WATER, actor, 1) == 1
						&& level.getBlockState(pos).is(Blocks.WET_SPONGE), "The next tick did not replenish the budget");
			}
			finally {
				CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			}
			helper.succeed();
		});
	}
}
