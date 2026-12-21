package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.gametest.LimitBreakingClawGameTests.CappedEnemy;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LimitMeleeGameTests {
	private LimitMeleeGameTests() {}

	@GameTest(template = "empty", batch = "limit_melee")
	public static void limitMeleeMobHolderStrikesInFull(GameTestHelper helper) {
		var level = helper.getLevel();
		var mob = EntityType.ZOMBIE.create(level);
		var victim = new CappedEnemy(level);
		try {
			var pos = helper.absolutePos(BlockPos.ZERO);
			mob.moveTo(pos.getX() + 0.5, pos.getY() + 12, pos.getZ() + 0.5, 0, 0);
			victim.moveTo(mob.getX(), mob.getY(), mob.getZ() + 1, 0, 0);
			helper.assertTrue(level.addFreshEntity(mob) && level.addFreshEntity(victim), "Mob setup failed");
			LimitBreakingClawGameTests.markHolder(mob);
			victim.setTarget(mob);
			mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
			float before = victim.getHealth();
			helper.assertTrue(mob.doHurtTarget(victim), "Mob melee was refused");
			helper.assertValueEqual(before - victim.getHealth(), 6F, "Mob melee damage");
		}
		finally {
			victim.discard();
			mob.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "limit_melee")
	public static void limitMeleeSwordSweepUsesItsOwnAmount(GameTestHelper helper) {
		var level = helper.getLevel();
		var player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var primary = new CappedEnemy(level);
		var swept = new CappedEnemy(level);
		try {
			var pos = helper.absolutePos(BlockPos.ZERO);
			player.moveTo(pos.getX() + 0.5, pos.getY() + 12, pos.getZ() + 0.5, 0, 0);
			primary.moveTo(player.getX(), player.getY(), player.getZ() + 1.5, 0, 0);
			swept.moveTo(primary.getX() + 1, primary.getY(), primary.getZ(), 0, 0);
			helper.assertTrue(level.addFreshEntity(player) && level.addFreshEntity(primary)
					&& level.addFreshEntity(swept), "Sword sweep setup failed");
			LimitBreakingClawGameTests.markHolder(player);
			primary.setTarget(player);
			swept.setTarget(player);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			player.setOnGround(true);
			player.setSpeed(0.1F);
			player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(40);
			player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
			player.getAttribute(Attributes.SWEEPING_DAMAGE_RATIO).setBaseValue(0.5);
			primary.getAttribute(Attributes.MAX_HEALTH).setBaseValue(64);
			primary.setHealth(primary.getMaxHealth());
			float attack = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
			float before = primary.getHealth();
			float nearby = swept.getHealth();
			player.attack(primary);
			helper.assertValueEqual(before - primary.getHealth(), attack, "Primary damage");
			helper.assertValueEqual(nearby - swept.getHealth(), 1F + 0.5F * attack, "Sweep damage");
		}
		finally {
			swept.discard();
			primary.discard();
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "limit_melee")
	public static void limitMeleeZombieClawLandsInFull(GameTestHelper helper) {
		LimitBreakingClawGameTests.strikeClaw(helper, true);
	}
}
