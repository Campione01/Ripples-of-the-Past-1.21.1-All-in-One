package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.power.OutsideForces;
import rotp.core.api.power.OutsideForces.Shelter;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A player whom a provider shelters, against commands of others and kills by another mod's code. What reaches a player
 * without shelter: {@link OutsideCommandGameTests}.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutsideForcesGameTests {
	private static final String BATCH = "jojo_ripples_outside_forces_";
	private static final int PAST_SPAWN_GRACE_TICKS = 65;
	private static final String NAMED = "outside_forces_test";
	private static final String FROM_HARM = "outside_forces_test_harm";
	private static final String FROM_EVERYTHING = "outside_forces_test_everything";
	private static boolean registered;
	private static int shown;

	private OutsideForcesGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "harm")
	public static void noHarmfulCommandOfAnotherReachesTheSheltered(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(2.5, 2.0, 2.5, FROM_HARM);
		String him = "@a[tag=" + NAMED + ",limit=1]";
		String as = "execute as " + player.getUUID() + " run ";
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack server = scene.server();
			player.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 2));
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
			player.giveExperienceLevels(7);
			Cow cow = scene.cow(1.5, 2.0, 1.5);
			Vec3 stood = player.position();
			float whole = player.getHealth();
			BlockPos stone = scene.history.at(2, 1, 2);

			List<String> commands = List.of(
					"kill " + him,
					"damage " + him + " 3",
					"effect give " + him + " minecraft:poison 30",
					"clear " + him,
					"item replace entity " + him + " weapon.mainhand with minecraft:stick",
					"loot replace entity " + him + " hotbar.3 mine " + stone.getX() + " " + stone.getY() + " " + stone.getZ()
							+ " minecraft:diamond_pickaxe",
					"experience set " + him + " 0 levels",
					"xp add " + him + " -7 levels",
					"attribute " + him + " minecraft:generic.max_health base set 2",
					"tp " + him + " ~ ~3 ~",
					"teleport " + him + " ~ ~3 ~",
					"spreadplayers ~ ~ 0 1 false " + him,
					"ride " + him + " mount " + cow.getUUID());
			for (String command : commands) {
				scene.expect(run(server, command) == 0, "/" + command + " was not told that it found nobody");
			}
			for (String command : List.of("kill", "kill @s", "clear", "tp ~ ~3 ~", "effect give @s minecraft:wither 30")) {
				run(server, as + command);
			}
			scene.expect(player.isAlive() && player.getHealth() == whole, "health: " + player.getHealth() + " of " + whole);
			scene.expect(player.getActiveEffects().isEmpty(), "effects: " + player.getActiveEffects());
			scene.expect(player.getInventory().countItem(Items.DIAMOND) == 2 && player.getMainHandItem().is(Items.DIAMOND_SWORD),
					"items: " + player.getInventory().items);
			scene.expect(player.experienceLevel == 7, "level: " + player.experienceLevel);
			scene.expect(player.getMaxHealth() == 20.0F, "max health: " + player.getMaxHealth());
			scene.expect(player.position().equals(stood) && !player.isPassenger(), "place: " + player.position());

			// an effect cleared is a loss, unless it is a harmful one
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 600));
			scene.expect(run(server, "effect clear " + him) == 0 && player.hasEffect(MobEffects.REGENERATION), "a good effect was cleared");
			player.removeAllEffects();
			player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 600));
			scene.expect(run(server, "effect clear " + him) == 1 && player.getActiveEffects().isEmpty(), "a bad effect was kept");

			scene.expect(run(server, "give " + him + " minecraft:stone 3") == 1
					&& player.getInventory().countItem(Items.STONE) == 3, "a gift was kept from him");
			scene.expect(run(server, "effect give " + him + " minecraft:regeneration 30") == 1
					&& player.hasEffect(MobEffects.REGENERATION), "a good effect was kept from him");
			scene.expect(run(server, "xp add " + him + " 1 levels") == 1 && player.experienceLevel == 8, "experience was kept from him");
			scene.expect(run(server, "gamemode adventure " + him) == 1
					&& player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "the game mode was kept");
			player.setGameMode(GameType.SURVIVAL);
			scene.expect(run(server, "tp " + cow.getUUID() + " " + him) == 1 && cow.position().equals(player.position()),
					"nobody else could be sent to him");

			PowerClass.STAND.attachGet(player).setStand(ModStands.STAR_PLATINUM.get());
			scene.expect(run(server, JojoMod.MOD_ID + " stand remove " + him) == 1 && !StandPower.get(player).hasPower(),
					"the operator's way out is shut");
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "own")
	public static void whatTheShelteredSendThemselvesReachesThem(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(1.5, 2.0, 1.5, FROM_EVERYTHING);
		ServerPlayer other = scene.sheltered(3.5, 2.0, 3.5, FROM_HARM);
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack own = player.createCommandSourceStack().withPermission(4);
			float whole = player.getHealth();
			scene.expect(run(own, "damage @s 3") == 1 && player.getHealth() == whole - 3.0F, "his own damage");
			scene.expect(run(own, "execute as @s run effect give @s minecraft:poison 30") == 1
					&& player.hasEffect(MobEffects.POISON), "his own effect");
			scene.expect(run(own, "damage " + other.getUUID() + " 3") == 0 && other.getHealth() == other.getMaxHealth(),
					"one sheltered player's command hurt another");

			// as the game sends the command of a sign that he has clicked
			CommandSourceStack sign = new CommandSourceStack(CommandSource.NULL, player.position(), player.getRotationVector(),
					scene.history.level, 2, "sign", player.getDisplayName(), scene.history.server, player);
			run(sign, "execute as " + other.getUUID() + " run kill @s");
			scene.expect(other.isAlive(), "a sign he clicked killed another");
			scene.expect(run(sign, "kill @s") == 1 && player.isDeadOrDying(), "a sign he clicked did not reach him");
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "many")
	public static void onlyTheShelteredIsLeftOutOfMany(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(1.5, 2.0, 1.5, FROM_HARM);
		ServerPlayer ordinary = scene.player(3.5, 2.0, 3.5);
		Cow cow = scene.cow(1.5, 2.0, 3.5);
		ordinary.addTag(NAMED);
		cow.addTag(NAMED);
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			var type = ModStands.STAR_PLATINUM.get();
			StandPower power = PowerClass.STAND.attachGet(player);
			power.setStand(type);
			helper.assertTrue(type.summon(player, power), "setup: could not summon the Stand");
			var stand = power.getSummonedStandEntity();
			stand.addTag(NAMED);
			int killed = run(scene.server(), "kill @e[tag=" + NAMED + "]");
			scene.expect(killed == 2 && ordinary.isDeadOrDying() && cow.isDeadOrDying(), "the others: " + killed + " were killed");
			scene.expect(player.isAlive() && player.getHealth() == player.getMaxHealth() && stand.isAlive(),
					"he has " + player.getHealth() + ", his Stand " + stand.getHealth());
			SimulatedKiller.another().kill(stand);
			scene.expect(player.isAlive() && player.getHealth() == player.getMaxHealth(),
					"another mod killed him through his Stand: he has " + player.getHealth());
			SimulatedKiller.another().emptyHealth(stand);
			scene.expect(player.isAlive() && player.getHealth() == player.getMaxHealth(),
					"another mod emptied his health through his Stand: he has " + player.getHealth());
			type.forceUnsummon(player, power);
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "everything")
	public static void giftsAreKeptFromWhoeverIsOutOfEverythingsReach(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(2.5, 2.0, 2.5, FROM_EVERYTHING);
		String him = "@a[tag=" + NAMED + ",limit=1]";
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack server = scene.server();
			scene.expect(run(server, "give " + him + " minecraft:stone 3") == 0 && player.getInventory().isEmpty(), "a gift came");
			scene.expect(run(server, "effect give " + him + " minecraft:regeneration 30") == 0
					&& player.getActiveEffects().isEmpty(), "a good effect came");
			scene.expect(run(server, "gamemode adventure " + him) == 0
					&& player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "the game mode changed");
			scene.expect(run(server, "kill " + him) == 0 && player.isAlive(), "he was killed");
			scene.expect(run(server, "tag " + him + " add outside_noted") == 1 && player.getTags().contains("outside_noted"),
					"a pack's bookkeeping lost him");
			scene.expect(run(server, "title " + him + " actionbar \"words\"") == 1, "words did not reach him");
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "kills")
	public static void anotherModsCodeEndsNoShelteredLifeAndOursDoes(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(1.5, 2.0, 1.5, FROM_HARM);
		ServerPlayer ordinary = scene.player(3.5, 2.0, 3.5);
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			SimulatedKiller.Kills another = SimulatedKiller.another();
			another.kill(player);
			scene.expect(player.isAlive() && player.getHealth() == player.getMaxHealth(), "kill(): he has " + player.getHealth());
			another.emptyHealth(player);
			scene.expect(player.getHealth() == player.getMaxHealth(), "setHealth(0): he has " + player.getHealth());
			another.emptyHealth(player);
			another.die(player);
			scene.expect(player.isAlive() && !player.isDeadOrDying(), "die(): he is dead");

			another.kill(ordinary);
			scene.expect(ordinary.isDeadOrDying(), "another mod can no longer kill an ordinary player");
			player.hurt(player.damageSources().fellOutOfWorld(), 4.0F);
			scene.expect(player.getHealth() == player.getMaxHealth() - 4.0F, "the void: he has " + player.getHealth());
			player.kill();
			scene.expect(player.isDeadOrDying(), "our own code can no longer end his life: he has " + player.getHealth());
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "show")
	public static void whatIsKeptEachTickIsShownOnce(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.sheltered(2.5, 2.0, 2.5, FROM_HARM);
		String kill = "kill " + player.getUUID();
		helper.runAfterDelay(5, () -> {
			shown = 0;
			run(scene.server(), kill);
			scene.expect(shown == 1, "the first was shown " + shown + " times");
		});
		// after a pause, as somebody tries again
		helper.runAfterDelay(35, () -> {
			run(scene.server(), kill);
			scene.expect(shown == 2, "after a second and a half: shown " + shown + " times");
		});
		for (int tick = 36; tick < 100; tick++) {
			helper.runAfterDelay(tick, () -> run(scene.server(), kill));
		}
		helper.runAfterDelay(100, () -> {
			scene.expect(shown == 2 && player.isAlive(), "a stream of 64 ticks: shown " + shown + " times");
			scene.succeed();
		});
	}

	/** @return the command's result, 0 if it failed, -1 if it never ran */
	private static int run(CommandSourceStack sender, String command) {
		int[] answer = {-1};
		sender.getServer().getCommands().performPrefixedCommand(
				sender.withCallback((success, result) -> answer[0] = success ? result : 0), command);
		return answer[0];
	}

	private static final class Scene {
		private final GameTestHelper helper;
		private final WorldHistoryScene history;
		private final List<String> wrong = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			history = new WorldHistoryScene(helper);
			history.floor(2);
			if (!registered) {
				registered = true;
				OutsideForces.register(JojoMod.resLoc("gametest_outside_forces"), new OutsideForces.Provider() {
					@Nullable
					@Override
					public Shelter shelter(ServerPlayer player) {
						return player.getTags().contains(FROM_EVERYTHING) ? Shelter.EVERYTHING
								: player.getTags().contains(FROM_HARM) ? Shelter.HARM : null;
					}

					@Override
					public void show(ServerPlayer player) {
						shown++;
					}
				});
			}
		}

		ServerPlayer player(double x, double y, double z) {
			ServerPlayer player = history.player(x, y, z);
			player.setGameMode(GameType.SURVIVAL);
			return player;
		}

		ServerPlayer sheltered(double x, double y, double z, String shelter) {
			ServerPlayer player = player(x, y, z);
			player.addTag(NAMED);
			player.addTag(shelter);
			return player;
		}

		Cow cow(double x, double y, double z) {
			Cow cow = EntityType.COW.create(history.level);
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			cow.setNoAi(true);
			cow.moveTo(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
			helper.assertTrue(history.level.addFreshEntity(cow), "setup: could not add the cow");
			return cow;
		}

		/** The console, standing in the middle of the scene. */
		CommandSourceStack server() {
			return history.server.createCommandSourceStack().withLevel(history.level).withPermission(4)
					.withPosition(history.at(2, 2, 2).getBottomCenter()).withSuppressedOutput();
		}

		void expect(boolean holds, String what) {
			if (!holds) {
				wrong.add(what);
			}
		}

		void succeed() {
			helper.assertTrue(wrong.isEmpty(), "Shelter from outside: " + wrong);
			helper.succeed();
		}
	}
}
