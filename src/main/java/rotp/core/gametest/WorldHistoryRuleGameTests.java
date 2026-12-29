package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrPowerStandInstancePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.util.constants.EntityEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service's whole-world rewind beside time stops (the rules Mandom's rewind already follows), what
 * an add-on's participant is asked, and what a rewind does about Stands and about a player who is dead.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryRuleGameTests {
	private static final String BATCH = "jojo_ripples_world_history_";
	private static final PowerSkillUnlocks.Owner UNLOCKS = PowerSkillUnlocks.register(JojoMod.resLoc("world_history_gametest"));
	// apart from the ids the core's other time stop tests use
	private static int nextStopId = -8_410_000;
	private static final String EXEMPT_STOPPER = "jojo_ripples.gametest.world_history_exempt_stopper";

	static {
		TimeImmunities.register(JojoMod.resLoc("gametest_world_history_stopper"), (entity, question, point, rewinder) ->
				question == TimeImmunities.Question.EXEMPT_FROM_REWIND && entity.getTags().contains(EXEMPT_STOPPER)
						&& rewinder.source().equals(JojoMod.resLoc("gametest_kept_up_stop")));
	}

	private WorldHistoryRuleGameTests() {}

	// A stop that began before the mark goes on over the rewind, and what it holds frozen is left exactly as it is,
	// creature or player; blocks are held by no stop. A stop that began after the mark ends with the rewind (rule G1).
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.HELD_TIME_STOP_WORLD_HISTORY)
	public static void whatAStopThatGoesOnHoldsIsLeftAndALaterStopEnds(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig held = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 3));
		held.setNoGravity(true);
		held.setNoAi(true);
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		UUID playerId = player.getUUID();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		BlockPos placed = scene.at(3, 2, 1);
		ChunkPos cell = new ChunkPos(scene.at(2, 2, 2));
		GameTestTimeStops.Held before = GameTestTimeStops.hold(helper, cell, 2, 200);
		GameTestTimeStops.Held[] after = new GameTestTimeStops.Held[1];
		WholeWorldSession[] session = new WholeWorldSession[1];

		// the mark comes two ticks after the first stop, so that the stop began before it by any count
		helper.runAfterDelay(2, () -> session[0] = scene.open("time_stop"));
		helper.runAfterDelay(3, () -> {
			held.setCustomName(Component.literal("after"));
			player.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
			scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
			after[0] = GameTestTimeStops.hold(helper, cell, 2, 200);
		});
		helper.runAfterDelay(4, () -> {
			helper.assertTrue(before.isActive() && after[0].isActive(), "Fixture: both stops run before the rewind");
			scene.rewind(session[0], RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(5, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(scene.level.getEntity(held.getUUID()) == held && held.hasCustomName(),
					"a creature frozen by a stop that goes on keeps its object and what it became");
			helper.assertTrue(scene.online(playerId) == player && player.getInventory().getItem(0).is(Items.DIRT),
					"a player frozen by a stop that goes on keeps his object and his items");
			helper.assertTrue(scene.level.getBlockState(placed).isAir(), "a block is held by no stop: it goes back");
			helper.assertTrue(before.isActive(), "the stop that began before the mark goes on");
			helper.assertTrue(!after[0].isActive(), "the stop that began after the mark ended with the rewind");
			helper.assertTrue(summary.entitiesLeft() >= 1 && summary.playersRestored() == 0 && summary.blocksRestored() == 1,
					"an entity left, no player restored, one block written back: " + summary);
			helper.succeed();
		});
	}

	// A participant is asked at the mark, puts its own state back at the start of a rewind, is told of each restored
	// player once he holds the mark's data, and its inverse runs when the rewind is taken back.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "participant")
	public static void aParticipantPutsItsStateBackAndIsUndoneWithTheRewind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		ResourceLocation id = JojoMod.resLoc("gametest_participant");
		// the participant's own state, kept in memory where the core cannot see it
		int[] value = { 3 };
		List<String> calls = new ArrayList<>();
		HistoryParticipant participant = new HistoryParticipant() {
			@Override
			public ResourceLocation id() {
				return id;
			}

			private boolean concerns(HistorySession session) {
				return session.source().equals(id);
			}

			@Override
			@Nullable
			public CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
				if (!concerns(session)) {
					return null;
				}
				calls.add("mark");
				CompoundTag tag = new CompoundTag();
				tag.putInt("value", value[0]);
				return tag;
			}

			@Override
			@Nullable
			public Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
					RewindRequest request) {
				if (!concerns(session) || marked == null) {
					return null;
				}
				int was = value[0];
				value[0] = marked.getInt("value");
				calls.add("restore");
				return () -> {
					value[0] = was;
					calls.add("inverse");
				};
			}

			@Override
			public void afterPlayerRestored(ServerPlayer restored, HistorySession session, RewindRequest request) {
				if (concerns(session)) {
					calls.add("player holds " + restored.getInventory().getItem(0).getCount() + " "
							+ (restored.getInventory().getItem(0).is(Items.DIAMOND) ? "diamonds" : "of something else"));
				}
			}
		};
		HistoryParticipants.register(participant);
		scene.afterTest(() -> HistoryParticipants.unregister(id));
		WholeWorldSession session = scene.open("participant");

		helper.runAfterDelay(1, () -> {
			helper.assertTrue(calls.equals(List.of("mark")), "the participant was asked once at the mark: " + calls);
			value[0] = 9;
			player.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
		});
		helper.runAfterDelay(2, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
			AtomicRollbackJournal.apply(List.of(rewind.asJournalEntry("gametest.rewind"),
					AtomicRollbackJournal.entry("gametest.fails", () -> {
						throw new IllegalStateException("a later step of the caller fails");
					}, () -> {})));
			rewind.commit();
		}));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(calls.equals(List.of("mark", "restore", "player holds 7 diamonds", "inverse")),
					"restored first, told of the player with the mark's items, undone when the rewind was taken back: " + calls);
			helper.assertTrue(value[0] == 9, "the inverse put the participant's state back: " + value[0]);
			calls.clear();
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			helper.assertTrue(calls.equals(List.of("restore", "player holds 7 diamonds")),
					"a rewind that stands asks it once and runs no inverse: " + calls);
			helper.assertTrue(value[0] == 3, "the participant's state is the mark's: " + value[0]);
			helper.succeed();
		});
	}

	// Who keeps a stop up that goes on over the rewind is left as he is: the stop knows him by his entity, and one
	// created from the mark's data would be another. What the rewind brings back into that stop is frozen at once and
	// has its own AI again when the stop ends. A stop begun after the mark goes on too if its user is exempt from the rewind.
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.KEPT_UP_TIME_STOP_WORLD_HISTORY)
	public static void whoKeepsAStopUpIsLeftAndWhatReturnsIntoItIsFrozen(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerLevel level = scene.level;
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		Cow keeper = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
		keeper.setNoGravity(true);
		keeper.addTag(EXEMPT_STOPPER);
		StandPower power = give(helper, keeper, standType(helper, "the_world"));
		power.setResolveLevel(power.getMaxResolveLevel());
		UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
		helper.assertTrue(power.isAbilityUnlocked(TimeStopLearning.TIME_STOP), "Fixture: the keeper's time stop is unlocked");
		// he moves in his own stopped time, so no stop holds him: only keeping it up leaves him to the rewind
		keeper.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 400, 0, false, false, true));
		Pig victim = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
		victim.setNoGravity(true);
		UUID victimId = victim.getUUID();
		int stop = nextStopId--;
		int later = nextStopId--;
		ChunkPos cell = new ChunkPos(scene.at(2, 2, 2));
		keepUpStop(helper, state, stop, cell, keeper);
		helper.assertTrue(!state.shouldFreeze(keeper) && state.shouldFreeze(victim),
				"Fixture: the keeper moves in the stop and the pig is frozen by it");
		WholeWorldSession[] session = new WholeWorldSession[1];
		Entity[] back = new Entity[1];

		// the mark comes two ticks after the stop, so that the stop began before it by any count
		helper.runAfterDelay(2, () -> session[0] = scene.open("kept_up_stop"));
		helper.runAfterDelay(3, () -> {
			keeper.setCustomName(Component.literal("after"));
			victim.remove(Entity.RemovalReason.KILLED);
		});
		helper.runAfterDelay(4, () -> {
			helper.assertTrue(runs(state, stop), "Fixture: the stop runs before the rewind");
			scene.rewind(session[0], RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(5, () -> {
			scene.rewound();
			helper.assertTrue(level.getEntity(keeper.getUUID()) == keeper && keeper.hasCustomName(),
					"who keeps a stop up that goes on keeps his object and what he became");
			back[0] = level.getEntity(victimId);
			helper.assertTrue(back[0] instanceof Pig && back[0] != victim && back[0].isAlive(),
					"the pig that died in the stop lives again");
			helper.assertTrue(state.shouldFreeze(back[0]) && ((Pig) back[0]).isNoAi(), "frozen by the stop it returned into");
		});
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(runs(state, stop), "the stop goes on: who keeps it up is still the entity it knows");
			state.removeInstance(stop);
			helper.assertTrue(!((Pig) back[0]).isNoAi() && !back[0].hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
					"when the stop ends the pig has the AI it had before the stop");
			keepUpStop(helper, state, later, cell, keeper);
			back[0].setCustomName(Component.literal("after"));
			scene.rewind(session[0], RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(9, () -> {
			scene.rewound();
			helper.assertTrue(runs(state, later), "the stop that somebody exempt began after the mark ended with the rewind");
			helper.assertTrue(level.getEntity(victimId) == back[0] && back[0].hasCustomName(),
					"the rewind did not leave what that stop holds as it is");
			state.removeInstance(later);
			helper.succeed();
		});
	}

	// A stop its user keeps up, as an ability starts one; it goes however the test ends.
	private static void keepUpStop(GameTestHelper helper, TimeStopState state, int id, ChunkPos center, LivingEntity user) {
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { state.removeInstance(id); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { state.removeInstance(id); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { state.removeInstance(id); }
		});
		helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(id, 200, 200, center, 2, user.getId(),
				"jojo_ripples_game_test_world_history")), "Fixture: the time stop was not admitted");
	}

	private static boolean runs(TimeStopState state, int id) {
		return state.getInstance(id).map(TimeStopState.Instance::isActive).orElse(false);
	}

	// A Stand that is out is a manifestation of its user, not saved data: the rewind calls it back before it replaces
	// the user, and afterwards it is out if it was out at the mark, whatever was done with it since.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "stands_out")
	public static void aStandIsOutAfterTheRewindIfItWasOutAtTheMark(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer stays = scene.player(1.5, 2.0, 1.5);
		ServerPlayer putsAway = scene.player(3.5, 2.0, 1.5);
		ServerPlayer callsOut = scene.player(2.5, 2.0, 3.5);
		keepStandRecords(scene, stays.getUUID(), putsAway.getUUID(), callsOut.getUUID());
		StandPower staysPower = give(helper, stays, standType(helper, "star_platinum"));
		StandPower putsAwayPower = give(helper, putsAway, standType(helper, "hierophant_green"));
		StandPower callsOutPower = give(helper, callsOut, standType(helper, "magicians_red"));
		StandEntity outBefore = callOut(helper, stays, staysPower);
		callOut(helper, putsAway, putsAwayPower);
		stays.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("stands_out");
		StandEntity[] late = new StandEntity[1];

		helper.runAfterDelay(1, () -> {
			stays.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
			// at once, as a skill or a rule puts a Stand away; its user's own key lets it fade over some ticks
			putsAwayPower.getPowerType().forceUnsummon(putsAway, putsAwayPower);
			late[0] = callOut(helper, callsOut, callsOutPower);
			helper.assertTrue(staysPower.isSummoned() && !putsAwayPower.isSummoned(),
					"Fixture: one Stand is still out and one was put away");
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer staysNow = scene.online(stays.getUUID());
			helper.assertTrue(staysNow != null && staysNow != stays && staysNow.getInventory().getItem(0).is(Items.DIAMOND),
					"the user is a new player object with the mark's items");
			StandPower staysNowPower = StandPower.get(staysNow);
			StandEntity outNow = staysNowPower.getSummonedStandEntity();
			helper.assertTrue(outBefore.isRemoved(), "the Stand that was out was called back before its user was replaced");
			helper.assertTrue(staysNowPower.isSummoned() && outNow != null && outNow != outBefore && outNow.isAlive()
					&& outNow.getUser() == staysNow, "and is out again, called out by the user's new object");
			helper.assertTrue(StandPower.get(scene.online(putsAway.getUUID())).isSummoned(),
					"a Stand that was put away since the mark is out again");
			helper.assertTrue(!StandPower.get(scene.online(callsOut.getUUID())).isSummoned() && late[0].isRemoved(),
					"a Stand that was called out since the mark is away again");
			helper.succeed();
		});
	}

	// A player who is dead at the rewind lives again with what he held at the mark, and what he dropped is gone. His
	// client is sent a respawn, which is what takes a client off its death screen; no client runs here to show it.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "dead_player")
	public static void aPlayerWhoIsDeadAtTheRewindLivesAgain(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID uuid = player.getUUID();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("dead_player");
		List<ItemEntity> dropped = new ArrayList<>();

		helper.runAfterDelay(1, () -> {
			List<ItemEntity> before = scene.level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4.0));
			player.kill();
			dropped.addAll(scene.level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4.0)));
			dropped.removeAll(before);
			helper.assertTrue(player.isDeadOrDying() && player.getInventory().isEmpty() && !dropped.isEmpty(),
					"Fixture: he died and dropped what he held: " + dropped);
		});
		helper.runAfterDelay(2, () -> {
			scene.sentToPlayers.clear();
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			ServerPlayer now = scene.online(uuid);
			helper.assertTrue(now != null && now != player && now.isAlive() && now.deathTime == 0
					&& now.getHealth() == now.getMaxHealth(), "he is a new player object, alive and at the mark's health");
			ItemStack first = now.getInventory().getItem(0);
			helper.assertTrue(first.is(Items.DIAMOND) && first.getCount() == 7, "he holds what he held at the mark: " + first);
			helper.assertTrue(dropped.stream().allMatch(item -> item.isRemoved() && scene.level.getEntity(item.getUUID()) == null),
					"what he dropped as he died is gone: " + dropped);
			helper.assertTrue(scene.sentToPlayers.stream().anyMatch(packet -> packet instanceof ClientboundRespawnPacket),
					"his client was sent a respawn");
			helper.assertTrue(summary.playersRestored() == 1, "one player was restored: " + summary.playersRestored());
			helper.succeed();
		});
	}

	// The records of who holds which Stand (the taken count and the uniqueness rules' registry) follow the players'
	// data after a rewind. They went back to the mark with the world's saved data, which is right for the player the
	// rewind put back and wrong for whom it left alone: they are recorded with the Stand they hold now, and so is one
	// who has left the server since.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "stand_records")
	public static void theStandRecordsSayWhatEachPlayerHoldsAfterARewind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		MinecraftServer server = scene.server;
		ServerPlayer rewound = scene.player(1.5, 2.0, 1.5);
		ServerPlayer left = scene.player(3.5, 2.0, 3.5);
		ServerPlayer away = scene.player(2.5, 2.0, 3.5);
		UUID rewoundId = rewound.getUUID();
		UUID leftId = left.getUUID();
		UUID awayId = away.getUUID();
		keepStandRecords(scene, rewoundId, leftId, awayId);
		StandType atMark = standType(helper, "star_platinum");
		StandType leftAtMark = standType(helper, "hierophant_green");
		StandType later = standType(helper, "magicians_red");
		StandType leftLater = standType(helper, "silver_chariot");
		StandType awayLater = standType(helper, "the_world");
		give(helper, rewound, atMark);
		give(helper, left, leftAtMark);
		give(helper, away, standType(helper, "crazy_diamond"));
		WholeWorldSession session = scene.open("stand_records");

		helper.runAfterDelay(1, () -> {
			give(helper, rewound, later);
			give(helper, left, leftLater);
			give(helper, away, awayLater);
			server.getPlayerList().remove(away);
			helper.assertTrue(later.getId().equals(inRegistry(server, rewoundId))
					&& leftLater.getId().equals(StandHolders.get(server).getHeld(leftId)),
					"Fixture: the records follow a change of Stand");
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING.leaving(leftId, awayId)));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer now = scene.online(rewoundId);
			helper.assertTrue(now != null && now != rewound && StandPower.get(now).getPowerType() == atMark,
					"the player the rewind put back holds his Stand of the mark");
			helper.assertTrue(scene.online(leftId) == left && StandPower.get(left).getPowerType() == leftLater,
					"the player it left alone holds the Stand he got since");
			helper.assertTrue(atMark.getId().equals(inRegistry(server, rewoundId))
					&& atMark.getId().equals(StandHolders.get(server).getHeld(rewoundId)),
					"the first is recorded with the mark's Stand: " + inRegistry(server, rewoundId) + ", "
							+ StandHolders.get(server).getHeld(rewoundId));
			helper.assertTrue(leftLater.getId().equals(inRegistry(server, leftId))
					&& leftLater.getId().equals(StandHolders.get(server).getHeld(leftId)),
					"the second with the Stand he holds, not the one the saved records went back to: "
							+ inRegistry(server, leftId) + ", " + StandHolders.get(server).getHeld(leftId));
			helper.assertTrue(scene.online(awayId) == null && awayLater.getId().equals(inRegistry(server, awayId))
					&& awayLater.getId().equals(StandHolders.get(server).getHeld(awayId)),
					"and so is the one who is away: " + inRegistry(server, awayId) + ", "
							+ StandHolders.get(server).getHeld(awayId));
			helper.succeed();
		});
	}

	// The rewind loads its player by a respawn, so his client gets a new player object, which holds no Stand until it is
	// told of one. These three replay what the client was sent of a real rewind by the rules its InputHandler asks
	// (StandAwayMouseButtonsSmokeTest asks a real one). Its user had chosen the Stand's bar with the Stand away.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "hud_bodiless")
	public static void afterARewindToABodilessStandTheFirstSummonKeyPressOpensItsBar(GameTestHelper helper) {
		StandType bodiless = standType(helper, "mr_president");
		rewindWithTheBarChosen(helper, "hud_bodiless", bodiless, standType(helper, "star_platinum"), (now, sent) -> {
			StandHud forgetful = replay(helper, sent, standType(helper, "star_platinum"), bodiless, true);
			helper.assertTrue(NoSummonStandType.standBarUp(forgetful, false),
					"Fixture: a client that forgets the Stand at the respawn no longer meets the fault this test is about");
			StandHud hud = replay(helper, sent, standType(helper, "star_platinum"), bodiless, false);
			helper.assertTrue(!NoSummonStandType.standBarUp(hud, false), "the bar of the Stand of now is open for the one the rewind brought back");
			helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterSummonKey(StandPower.get(now), hud), false),
					"the first summon key press after the rewind did not open Mr. President's bar");
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "hud_same")
	public static void aRewindToTheSameStandKeepsTheBarChosenWithItAway(GameTestHelper helper) {
		StandType stand = standType(helper, "star_platinum");
		rewindWithTheBarChosen(helper, "hud_same", stand, stand, (now, sent) -> helper.assertTrue(
				NoSummonStandType.standBarUp(replay(helper, sent, stand, stand, false), false),
				"the rewind closed the bar its user had chosen, though he holds the same Stand"));
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "hud_none")
	public static void aRewindToNoStandEndsItsBar(GameTestHelper helper) {
		StandType stand = standType(helper, "star_platinum");
		rewindWithTheBarChosen(helper, "hud_none", null, stand, (now, sent) -> helper.assertTrue(
				!NoSummonStandType.standBarUp(replay(helper, sent, stand, null, false), false),
				"the bar of a Stand the rewind took away waits for the next one"));
	}

	private static void rewindWithTheBarChosen(GameTestHelper helper, String name, @Nullable StandType atMark, StandType later,
			BiConsumer<ServerPlayer, List<Packet<?>>> check) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		UUID id = player.getUUID();
		keepStandRecords(scene, id);
		if (atMark != null) {
			give(helper, player, atMark);
		}
		WholeWorldSession session = scene.open(name);

		helper.runAfterDelay(1, () -> {
			if (atMark != later) {
				give(helper, player, later);
			}
		});
		helper.runAfterDelay(2, () -> {
			scene.sentToPlayers.clear();
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer now = scene.online(id);
			helper.assertTrue(now != null && now != player && StandPower.get(now).getPowerType() == atMark,
					"Fixture: the player is a new object with the mark's Stand");
			check.accept(now, List.copyOf(scene.sentToPlayers));
			helper.succeed();
		});
	}

	/** The bar on the user's client after these packets; a forgetful client asks its new player object what it held before. */
	private static StandHud replay(GameTestHelper helper, List<Packet<?>> sent, StandType held, @Nullable StandType last,
			boolean forgetful) {
		StandHud hud = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false);
		StandType told = held;
		boolean respawned = false;
		boolean toldSince = false;
		for (Packet<?> packet : sent) {
			if (packet instanceof ClientboundRespawnPacket) {
				hud = NoSummonStandType.standHudAfterOwnRecall(hud);
				told = forgetful ? null : told;
				respawned = true;
			}
			else if (packet instanceof ClientboundEntityEventPacket event && event.getEventId() == EntityEvents.KEEP_STAND_HUD) {
				hud = NoSummonStandType.standHudAfterForcedUnsummon(hud, false);
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TrPowerStandInstancePacket stand) {
				StandType next = stand.standInstance().map(StandInstance::getStandType).orElse(null);
				hud = NoSummonStandType.standHudAfterStandChange(told, next, hud);
				told = next;
				toldSince |= respawned;
			}
		}
		helper.assertTrue(toldSince && told == last, "the client is told of the mark's Stand after its respawn: respawned "
				+ respawned + ", told since " + toldSince + ", last of " + (told != null ? told.getId() : null));
		return hud;
	}

	// A scene's player leaves no record of his Stand when the scene ends, even after a step of the test put back records
	// saved while he held it: an offline holder keeps his Stand from every mob of a later test, in this run and the next.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH + "scene_records")
	public static void aScenesPlayerLeavesNoRecordOfHisStand(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		MinecraftServer server = scene.server;
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID id = player.getUUID();
		StandType stand = standType(helper, "hierophant_green");
		give(helper, player, stand);
		helper.assertTrue(stand.getId().equals(inRegistry(server, id))
				&& stand.getId().equals(StandHolders.get(server).getHeld(id)), "Fixture: the records hold the player's Stand");
		CompoundTag whileHeld = PlayerStandRegistry.get(server).save(new CompoundTag(), server.registryAccess());
		scene.afterTest(() -> PlayerStandRegistry.get(server).readFrom(whileHeld));
		// the scene ends as it does when a test passes
		scene.testPassed(helper.testInfo, null);
		helper.assertTrue(scene.online(id) == null, "Fixture: the scene took its player out");
		helper.assertTrue(PlayerStandRegistry.get(server).holding(id) == null,
				"the scene left its player in the uniqueness registry: " + PlayerStandRegistry.get(server).holding(id));
		helper.assertTrue(StandHolders.get(server).getHeld(id) == null,
				"the scene left its player's Stand in the taken-Stand record: " + StandHolders.get(server).getHeld(id));
		helper.succeed();
	}

	private static StandType standType(GameTestHelper helper, String path) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(path));
		helper.assertTrue(type != null, "Fixture: the Stand " + path + " is registered");
		return type;
	}

	private static StandPower give(GameTestHelper helper, LivingEntity user, StandType type) {
		StandPower power = PowerClass.STAND.attachGet(user);
		power.setStand(type);
		helper.assertTrue(power.getPowerType() == type, "Fixture: the user holds " + type.getId());
		return power;
	}

	private static StandEntity callOut(GameTestHelper helper, LivingEntity user, StandPower power) {
		helper.assertTrue(power.getPowerType().summon(user, power) && power.getSummonedStandEntity() != null,
				"Fixture: the Stand is called out");
		return power.getSummonedStandEntity();
	}

	@Nullable
	private static ResourceLocation inRegistry(MinecraftServer server, UUID player) {
		PlayerStandRegistry.Holding holding = PlayerStandRegistry.get(server).holding(player);
		return holding != null ? holding.equipped() : null;
	}

	// the game test world is kept between runs: the records of who holds which Stand go back as they were
	private static void keepStandRecords(WorldHistoryScene scene, UUID... players) {
		MinecraftServer server = scene.server;
		CompoundTag before = PlayerStandRegistry.get(server).save(new CompoundTag(), server.registryAccess());
		scene.afterTest(() -> {
			PlayerStandRegistry.get(server).readFrom(before);
			for (UUID player : players) {
				StandHolders.get(server).setHeld(player, null);
			}
		});
	}
}
