package rotp.core.gametest;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * 1.16 StandPower.onNewPowerGiven set HadStand for every Stand given, by any route (the Arrow, /stand give, a disc, an
 * add-on's grant, a mob's Stand); fullStandClear (/stand clear, the Stand Remover) took it off once no Stand was left.
 * Its readers: the meteorite strain spares a past user (MeteoricOreBlock), and Killer Queen's Bites the Dust takes no
 * past user as its host (SelectHayato 'is_stand_user').
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandPastUserGameTests {
	private StandPastUserGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void everyStandGivenMarksAPastUserUntilAFullClear(GameTestHelper helper) {
		ServerPlayer user = spawn(helper, "StandPastUser");
		StandPower power = PowerClass.STAND.attachGet(user);
		Cow cow = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(cow != null, "Setup: no cow");
		cow.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: could not add the cow");
		StandPower cowPower = PowerClass.STAND.attachGet(cow);
		CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack()
				.withEntity(user).withLevel(helper.getLevel()).withPermission(4).withSuppressedOutput();
		TransitionContext context = new TransitionContext(JojoMod.resLoc("gametest_past_user"), null);
		try {
			helper.assertTrue(!power.userStandAwakeningState.hadStandBefore, "Setup: a new player is a past user");

			run(helper, source, "stand give @s jojo_ripples:star_platinum true");
			helper.assertTrue(power.hasPower(), "/stand give did not give Star Platinum");
			helper.assertTrue(StandPowerTransitions.clear(power, context).applied(), "API clear was not applied");
			helper.assertTrue(!power.hasPower() && power.userStandAwakeningState.hadStandBefore,
					"A Stand from /stand give, then lost, left no past user");
			helper.assertTrue(StandVirusEffect.isImmuneToMeteoriteStrain(user),
					"The meteorite strain did not spare a past user of a commanded Stand");

			run(helper, source, "stand remove @s");
			helper.assertTrue(!power.userStandAwakeningState.hadStandBefore
							&& !StandVirusEffect.isImmuneToMeteoriteStrain(user),
					"/stand remove (1.16 fullStandClear) left the past user");

			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(star(helper))).status()
					== StandPowerTransitions.Status.APPLIED, "An add-on's grant did not apply");
			helper.assertTrue(StandPowerTransitions.clear(power, context).applied(), "API clear was not applied");
			helper.assertTrue(power.userStandAwakeningState.hadStandBefore,
					"A Stand from an add-on's grant, then lost, left no past user");

			cowPower.setStand(star(helper));
			cowPower.setStand(null);
			helper.assertTrue(cowPower.userStandAwakeningState.hadStandBefore,
					"A creature's Stand, then lost, left no past user");
		}
		finally {
			close(user, power);
			cow.discard();
		}
		helper.succeed();
	}

	// The Arrow's first Stand still sets what only a first Stand sets: the grant marks him a past user before it is asked.
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void theFirstArrowStandStillSetsItsAwakening(GameTestHelper helper) {
		ServerPlayer user = spawn(helper, "StandPastUserArrow");
		StandPower power = PowerClass.STAND.attachGet(user);
		try (var discs = new StandAwakeningOverrideGameTests.DiscsOfOthers(helper.getLevel().getServer())) {
			StandType star = star(helper);
			helper.assertTrue(StandArrowItem.giveStand(helper.getLevel(), user, star), "The Arrow gave no Stand");
			helper.assertTrue(power.userStandAwakeningState.hadStandBefore
							&& power.userStandAwakeningState.characterCanonStand != null
							&& power.userStandAwakeningState.characterCanonStand.contains(star.getId()),
					"The first Arrow Stand did not set its canon Stand: " + power.userStandAwakeningState.characterCanonStand);
		}
		finally {
			close(user, power);
		}
		helper.succeed();
	}

	private static StandType star(GameTestHelper helper) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(type != null, "Missing registered Star Platinum");
		return type;
	}

	private static ServerPlayer spawn(GameTestHelper helper, String name) {
		ServerPlayer user = FakePlayerFactory.get(helper.getLevel(),
				new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.US_ASCII)), name));
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		user.moveTo(pos.x, pos.y, pos.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the test player");
		return user;
	}

	private static void run(GameTestHelper helper, CommandSourceStack source, String command) {
		try {
			helper.getLevel().getServer().getCommands().getDispatcher().execute(JojoMod.MOD_ID + " " + command, source);
		}
		catch (CommandSyntaxException error) {
			throw new AssertionError("/" + JojoMod.MOD_ID + " " + command + " failed: " + error.getMessage(), error);
		}
	}

	private static void close(ServerPlayer user, StandPower power) {
		if (power.isSummoned() && power.getPowerType() != null) {
			power.getPowerType().forceUnsummon(user, power);
		}
		if (power.hasPower()) {
			power.applyDestructiveTransition(true);
		}
		user.discard();
	}
}
