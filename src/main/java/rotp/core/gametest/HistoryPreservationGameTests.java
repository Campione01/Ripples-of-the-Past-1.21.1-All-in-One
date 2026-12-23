package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.StandHands;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.fate.ModDataDiff;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HistoryPreservationGameTests {
	private static final String BATCH = "history_preservation_";
	private static final String SAVED_KEEP = "gametest_preservation_kept_data";
	private static final String SAVED_NORMAL = "gametest_preservation_ordinary_data";
	private static final String SAVED_REQUEST = "gametest_preservation_requested_data";
	private static final ResourceLocation LEVEL_KEEP_ID = JojoMod.resLoc("gametest_preserved_level_data");
	private static final ResourceLocation PLAYER_KEEP_ID = JojoMod.resLoc("gametest_preserved_player_data");
	private static final ResourceLocation TRANSIENT_KEEP_ID = JojoMod.resLoc("gametest_preserved_player_live");
	private static final ResourceLocation NORMAL_ID = JojoMod.resLoc("gametest_ordinary_preservation_data");
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_history_preservation");

	private static final AttachmentType<Integer> LEVEL_KEEP = counterType();
	private static final AttachmentType<Integer> PLAYER_KEEP = counterType();
	private static final AttachmentType<Integer> TRANSIENT_KEEP = AttachmentType.builder(() -> 0).build();
	private static final AttachmentType<Integer> NORMAL = counterType();

	private HistoryPreservationGameTests() {}

	@SubscribeEvent
	public static void registerFixtures(RegisterEvent event) {
		if (Boolean.getBoolean("neoforge.gameTestServer")) {
			event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, entries -> {
				entries.register(LEVEL_KEEP_ID, LEVEL_KEEP);
				entries.register(PLAYER_KEEP_ID, PLAYER_KEEP);
				entries.register(TRANSIENT_KEEP_ID, TRANSIENT_KEEP);
				entries.register(NORMAL_ID, NORMAL);
			});
			if (event.getRegistryKey().equals(NeoForgeRegistries.Keys.ATTACHMENT_TYPES)) {
				HistoryPreservation.keepWorldData(SAVED_KEEP, "jojo_ripples:gametest_preserved_level_*");
				HistoryPreservation.keepPlayerAttachments("jojo_ripples:gametest_preserved_player_*");
				FateLedger.registerAttachmentHandler(PLAYER_KEEP_ID, (entity, node) -> entity.setData(PLAYER_KEEP, 99));
			}
		}
	}

	private static AttachmentType<Integer> counterType() {
		return AttachmentType.builder(() -> 0).serialize(Codec.INT).build();
	}

	@GameTest(template = "empty", batch = BATCH + "world", timeoutTicks = 40)
	public static void registeredWorldDataIsNeverCapturedOrReplaced(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		seedWorld(scene);
		var kept = testCounter(level, SAVED_KEEP);
		var session = scene.open(WholeWorldRequest.of(SOURCE, null).keepSavedData(SAVED_REQUEST));
		boolean[] omitted = { false };
		helper.runAfterDelay(1, () -> {
			var sample = ((WholeWorldSessionImpl) session).levels.get(level.dimension());
			omitted[0] = !sample.savedData.containsKey(SAVED_KEEP)
					&& (sample.attachments == null || !sample.attachments.decode().contains(LEVEL_KEEP_ID.toString()));
			changeWorld(level);
			testCounter(level, SAVED_REQUEST).set(2);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			helper.assertTrue(testCounter(level, SAVED_NORMAL).value == 1 && level.getData(NORMAL) == 1
					&& testCounter(level, SAVED_REQUEST).value == 2, "ordinary world data rewinds and the request keep remains");
			helper.assertTrue(omitted[0] && testCounter(level, SAVED_KEEP) == kept && kept.value == 2
					&& level.getData(LEVEL_KEEP) == 2, "registered world data was sampled or rewound");
			helper.assertTrue(HistoryPreservation.isWorldDataKept(scene.server, kept)
					&& !HistoryPreservation.isWorldDataKept(scene.server, testCounter(level, SAVED_NORMAL)),
					"whether a rewind touches it is not known of the saved data itself");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH + "players", timeoutTicks = 50)
	public static void registeredPlayerAttachmentsStayCurrentOnlineAndOffline(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer present = scene.player(1.5, 2, 1.5);
		ServerPlayer absent = scene.player(2.5, 2, 1.5);
		ServerPlayer offline = scene.player(3.5, 2, 1.5);
		for (ServerPlayer player : new ServerPlayer[] { present, absent, offline }) {
			player.setData(PLAYER_KEEP, 1);
			player.setData(NORMAL, 1);
		}
		present.setData(TRANSIENT_KEEP, 1);
		UUID presentId = present.getUUID();
		UUID absentId = absent.getUUID();
		var profile = offline.getGameProfile();
		var mark = scene.open(WholeWorldRequest.of(SOURCE, null));
		helper.runAfterDelay(1, () -> {
			present.setData(PLAYER_KEEP, 2);
			present.setData(TRANSIENT_KEEP, 4);
			absent.removeData(PLAYER_KEEP);
			offline.setData(PLAYER_KEEP, 3);
			for (ServerPlayer player : new ServerPlayer[] { present, absent, offline }) {
				player.setData(NORMAL, 2);
			}
			scene.server.getPlayerList().remove(offline);
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(scene.rewound().playersLater() == 1, "the offline player waits in the pending store");
			PendingWork.worldSaved(scene.server);
			ServerPlayer loaded = scene.login(profile);
			ServerPlayer current = scene.online(presentId);
			ServerPlayer removed = scene.online(absentId);
			helper.assertTrue(current.getData(NORMAL) == 1 && removed.getData(NORMAL) == 1 && loaded.getData(NORMAL) == 1,
					"ordinary online and offline attachments rewind");
			helper.assertTrue(current.getData(PLAYER_KEEP) == 2 && !removed.hasData(PLAYER_KEEP)
					&& loaded.getData(PLAYER_KEEP) == 3 && current.getData(TRANSIENT_KEEP) == 4, "registered player attachment was overwritten or recreated");
			helper.succeed();
		});
	}

	// for an ability that undoes what somebody did, and may have to take that back
	@GameTest(template = "empty", batch = BATCH + "single", timeoutTicks = 20)
	public static void whoIsPutBackKeepsOnlyWhatNoRewindTouches(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(StandProofGameTests.bindTestTag(StandProofGameTests.partItem()));
		ServerPlayer player = scene.player(2.5, 2, 2.5);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = PowerClass.STAND.attachGet(player);
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED && type.summon(player, power), "Setup: could not summon Star Platinum");
		StandEntity stand = power.getSummonedStandEntity();
		Inventory bag = player.getInventory();
		bag.setItem(0, StandProofGameTests.part("given away since"));
		bag.setItem(1, new ItemStack(Items.BREAD, 5));
		stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ARROW, 3));
		player.setData(PLAYER_KEEP, 1);
		EntityStateRestore.Snapshot mark = EntityStateRestore.capture(player);
		StandHands markedHands = StandHands.of(stand);

		ItemStack got = StandProofGameTests.part("got since");
		bag.setItem(0, ItemStack.EMPTY);
		bag.setItem(1, got.copy());
		stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 5));
		player.setData(PLAYER_KEEP, 2);
		player.setData(NORMAL, 2);
		EntityStateRestore.Snapshot now = EntityStateRestore.capture(player);
		StandHands handsNow = StandHands.of(stand);

		List<ItemStack> over = new ArrayList<>(EntityStateRestore.restore(player, mark, ProofItems.STAY));
		over.addAll(markedHands.giveTo(stand, player.registryAccess(), ProofItems.STAY));
		helper.assertTrue(over.isEmpty() && bag.countItem(Items.BREAD) == 5
				&& bag.countItem(StandProofGameTests.partItem()) == 1 && ItemStack.matches(bag.getItem(1), got),
				"the player has " + bag.items.stream().filter(stack -> !stack.isEmpty()).toList() + ", and over is " + over);
		helper.assertTrue(stand.getMainHandItem().is(Items.ARROW) && stand.getMainHandItem().getCount() == 3
				&& player.getData(PLAYER_KEEP) == 2 && !player.hasData(NORMAL), "the Stand holds " + stand.getMainHandItem()
						+ ", kept " + player.getData(PLAYER_KEEP) + ", gained since: " + player.hasData(NORMAL));

		over.addAll(EntityStateRestore.restore(player, now, ProofItems.GO_BACK));
		over.addAll(handsNow.giveTo(stand, player.registryAccess(), ProofItems.GO_BACK));
		helper.assertTrue(over.isEmpty() && bag.getItem(0).isEmpty() && ItemStack.matches(bag.getItem(1), got)
				&& bag.countItem(Items.BREAD) == 0 && stand.getMainHandItem().getCount() == 5 && player.getData(NORMAL) == 2,
				"a step taken back left its marks: " + bag.getItem(0) + ", " + bag.getItem(1) + ", " + stand.getMainHandItem());

		StandHands.EMPTY.giveTo(stand, player.registryAccess(), ProofItems.GO_BACK);
		type.forceUnsummon(player, power);
		List<ItemStack> noHand = markedHands.giveTo(null, player.registryAccess(), ProofItems.STAY);
		helper.assertTrue(stand.getMainHandItem().isEmpty() && noHand.size() == 1 && noHand.getFirst().getCount() == 3,
				"what a Stand held that is no longer out: " + noHand);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH + "chain", timeoutTicks = 55)
	public static void chainUsesTheSamePreservationRules(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		seedWorld(scene);
		ServerPlayer player = scene.player(2.5, 2, 2.5);
		UUID playerId = player.getUUID();
		player.setData(PLAYER_KEEP, 1);
		player.setData(NORMAL, 1);
		var chain = WorldHistory.openChain(scene.server,
				ChainRequest.of(SOURCE, 6, 2).withRange(WholeWorldRequest.Range.ALL_LOADED)).session();
		scene.track(chain);
		helper.runAfterDelay(5, () -> {
			changeWorld(scene.level);
			player.setData(PLAYER_KEEP, 2);
			player.setData(NORMAL, 2);
		});
		boolean[] ran = { false };
		helper.runAfterDelay(9, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			ran[0] = chain.prepareRewind(RewindRequest.EVERYTHING).run();
			var landing = chain.takeLanding();
			if (landing != null) {
				scene.track(landing);
			}
		}));
		helper.runAfterDelay(10, () -> {
			ServerPlayer current = scene.online(playerId);
			helper.assertTrue(ran[0] && testCounter(scene.level, SAVED_NORMAL).value == 1
					&& scene.level.getData(NORMAL) == 1 && current.getData(NORMAL) == 1, "ordinary data rewinds with the chain");
			helper.assertTrue(testCounter(scene.level, SAVED_KEEP).value == 2 && scene.level.getData(LEVEL_KEEP) == 2,
					"chain rewound registered world data");
			helper.assertTrue(current.getData(PLAYER_KEEP) == 2, "chain rewound a registered player attachment");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH + "fate", timeoutTicks = 65)
	public static void fateKeepsRegisteredPlayerAttachmentsOutOfRecordingAndReplay(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(2.5, 2, 2.5);
		player.setGameMode(GameType.SURVIVAL);
		UUID id = player.getUUID();
		String keptId = PLAYER_KEEP_ID.toString();
		String ordinaryId = NORMAL_ID.toString();
		FateRuntime.setModDataFilterForTest(Set.of(keptId, ordinaryId)::contains);
		scene.afterTest(() -> FateRuntime.setModDataFilterForTest(null));
		player.setData(PLAYER_KEEP, 1);
		player.setData(NORMAL, 1);
		var recording = FateLedger.record(scene.server, new LedgerRequest(SOURCE, null, null)).orElseThrow();
		scene.afterTest(recording::close);
		helper.runAfterDelay(9, () -> {
			player.setData(PLAYER_KEEP, 2);
			player.setData(NORMAL, 2);
		});
		helper.runAfterDelay(19, () -> {
			var recorded = recording.cut().nodes().stream().filter(node -> node.kind().equals(FateKinds.MOD_DATA)).toList();
			helper.assertTrue(recorded.stream().anyMatch(node -> node.payload().getString("Attachment").equals(ordinaryId)),
					"ordinary player attachment is recorded");
			boolean excluded = recorded.stream().noneMatch(node -> node.payload().getString("Attachment").equals(keptId));
			player.setData(PLAYER_KEEP, 3);
			player.setData(NORMAL, 3);
			var replay = Ledger.builder(SOURCE)
					.node(FateKinds.MOD_DATA, id, 2, patch(ordinaryId), null)
					.node(FateKinds.MOD_DATA, id, 2, patch(keptId), null)
					.build();
			var echo = FateLedger.record(scene.server, new LedgerRequest(SOURCE, null, null)).orElseThrow();
			scene.afterTest(echo::close);
			boolean typedRefused = !FateLedger.node(scene.server, FateKinds.MOD_DATA, id, patch(keptId), null);
			var fate = FateLedger.apply(scene.server, replay, ApplyRequest.plain()).orElseThrow();
			scene.afterTest(() -> fate.end(SOURCE));
			scene.when(() -> !fate.running(), 18, "both fate nodes become due", () -> {
				helper.assertTrue(player.getData(NORMAL) == 5, "ordinary player attachment is replayed");
				boolean notReRecorded = echo.cut().nodes().stream().noneMatch(node -> node.kind().equals(FateKinds.MOD_DATA)
						&& node.payload().getString("Attachment").equals(keptId));
				helper.assertTrue(excluded && typedRefused && notReRecorded && player.getData(PLAYER_KEEP) == 3,
						"registered player attachment entered the fate ledger or was replayed");
				helper.succeed();
			});
		});
	}

	private static CompoundTag patch(String id) {
		CompoundTag tag = new CompoundTag();
		CompoundTag change = new CompoundTag();
		change.put(ModDataDiff.encode(ModDataDiff.WHOLE), IntTag.valueOf(5));
		tag.putString("Attachment", id);
		tag.put("Set", change);
		return tag;
	}

	private static void seedWorld(WorldHistoryScene scene) {
		ServerLevel level = scene.level;
		level.setData(LEVEL_KEEP, 1);
		level.setData(NORMAL, 1);
		for (String name : new String[] { SAVED_KEEP, SAVED_NORMAL, SAVED_REQUEST }) {
			testCounter(level, name).set(1);
		}
		scene.afterTest(() -> {
			level.removeData(LEVEL_KEEP);
			level.removeData(NORMAL);
		});
	}

	private static void changeWorld(ServerLevel level) {
		level.setData(LEVEL_KEEP, 2);
		level.setData(NORMAL, 2);
		testCounter(level, SAVED_KEEP).set(2);
		testCounter(level, SAVED_NORMAL).set(2);
	}

	private static TestCounter testCounter(ServerLevel level, String name) {
		return level.getDataStorage().computeIfAbsent(TestCounter.FACTORY, name);
	}

	private static final class TestCounter extends SavedData {
		static final Factory<TestCounter> FACTORY = new Factory<>(TestCounter::new, TestCounter::load);
		int value;

		private static TestCounter load(CompoundTag tag, HolderLookup.Provider registries) {
			TestCounter counter = new TestCounter();
			counter.value = tag.getInt("value");
			return counter;
		}

		void set(int value) {
			this.value = value;
			setDirty();
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			tag.putInt("value", value);
			return tag;
		}
	}
}
