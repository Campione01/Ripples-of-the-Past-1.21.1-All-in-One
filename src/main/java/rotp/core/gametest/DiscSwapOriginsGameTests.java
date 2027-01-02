package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.history.RewindRequest;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiscSwapOriginsGameTests {
	private final WorldHistoryScene scene;
	private final GameTestHelper helper;
	private final ServerPlayer reader;
	private final ServerPlayer keeper;
	private final LivingEntity wearer;
	private final ItemStack incoming = StandDiscItem.withStand(new StandInstance(ModStands.THE_WORLD.get()));
	private UUID outgoing;

	@GameTest(template = "empty", timeoutTicks = 50, batch = "jojo_ripples_disc_swap_player")
	public static void tradingAwayTheOldStandDoesNotCostTheDiscUsedOnThePlayer(GameTestHelper helper) {
		new DiscSwapOriginsGameTests(helper, false).swap();
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = "jojo_ripples_disc_swap_mob")
	public static void tradingAwayTheOldStandDoesNotCostTheDiscUsedOnTheMob(GameTestHelper helper) {
		new DiscSwapOriginsGameTests(helper, true).swap();
	}

	private DiscSwapOriginsGameTests(GameTestHelper helper, boolean mob) {
		this.helper = helper;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		reader = scene.player(1.5, 2, 1.5);
		keeper = scene.player(4.5, 2, 1.5);
		reader.setGameMode(GameType.SURVIVAL);
		keeper.setGameMode(GameType.SURVIVAL);
		if (mob) {
			var dummy = helper.spawnWithNoFreeWill(ModEntityTypes.CHARACTER.get(), 1, 2, 3);
			dummy.setDummyFlag(MobSpawnType.COMMAND);
			wearer = dummy;
		}
		else wearer = reader;
		StandHolders holders = StandHolders.get(scene.server);
		List<String> before = holders.discRecords();
		scene.afterTest(() -> holders.discRecords().stream().filter(record -> !before.contains(record)).toList()
				.forEach(holders::removeDiscRecord));
		PowerClass.STAND.attachGet(wearer).setStand(ModStands.HIEROPHANT_GREEN.get());
		StandDiscItem.markPutOut(reader, incoming);
		reader.setItemInHand(InteractionHand.MAIN_HAND, incoming.copy());
	}

	private void swap() {
		count("at the mark", 1, 0, 0);
		var mark = WorldHistorySquareGameTests.open(scene, "disc_swap");
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(PowerClass.STAND.attachGet(wearer).getPowerType() == ModStands.HIEROPHANT_GREEN.get(),
					"the old Stand is missing at the mark");
			var hand = InteractionHand.MAIN_HAND;
			var result = wearer == reader ? reader.gameMode.useItem(reader, scene.level, reader.getMainHandItem(), hand)
					: reader.interactOn(wearer, hand);
			helper.assertTrue(result.consumesAction()
					&& PowerClass.STAND.attachGet(wearer).getPowerType() == ModStands.THE_WORLD.get(),
					"the disc did not replace the Stand");
			count("after the swap", 0, 0, 1);
			ItemEntity drop = loose().getFirst();
			outgoing = StandDiscItem.discId(drop.getItem());
			helper.assertTrue(drop.getOwner() == null && reader.getUUID().equals(drop.getTarget()) && outgoing != null
					&& ModStands.HIEROPHANT_GREEN.getId().equals(StandDiscItem.getStandInstance(drop.getItem()).getStandId()),
					"the old Stand must fall out for the reader without a thrower");
		});
		helper.runAfterDelay(4, () -> {
			pickUp(reader);
			count("once collected", 1, 0, 0);
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(reader.drop(false), "the reader could not hand the old disc on");
			count("thrown to the keeper", 0, 0, 1);
			helper.assertTrue(loose().getFirst().getOwner() == reader, "the deliberate throw must name the reader");
		});
		helper.runAfterDelay(8, () -> {
			pickUp(keeper);
			count("before zero", 0, 1, 0);
		});
		helper.runAfterDelay(10, () -> scene.rewind(mark,
				RewindRequest.EVERYTHING.leaving(keeper.getUUID()).withoutWhatOthersGot()));
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(scene.rewound().playersRestored() == 1 && scene.online(keeper.getUUID()) == keeper,
					"only the reader should go back among the players");
			count("after zero", 1, 1, 0);
			ServerPlayer back = scene.online(reader.getUUID());
			var restored = (LivingEntity) scene.level.getEntity(wearer.getUUID());
			helper.assertTrue(restored != null && !PowerClass.STAND.attachGet(restored).hasPower()
					&& !PowerClass.STAND.attachGet(back).hasPower() && !PowerClass.STAND.attachGet(keeper).hasPower(),
					"both Stands must be on discs");
			var records = StandHolders.get(scene.server).standsByDisc();
			helper.assertTrue(StandDiscItem.discId(incoming).equals(StandDiscItem.discId(back.getMainHandItem()))
					&& outgoing.equals(StandDiscItem.discId(keeper.getMainHandItem()))
					&& StandDiscItem.getStandInstance(back.getMainHandItem()).getStandType() == ModStands.THE_WORLD.get()
					&& StandDiscItem.getStandInstance(keeper.getMainHandItem()).getStandType() == ModStands.HIEROPHANT_GREEN.get()
					&& ModStands.THE_WORLD.getId().equals(records.get(StandDiscItem.discId(incoming)))
					&& ModStands.HIEROPHANT_GREEN.getId().equals(records.get(outgoing)), "wrong discs or records after zero");
			helper.succeed();
		});
	}

	private void pickUp(ServerPlayer player) {
		ItemEntity drop = loose().getFirst();
		drop.setPos(player.position());
		drop.setNoPickUpDelay();
		drop.playerTouch(player);
		helper.assertTrue(outgoing.equals(StandDiscItem.discId(player.getMainHandItem())), "the wrong disc was picked up");
	}

	private List<ItemEntity> loose() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.at(2, 2, 2)).inflate(16),
				item -> item.isAlive() && item.getItem().is(ModItems.STAND_DISC.get()));
	}

	private static int carried(ServerPlayer player) {
		return player.getInventory().countItem(ModItems.STAND_DISC.get())
				+ player.getEnderChestInventory().countItem(ModItems.STAND_DISC.get());
	}

	private void count(String when, int withReader, int withKeeper, int out) {
		var found = List.of(carried(scene.online(reader.getUUID())), carried(keeper), loose().size());
		helper.assertValueEqual(found, List.of(withReader, withKeeper, out), "discs with reader, keeper and on ground " + when);
	}
}
