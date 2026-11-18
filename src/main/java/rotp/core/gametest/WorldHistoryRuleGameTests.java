package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service's whole-world rewind beside time stops (the rules Mandom's rewind already follows), and
 * what an add-on's participant is asked.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryRuleGameTests {
	private static final String BATCH = "jojo_ripples_world_history_";

	private WorldHistoryRuleGameTests() {}

	// A stop that began before the mark goes on over the rewind, and what it holds frozen is left exactly as it is,
	// creature or player; blocks are held by no stop. A stop that began after the mark ends with the rewind (rule G1).
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.HELD_TIME_STOP_WORLD_HISTORY)
	public static void whatAStopThatGoesOnHoldsIsLeftAndALaterStopEnds(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig held = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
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
}
