package rotp.core.gametest;

import java.util.List;

import rotp.core.ServerSavedData;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsGame;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;
import rotp.core.impl.npc.rps.RockPaperScissorsKidEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.TempleMapTradeHandler;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Advancements whose condition had come away from the 1.16.5 file and from what their own text says. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OriginalAdvancementConditionsGameTests {
	private static final String BATCH = "rotp_original_advancement_conditions";
	private static final String WITHOUT_A_STAND = "no_stand_kill_stand";
	private static final String WITH_A_STAND = "stand_kill_stand";

	private OriginalAdvancementConditionsGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aStandUsersDeathCountsByTheKillersOwnStand(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer plain = scene.player(0.5, 2.0, 0.5);
		ServerPlayer standUser = scene.player(3.5, 2.0, 0.5);
		giveStand(helper, standUser, ModStands.STAR_PLATINUM.get());

		kill(helper, plain, helper.spawn(EntityType.COW, new BlockPos(1, 2, 3)));
		helper.assertTrue(!has(plain, WITHOUT_A_STAND), "Killing a cow without a Stand counted as defeating a Stand user");

		kill(helper, plain, standUserCow(helper));
		helper.assertTrue(has(plain, WITHOUT_A_STAND) && !has(plain, WITH_A_STAND),
				"A killer without a Stand has " + WITHOUT_A_STAND + " " + has(plain, WITHOUT_A_STAND)
						+ " and " + WITH_A_STAND + " " + has(plain, WITH_A_STAND));

		kill(helper, standUser, standUserCow(helper));
		helper.assertTrue(!has(standUser, WITHOUT_A_STAND) && has(standUser, WITH_A_STAND),
				"A killer with a Stand has " + WITHOUT_A_STAND + " " + has(standUser, WITHOUT_A_STAND)
						+ " and " + WITH_A_STAND + " " + has(standUser, WITH_A_STAND));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void anyOneOfTheThreeMapsIsRipplesOfAdventure(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		for (String structure : List.of(TempleMapTradeHandler.METEORITE, TempleMapTradeHandler.HAMON_TEMPLE,
				TempleMapTradeHandler.PILLARMAN_TEMPLE)) {
			ServerPlayer buyer = scene.player(1.5, 2.0, 1.5);
			TempleMapTradeHandler.onTradeTaken(buyer, new ItemStack(Items.FILLED_MAP));
			helper.assertTrue(!has(buyer, "buy_map"), "An ordinary map granted buy_map");
			ItemStack map = new ItemStack(Items.FILLED_MAP);
			CustomData.update(DataComponents.CUSTOM_DATA, map, tag -> tag.putString("JojoStructure", structure));
			TempleMapTradeHandler.onTradeTaken(buyer, map);
			helper.assertTrue(has(buyer, "buy_map"), "Buying only the map to " + structure + " did not grant buy_map");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void fullBreathingTrainingIsALevelAndNotATimeServed(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		PlayerPower power = hamonUser(player);
		HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
		hamon.setTrainingTicks(24000 * 100);
		hamon.setBreathingLevel(5.0F);
		hamon.breathingTrainingDay(player);
		helper.assertTrue(hamon.getBreathingLevel() < 10.0F && !has(player, "hamon_max_training"),
				"A Hamon user of 100 days at breathing level " + hamon.getBreathingLevel() + " got hamon_max_training");
		hamon.setBreathingLevel(HamonData.MAX_BREATHING_LEVEL - 0.5F);
		hamon.tick(power);
		helper.assertTrue(!has(player, "hamon_max_training"), "Half a level short of the maximum granted hamon_max_training");
		hamon.setBreathingLevel(HamonData.MAX_BREATHING_LEVEL);
		hamon.tick(power);
		helper.assertTrue(has(player, "hamon_max_training"), "Reaching the maximum breathing level did not grant hamon_max_training");

		ServerPlayer returning = scene.player(3.5, 2.0, 1.5);
		hamonUser(returning);
		PlayerPower.getPowerData(returning, ModPlayerPowers.HAMON).orElseThrow().setBreathingLevel(HamonData.MAX_BREATHING_LEVEL);
		EventHooks.firePlayerLoggedIn(returning);
		helper.assertTrue(has(returning, "hamon_max_training"),
				"Logging in with the maximum breathing level did not grant hamon_max_training");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLostGameCountsOnlyWhenTheStandIsLostWithIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer withoutStand = scene.player(0.5, 2.0, 1.5);
		ServerPlayer withStand = scene.player(3.5, 2.0, 1.5);
		giveStand(helper, withStand, ModStands.STAR_PLATINUM.get());
		RockPaperScissorsKidEntity kid = helper.spawn(ModEntityTypes.RPS_KID.get(), new BlockPos(2, 2, 2));
		StandPower kidPower = PowerClass.STAND.attachGet(kid);
		kidPower.setStand(ModStands.BOY_II_MAN.get());
		ServerSavedData data = ServerSavedData.get(scene.server);
		scene.afterTest(() -> {
			data.rpsPvpGames.remove(withoutStand.getUUID());
			data.rpsPvpGames.remove(withStand.getUUID());
		});

		loseMatch(helper, data, kid, withoutStand);
		helper.assertTrue(!has(withoutStand, "stand_lost_rps"), "A player who had no Stand to lose got stand_lost_rps");
		loseMatch(helper, data, kid, withStand);
		helper.assertTrue(!StandPower.get(withStand).hasPower(), "fixture: the kid did not take the Stand");
		helper.assertTrue(has(withStand, "stand_lost_rps"), "Losing the game and the Stand did not grant stand_lost_rps");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aSledgehammerDestroysAStoneMaskForGood(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		for (Block mask : List.of(ModBlocks.STONE_MASK.get(), ModBlocks.AJA_STONE_MASK.get())) {
			ServerPlayer pickaxe = breaksMask(helper, scene, mask, new ItemStack(Items.IRON_PICKAXE));
			helper.assertTrue(!has(pickaxe, "destroy_stone_mask"), "A pickaxe granted destroy_stone_mask at " + mask);
			ServerPlayer hammer = breaksMask(helper, scene, mask, new ItemStack(ModItems.SLEDGEHAMMER.get()));
			helper.assertTrue(has(hammer, "destroy_stone_mask"), "A sledgehammer did not grant destroy_stone_mask at " + mask);
			helper.assertTrue(scene.itemsAround() == 0, "The destroyed " + mask + " left something to pick up");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void showingResolveGivesItsExperience(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		int before = player.totalExperience;
		player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200));
		helper.assertTrue(has(player, "resolve") && player.totalExperience - before == 100,
				"Resolve granted its advancement " + has(player, "resolve") + " with " + (player.totalExperience - before)
						+ " experience, 100 in 1.16.5");
		helper.succeed();
	}

	private static ServerPlayer breaksMask(GameTestHelper helper, WorldHistoryScene scene, Block mask, ItemStack tool) {
		ServerPlayer player = scene.player(1.5, 2.0, 0.5);
		player.setGameMode(GameType.SURVIVAL);
		player.setItemInHand(InteractionHand.MAIN_HAND, tool);
		BlockPos pos = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(pos, mask.defaultBlockState());
		helper.assertTrue(scene.level.getBlockState(pos).is(mask), "fixture: the mask does not lie on the floor");
		player.gameMode.destroyBlock(pos);
		helper.assertTrue(scene.level.getBlockState(pos).isAir(), "fixture: the mask was not broken");
		return player;
	}

	private static void loseMatch(GameTestHelper helper, ServerSavedData data, RockPaperScissorsKidEntity kid, ServerPlayer player) {
		kid.mobInteract(player, InteractionHand.MAIN_HAND);
		RockPaperScissorsGame game = data.rpsPvpGames.get(player.getUUID());
		helper.assertTrue(game != null && game.opponent().equals(kid.getUUID()), "fixture: no game with the kid");
		for (int round = 0; round < RockPaperScissorsGame.WINS_NEEDED; round++) {
			game.setOpponentThoughts(Pick.ROCK);
			ClRPSGameInputPacket.handleOnServer(player, ClRPSGameInputPacket.pick(Pick.SCISSORS));
		}
		helper.assertTrue(game.opponentWonMatch(), "fixture: the kid did not win");
	}

	private static Cow standUserCow(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityType.COW, new BlockPos(1, 2, 3));
		StandPower power = PowerClass.STAND.attachGet(cow);
		power.setStand(ModStands.MAGICIANS_RED.get());
		helper.assertTrue(power.hasPower(), "fixture: the cow got no Stand");
		return cow;
	}

	private static void kill(GameTestHelper helper, ServerPlayer killer, Cow victim) {
		victim.hurt(helper.getLevel().damageSources().playerAttack(killer), 1000.0F);
		helper.assertTrue(victim.isDeadOrDying(), "fixture: the victim survived");
		victim.discard();
	}

	private static PlayerPower hamonUser(ServerPlayer player) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
		power.setPowerType(ModPlayerPowers.HAMON.get());
		return power;
	}

	private static void giveStand(GameTestHelper helper, ServerPlayer player, StandType type) {
		helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player), new StandInstance(type)).applied(),
				"fixture: could not give " + type.getId());
	}

	private static boolean has(ServerPlayer player, String name) {
		AdvancementHolder advancement = player.server.getAdvancements().get(JojoMod.resLoc("jojo/" + name));
		if (advancement == null) {
			throw new IllegalStateException("Missing advancement jojo/" + name);
		}
		return player.getAdvancements().getOrStartProgress(advancement).isDone();
	}
}
