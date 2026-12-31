package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/** What a Hamon move costs the body of its undead user (UndeadHamonBurn, which add-ons call too). */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UndeadHamonBurnGameTests {
	private UndeadHamonBurnGameTests() {}

	@GameTest(template = "empty")
	public static void aMoveBurnsAShareByBodyAndWeight(GameTestHelper helper) {
		assertShares(helper, ModPlayerPowers.ZOMBIE.get(), 0.15F, 0.20F, 0.25F);
		assertShares(helper, ModPlayerPowers.VAMPIRISM.get(), 0.10F, 0.13F, 0.16F);
		assertShares(helper, ModPlayerPowers.PILLAR_MAN.get(), 0.06F, 0.08F, 0.10F);
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void nothingBurnsAHumanOrABodyWithoutTheWeakness(GameTestHelper helper) {
		Player human = user(helper, ModPlayerPowers.HAMON.get());
		Player freed = user(helper, ModPlayerPowers.VAMPIRISM.get());
		try {
			EntityWeaknesses.setSuppression(freed, CoreWeaknesses.HAMON, CoreWeaknesses.FULL);
			for (Player user : new Player[] { human, freed }) {
				float health = user.getHealth();
				helper.assertTrue(!UndeadHamonBurn.move(user, Weight.HEAVY, Limb.BODY) && user.getHealth() == health,
						"Hamon burnt a body it does not harm");
			}
		}
		finally {
			human.discard();
			freed.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void beatsAreSharedOutAndHealingRests(GameTestHelper helper) {
		Player user = user(helper, ModPlayerPowers.ZOMBIE.get());
		float full = user.getHealth();
		helper.assertTrue(UndeadHamonBurn.beat(user, Weight.LIGHT, 0.5F, Limb.BOTH_ARMS)
				&& !UndeadHamonBurn.carriedBy(user, Limb.MAIN_ARM) && !UndeadHamonBurn.beat(user, Weight.HEAVY, 1.0F, Limb.LEGS),
				"two beats burnt in one tick");
		near(helper, user.getHealth(), full * (1.0F - 0.075F), "after one beat");
		user.heal(5.0F);
		near(helper, user.getHealth(), full * (1.0F - 0.075F), "healed right after a burn");
		helper.runAfterDelay(SunburstState.BEAT_TICKS, () -> {
			float health = user.getHealth();
			helper.assertTrue(UndeadHamonBurn.carriedBy(user, Limb.MAIN_ARM), "the next beat was refused");
			near(helper, health - user.getHealth(), full * 0.075F, "the next beat");
			user.discard();
			helper.succeed();
		});
	}

	private static void assertShares(GameTestHelper helper, PlayerPowerType<?> body, float light, float middle, float heavy) {
		float[] shares = { light, middle, heavy };
		for (Weight weight : Weight.values()) {
			Player user = user(helper, body);
			try {
				// neither the scarf, nor Resistance, nor any armour is between the user and what burns inside
				user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.SATIPOROJA_SCARF.get()));
				user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4));
				float health = user.getHealth();
				helper.assertTrue(UndeadHamonBurn.move(user, weight, Limb.MAIN_ARM), body.getId() + " was not burnt");
				near(helper, health - user.getHealth(), user.getMaxHealth() * shares[weight.ordinal()], body.getId() + " " + weight);
				helper.assertTrue(user.hurtTime == 0, "the burn hurt like a blow");
			}
			finally {
				user.discard();
			}
		}
	}

	private static Player user(GameTestHelper helper, PlayerPowerType<?> type) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 3, 1)));
		user.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		user.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "could not add the user");
		PowerClass.PLAYER_POWER.attachGet(user).setPowerType(type);
		EntityWeaknesses.setSuppression(user, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
		user.setHealth(user.getMaxHealth());
		return user;
	}

	private static void near(GameTestHelper helper, float actual, float expected, String what) {
		helper.assertTrue(Math.abs(actual - expected) < 0.01F, "UNDEAD-HAMON: " + what + " expected " + expected + ", got " + actual);
	}
}
