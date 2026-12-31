package rotp.core.gametest;

import rotp.core.api.power.NativeGifts;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 GameplayEventHandler.cancelPotionRemoval kept the hidden passive effects of every non-Stand power, so a Zombie kept
 * its health and its sight in the dark through milk, totems and effect clearing. Since the owner's word of 2026-12-31 they
 * are no effects at all, and milk still takes neither.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZombiePassiveEffectsGameTests {
	private static final float HUMAN_HEALTH = 20.0F;

	private ZombiePassiveEffectsGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void milkKeepsWhatAZombieIsByNature(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(origin.x, origin.y, origin.z);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the zombie passive test player");
		try {
			PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.ZOMBIE.get());
			// 1.16 ZombiePowerType: Health Boost at difficulty * 2, Night Vision at 0
			float mostHealth = HUMAN_HEALTH + 4.0F * (helper.getLevel().getDifficulty().getId() * 2 + 1);
			assertNature(helper, player, mostHealth, true, "the new zombie");

			player.addEffect(new MobEffectInstance(MobEffects.LUCK, 600, 0));
			player.removeEffectsCuredBy(EffectCures.MILK);
			assertNature(helper, player, mostHealth, true, "after milk");
			player.removeEffectsCuredBy(EffectCures.PROTECTED_BY_TOTEM);
			assertNature(helper, player, mostHealth, true, "after a totem");
			player.removeAllEffects();
			assertNature(helper, player, mostHealth, true, "after clearing effects");

			PowerClass.PLAYER_POWER.attachGet(player).setPowerType(null);
			assertNature(helper, player, HUMAN_HEALTH, false, "after the loss of the zombie power");
			helper.succeed();
		}
		finally {
			player.discard();
		}
	}

	private static void assertNature(GameTestHelper helper, Player player, float mostHealth, boolean seesInTheDark, String when) {
		helper.assertTrue(player.getMaxHealth() == mostHealth && NativeGifts.seesInTheDark(player) == seesInTheDark
						&& player.getActiveEffects().isEmpty(),
				when + ": " + player.getMaxHealth() + " health at most instead of " + mostHealth + ", sees in the dark "
						+ NativeGifts.seesInTheDark(player) + ", effects " + player.getActiveEffects());
	}
}
