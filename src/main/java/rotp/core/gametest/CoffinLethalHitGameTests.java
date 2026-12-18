package rotp.core.gametest;

import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.block.WoodenCoffinBlock;
import rotp.core.core.JojoMod;
import rotp.core.init.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With rescues from lethal damage blocked, the closed lid lets through only a hit that kills after its reductions. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoffinLethalHitGameTests {
	private CoffinLethalHitGameTests() {}

	@GameTest(template = "empty", batch = "r775_coffin")
	public static void aHitArmorMakesSurvivableDoesNotPassTheLid(GameTestHelper helper) {
		BlockPos head = new BlockPos(1, 2, 1);
		BlockPos foot = head.south();
		var coffin = ModBlocks.WOODEN_COFFIN_OAK.values().iterator().next().get().defaultBlockState()
				.setValue(WoodenCoffinBlock.FACING, Direction.NORTH);
		var sleeper = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			helper.setBlock(head, coffin.setValue(BedBlock.PART, BedPart.HEAD));
			helper.setBlock(foot, coffin.setValue(BedBlock.PART, BedPart.FOOT));
			sleeper.setPos(Vec3.atCenterOf(helper.absolutePos(head)));
			sleeper.getAbilities().invulnerable = false;
			helper.assertTrue(helper.getLevel().addFreshEntity(sleeper), "Could not create the sleeper");
			// a full set of diamond armor: 20 cactus damage comes down to 8
			sleeper.getAttribute(Attributes.ARMOR).setBaseValue(20.0D);
			sleeper.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8.0D);
			sleeper.startSleeping(helper.absolutePos(head));
			R775RevivalFixtures.block(sleeper, LivingRevivalKind.LETHAL_DAMAGE_RESCUE);
			float full = sleeper.getHealth();
			sleeper.invulnerableTime = 0;
			sleeper.hurt(sleeper.damageSources().cactus(), full);
			helper.assertTrue(sleeper.isAlive() && sleeper.getHealth() == full,
					"A hit the sleeper's armor made survivable passed the closed lid: health " + sleeper.getHealth());
		}
		finally {
			if (sleeper.isSleeping()) sleeper.stopSleeping();
			sleeper.discard();
			helper.setBlock(head, Blocks.AIR);
			helper.setBlock(foot, Blocks.AIR);
		}
		helper.succeed();
	}
}
