package rotp.core.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementBlocks;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.impl.stands.magiciansred.MRCrossfireHurricaneEntity;
import rotp.core.impl.stands.magiciansred.MRFireballEntity;
import rotp.core.impl.stands.magiciansred.MRFlameEntity;
import rotp.core.init.ModBlocks;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MagiciansRedElementGameTests {
	private MagiciansRedElementGameTests() {}

	@GameTest(template = "empty", batch = "interplay_mr_contacts")
	public static void flamesLightCampfiresAndCandlesBeforeDestruction(GameTestHelper helper) {
		var level = helper.getLevel();
		var owner = EntityType.PIG.create(level);
		var pos = helper.absolutePos(new BlockPos(2, 2, 2));
		var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		var lit = BlockStateProperties.LIT;
		var rule = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
		boolean oldRule = rule.get();
		level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
		try {
			for (var block : List.of(Blocks.CAMPFIRE, Blocks.RED_CANDLE)) {
				var unlit = block.defaultBlockState().setValue(lit, false);
				for (boolean fireball : List.of(false, true)) {
					for (boolean enabled : List.of(false, true)) {
						rule.set(enabled, level.getServer());
						level.setBlockAndUpdate(pos, unlit);
						strike(owner, hit, fireball);
						helper.assertTrue(level.getBlockState(pos) == unlit.setValue(lit, enabled)
								&& level.isEmptyBlock(pos.above()), "Wrong MR contact with " + block
								+ ", fireball=" + fireball + ", mobGriefing=" + enabled);
						var data = BrokenBlocksChunkData.getExistingData(level, pos);
						var record = data == null ? null : data.getBrokenBlockAt(pos);
						helper.assertTrue(enabled ? record != null && record.state == unlit : record == null,
								"The projectile bypassed the block helper or recorded a vetoed hit");
						CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
					}
				}
			}
		}
		finally {
			rule.set(oldRule, level.getServer());
			CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		helper.succeed();
	}

	/** In a tick in which others have used up what may be swept over, a shot still does to its block what it is spent on. */
	@GameTest(template = "empty", batch = "interplay_mr_struck")
	public static void aStruckBlockIsLitWhateverElseIsSweptOver(GameTestHelper helper) {
		var level = helper.getLevel();
		var owner = EntityType.PIG.create(level);
		var pos = helper.absolutePos(new BlockPos(2, 2, 2));
		var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		var unlit = Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false);
		level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
		try {
			level.setBlockAndUpdate(pos, unlit);
			for (int contact = 0; contact < 4096; contact++) {
				ElementBlocks.apply(level, pos.below(), Element.FIRE, owner, 0);
			}
			helper.assertTrue(ElementBlocks.apply(level, pos, Element.FIRE, owner, 0) == 0 && level.getBlockState(pos) == unlit,
					"Setup: the sweeps of this tick must be used up");
			for (boolean fireball : List.of(false, true)) {
				level.setBlockAndUpdate(pos, unlit);
				strike(owner, hit, fireball);
				helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.LIT),
						"The shot was spent on the campfire for nothing, fireball=" + fireball);
				CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			}
			level.setBlockAndUpdate(pos, unlit);
			// its own flames go over the block before it strikes it
			var crossfire = new MRCrossfireHurricaneEntity(owner, level);
			crossfire.setPos(Vec3.atCenterOf(pos).add(0, 1.5, 0));
			crossfire.setDeltaMovement(0, -1.25, 0);
			crossfire.tick();
			helper.assertTrue(crossfire.isRemoved() && level.getBlockState(pos).getValue(BlockStateProperties.LIT),
					"The crossfire was spent on the campfire for nothing, removed=" + crossfire.isRemoved());
		}
		finally {
			CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
			for (var burning : BlockPos.betweenClosed(pos.offset(-5, -5, -5), pos.offset(5, 5, 5))) {
				if (level.getBlockState(burning).is(ModBlocks.MAGICIANS_RED_FIRE.get())) {
					level.setBlockAndUpdate(burning, Blocks.AIR.defaultBlockState());
				}
			}
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		helper.succeed();
	}

	private static void strike(LivingEntity owner, BlockHitResult hit, boolean fireball) {
		if (fireball) {
			new MRFireballEntity(owner, owner.level()) {
				void strike(BlockHitResult contact) { onHitBlock(contact); }
			}.strike(hit);
		}
		else {
			new MRFlameEntity(owner, owner.level()) {
				void strike(BlockHitResult contact) { onHitBlock(contact); }
			}.strike(hit);
		}
	}
}
