package rotp.core.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.impl.stands.magiciansred.MRFireballEntity;
import rotp.core.impl.stands.magiciansred.MRFlameEntity;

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
						if (fireball) {
							new MRFireballEntity(owner, level) {
								void strike(BlockHitResult contact) { onHitBlock(contact); }
							}.strike(hit);
						}
						else {
							new MRFlameEntity(owner, level) {
								void strike(BlockHitResult contact) { onHitBlock(contact); }
							}.strike(hit);
						}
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
}
