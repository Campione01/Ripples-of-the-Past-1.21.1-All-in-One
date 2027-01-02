package rotp.core.gametest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import rotp.core.api.power.OutsideForces;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What commands do to a player whom nothing protects from them, sent by the server and by the player. They run as the game
 * runs them, through Commands.performPrefixedCommand: the dispatcher alone would go past the game's own execution.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OutsideCommandGameTests {
	private static final String BATCH = "jojo_ripples_outside_command_";
	/** A new server player takes no damage for its first 60 ticks. */
	private static final int PAST_SPAWN_GRACE_TICKS = 65;
	private static final String TAG = "outside_command_test";
	private static final String SHELTERED = TAG + "_sheltered";
	private static boolean registered;

	private OutsideCommandGameTests() {}

	@GameTest(template = "empty", batch = BATCH + "optional")
	public static void onlyRequiredPlayersFailWhenEveryoneIsSheltered(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		if (!registered) {
			OutsideForces.register(JojoMod.resLoc("gametest_optional_players"),
					player -> player.getTags().contains(SHELTERED) ? OutsideForces.Shelter.EVERYTHING : null);
			registered = true;
		}
		ServerPlayer sheltered = scene.survivor(1.5, 2, 2.5);
		sheltered.addTag(SHELTERED);
		sheltered.addTag(TAG);
		ServerPlayer other = scene.survivor(3.5, 2, 2.5);
		var commands = scene.history.server.getCommands();
		String line = "give @a[tag=" + TAG + "] minecraft:stone";
		List<List<ServerPlayer>> optional = new ArrayList<>();
		List<CommandSyntaxException> failures = new ArrayList<>();
		// Ask the optional question in the very same execution in which vanilla give requires players.
		for (boolean mixed : List.of(false, true)) {
			if (mixed) other.addTag(TAG);
			var parsed = commands.getDispatcher().parse(line, scene.server(null));
			var give = parsed.getContext().getCommand();
			parsed.getContext().withCommand(context -> {
				optional.add(List.copyOf(EntityArgument.getOptionalPlayers(context, "targets")));
				try {
					return give.run(context);
				}
				catch (CommandSyntaxException failure) {
					failures.add(failure);
					throw failure;
				}
			});
			commands.performCommand(parsed, line);
		}
		scene.expect(optional.equals(List.of(List.of(), List.of(other))), "optional players returned " + optional);
		scene.expect(failures.size() == 1 && failures.getFirst().getType() == EntityArgument.NO_PLAYERS_FOUND,
				"required players failed with " + failures);
		scene.expect(sheltered.getInventory().isEmpty() && other.getInventory().countItem(Items.STONE) == 1,
				"only the unsheltered player should receive the stone");
		scene.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "each")
	public static void eachCommandOfTheServerReachesAnOrdinaryPlayer(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.survivor(2.5, 2.0, 2.5);
		player.addTag(TAG);
		// an argument for players takes no UUID, and the scene's name for them is longer than a player's can be
		String him = "@a[tag=" + TAG + ",limit=1]";
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack server = scene.server(player);

			float whole = player.getHealth();
			scene.expect(run(server, "damage " + him + " 3") == 1 && player.getHealth() == whole - 3.0F,
					"damage: he has " + player.getHealth() + " of " + whole);

			scene.expect(run(server, "effect give " + him + " minecraft:poison 30") == 1 && player.hasEffect(MobEffects.POISON),
					"effect give");
			scene.expect(run(server, "effect clear " + him) == 1 && player.getActiveEffects().isEmpty(), "effect clear");

			scene.expect(run(server, "give " + him + " minecraft:stone 3") == 1
					&& player.getInventory().countItem(Items.STONE) == 3, "give");
			scene.expect(run(server, "clear " + him) == 3 && player.getInventory().isEmpty(), "clear");
			scene.expect(run(server, "item replace entity " + him + " weapon.offhand with minecraft:stick") == 1
					&& player.getOffhandItem().is(Items.STICK), "item replace: " + player.getOffhandItem());
			BlockPos stone = scene.history.at(2, 1, 2);
			scene.expect(run(server, "loot replace entity " + him + " hotbar.5 mine " + stone.getX() + " " + stone.getY() + " "
					+ stone.getZ() + " minecraft:diamond_pickaxe") > 0
					&& player.getInventory().getItem(5).is(Items.COBBLESTONE), "loot replace: " + player.getInventory().getItem(5));

			player.getInventory().selected = 0;
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			var unbreaking = scene.history.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
					.getHolderOrThrow(Enchantments.UNBREAKING);
			scene.expect(run(server, "enchant " + him + " minecraft:unbreaking 2") == 1
					&& EnchantmentHelper.getItemEnchantmentLevel(unbreaking, player.getMainHandItem()) == 2, "enchant");

			scene.expect(run(server, "experience add " + him + " 5 levels") == 1 && player.experienceLevel == 5,
					"experience add: level " + player.experienceLevel);
			scene.expect(run(server, "experience set " + him + " 0 levels") == 1 && player.experienceLevel == 0,
					"experience set: level " + player.experienceLevel);
			scene.expect(run(server, "attribute " + him + " minecraft:generic.max_health base set 30") == 1
					&& player.getMaxHealth() == 30.0F, "attribute base set: " + player.getMaxHealth());

			Vec3 above = new Vec3(player.getX(), scene.history.at(0, 4, 0).getY(), player.getZ());
			scene.expect(run(server, "tp " + him + " " + coordinates(above)) == 1 && isAt(player, above),
					"tp: he is at " + player.position());
			int spread = run(server, "spreadplayers " + plain(player.getX()) + " " + plain(player.getZ()) + " 0 1 under "
					+ (int) above.y + " false " + him);
			BlockPos ground = player.blockPosition().below();
			var support = scene.history.level.getBlockState(ground);
			scene.expect(spread == 1 && player.getY() == ground.getY() + 1
					&& support.isCollisionShapeFullBlock(scene.history.level, ground)
					&& scene.history.level.isEmptyBlock(ground.above()) && scene.history.level.isEmptyBlock(ground.above(2)),
					"spreadplayers: he is at " + player.position() + ", below him " + support);

			Cow cow = scene.cow(1.5, 2.0, 1.5);
			scene.expect(run(server, "ride " + him + " mount " + cow.getUUID()) == 1 && player.getVehicle() == cow, "ride mount");
			scene.expect(run(server, "ride " + him + " dismount") == 1 && !player.isPassenger(), "ride dismount");

			scene.expect(run(server, "gamemode adventure " + him) == 1
					&& player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "gamemode");
			player.setGameMode(GameType.SURVIVAL);
			BlockPos bed = scene.history.at(1, 2, 1);
			scene.expect(run(server, "spawnpoint " + him + " " + bed.getX() + " " + bed.getY() + " " + bed.getZ()) == 1
					&& bed.equals(player.getRespawnPosition()), "spawnpoint: " + player.getRespawnPosition());
			scene.expect(run(server, "tag " + him + " add " + TAG + "_2") == 1 && player.getTags().contains(TAG + "_2"), "tag");

			String starPlatinum = ModStands.STAR_PLATINUM.get().getId().toString();
			scene.expect(run(server, JojoMod.MOD_ID + " stand give " + him + " " + starPlatinum + " true") == 1
					&& StandPower.get(player).getPowerType() == ModStands.STAR_PLATINUM.get(), "stand give");
			scene.expect(run(server, JojoMod.MOD_ID + " stand remove " + him) == 1 && !StandPower.get(player).hasPower(),
					"stand remove");

			scene.expect(run(server, "kill " + him) == 1 && player.isDeadOrDying(), "kill: he has " + player.getHealth());
			scene.succeed();
		});
	}

	/** The forms that name nobody hit whoever `/execute as` puts in: the sender stays the server. */
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "as")
	public static void aCommandRunInThePlayersNameReachesThem(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.survivor(2.5, 2.0, 2.5);
		String as = "execute as " + player.getUUID() + " run ";
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack server = scene.server(null);

			Vec3 above = player.position().add(0.0, 2.0, 0.0);
			run(server, as + "tp " + coordinates(above));
			scene.expect(isAt(player, above), "tp in his name: he is at " + player.position());

			player.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 2));
			run(server, as + "clear");
			scene.expect(player.getInventory().isEmpty(), "clear in his name");

			run(server, as + "effect give @s minecraft:poison 30");
			scene.expect(player.hasEffect(MobEffects.POISON), "effect give @s in his name");
			run(server, as + "effect clear");
			scene.expect(!player.hasEffect(MobEffects.POISON), "effect clear in his name");

			run(server, as + "kill");
			scene.expect(player.isDeadOrDying(), "kill in his name: he has " + player.getHealth());
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "many")
	public static void aSelectorReachesEveryoneItFindsAndCountsThem(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer one = scene.survivor(1.5, 2.0, 1.5);
		ServerPlayer other = scene.survivor(3.5, 2.0, 3.5);
		Cow cow = scene.cow(1.5, 2.0, 3.5);
		one.addTag(TAG);
		other.addTag(TAG);
		cow.addTag(TAG);
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack server = scene.server(null);
			int poisoned = run(server, "effect give @a[tag=" + TAG + "] minecraft:poison 30");
			scene.expect(poisoned == 2 && one.hasEffect(MobEffects.POISON) && other.hasEffect(MobEffects.POISON),
					"effect give to two players answered " + poisoned);
			int killed = run(server, "kill @e[tag=" + TAG + "]");
			scene.expect(killed == 3 && one.isDeadOrDying() && other.isDeadOrDying() && cow.isDeadOrDying(),
					"kill of two players and a cow answered " + killed);
			scene.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "own")
	public static void aPlayersOwnCommandsReachThem(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		ServerPlayer player = scene.survivor(2.5, 2.0, 2.5);
		helper.runAfterDelay(PAST_SPAWN_GRACE_TICKS, () -> {
			CommandSourceStack own = player.createCommandSourceStack().withPermission(4);

			float whole = player.getHealth();
			scene.expect(run(own, "damage @s 3") == 1 && player.getHealth() == whole - 3.0F, "his own damage");
			scene.expect(run(own, "effect give @s minecraft:poison 30") == 1 && player.hasEffect(MobEffects.POISON),
					"his own effect give");
			player.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 2));
			scene.expect(run(own, "clear") == 2 && player.getInventory().isEmpty(), "his own clear");
			Vec3 above = player.position().add(0.0, 2.0, 0.0);
			scene.expect(run(own, "tp " + coordinates(above)) == 1 && isAt(player, above),
					"his own tp: he is at " + player.position());
			scene.expect(run(own, "kill @s") == 1 && player.isDeadOrDying(), "his own kill: he has " + player.getHealth());
			scene.succeed();
		});
	}

	private static String coordinates(Vec3 at) {
		return plain(at.x) + " " + plain(at.y) + " " + plain(at.z);
	}

	// the tests stand millions of blocks out, and a command reads no 1.2E7
	private static String plain(double number) {
		return BigDecimal.valueOf(number).toPlainString();
	}

	private static boolean isAt(ServerPlayer player, Vec3 at) {
		return player.position().distanceToSqr(at) < 1.0E-6;
	}

	/** @return the command's result, 0 if it failed, -1 if it never ran */
	private static int run(CommandSourceStack sender, String command) {
		int[] answer = {-1};
		sender.getServer().getCommands().performPrefixedCommand(
				sender.withCallback((success, result) -> answer[0] = success ? result : 0), command);
		return answer[0];
	}

	/** Names every command that went wrong, not the first alone. */
	private static final class Scene {
		private final GameTestHelper helper;
		private final WorldHistoryScene history;
		private final List<String> wrong = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			history = new WorldHistoryScene(helper);
			history.floor(2);
		}

		ServerPlayer survivor(double x, double y, double z) {
			ServerPlayer player = history.player(x, y, z);
			player.setGameMode(GameType.SURVIVAL);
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

		/** The console, where that player stands if one is given. */
		CommandSourceStack server(ServerPlayer at) {
			CommandSourceStack source = history.server.createCommandSourceStack().withLevel(history.level).withPermission(4)
					.withSuppressedOutput();
			return at == null ? source : source.withPosition(at.position());
		}

		void expect(boolean holds, String what) {
			if (!holds) {
				wrong.add(what);
			}
		}

		void succeed() {
			helper.assertTrue(wrong.isEmpty(), "Commands that did not do what they say: " + wrong);
			helper.succeed();
		}
	}
}
