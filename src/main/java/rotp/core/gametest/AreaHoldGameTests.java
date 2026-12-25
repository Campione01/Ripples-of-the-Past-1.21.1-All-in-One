package rotp.core.gametest;

import static rotp.core.gametest.AreaHistoryGameTests.WAIT_TICKS;
import static rotp.core.gametest.AreaHistoryGameTests.air;
import static rotp.core.gametest.AreaHistoryGameTests.atSafePoint;
import static rotp.core.gametest.AreaHistoryGameTests.container;
import static rotp.core.gametest.AreaHistoryGameTests.countOf;
import static rotp.core.gametest.AreaHistoryGameTests.fill;
import static rotp.core.gametest.AreaHistoryGameTests.holds;
import static rotp.core.gametest.AreaHistoryGameTests.note;
import static rotp.core.gametest.AreaHistoryGameTests.pig;
import static rotp.core.gametest.AreaHistoryGameTests.set;
import static rotp.core.gametest.AreaMomentGameTests.move;
import static rotp.core.gametest.AreaMomentGameTests.shapeOf;
import static rotp.core.gametest.AreaMomentGameTests.whenRemembered;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.mojang.authlib.GameProfile;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaHistoryGameTests.Picture;
import rotp.core.subsystems.history.pending.PendingWork;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Area writes that stand when others rewind, by a rule of their ability and through the public entry: after a rewind of the
 * whole world the place is as the write had made it, and nothing is lost that somebody had at that moment.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaHoldGameTests {
	private static final String BATCH = "jojo_ripples_area_hold_";
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_area_hold_writes");
	/** Against whoever rewinds under this name the writes do not stand. */
	private static final String STRONGER = "area_hold_stronger";
	private static final ResourceLocation STRONGER_SOURCE = JojoMod.resLoc("gametest_" + STRONGER);
	private static final ResourceLocation SOMEBODY = JojoMod.resLoc("gametest_area_hold_somebody");
	/** The ability whose writes these are, which they do not stand against. */
	private static final AreaRules ITSELF = new AreaRules() {
		@Override
		public Rewinder rewinder() {
			return new Rewinder(SOURCE, null);
		}
	};

	static {
		AreaHistory.hold(SOURCE, (write, rewinder) -> !rewinder.source().equals(STRONGER_SOURCE));
	}

	private AreaHoldGameTests() {}

	private static WorldHistoryScene scene(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		scene.afterTest(() -> ours(scene.server).forEach(id -> AreaHistory.forgetWrite(scene.server, id)));
		return scene;
	}

	private static List<UUID> ours(MinecraftServer server) {
		return AreaHistory.writes(server).stream().map(AreaEntry::label).filter(label -> label.source().equals(SOURCE))
				.map(AreaLabel::id).toList();
	}

	private static AreaLabel label() {
		return new AreaLabel(UUID.randomUUID(), SOURCE, null, new CompoundTag());
	}

	private static void write(WorldHistoryScene scene, AreaPlan plan, AreaLabel label) {
		AreaWritten written = plan.write(label);
		scene.helper.assertTrue(written.written(), "it is written: " + written);
	}

	/** Takes the world back and goes on a tick later. */
	private static void rewind(WorldHistoryScene scene, WholeWorldSession session, Runnable then) {
		scene.rewind(session, RewindRequest.EVERYTHING);
		scene.helper.runAfterDelay(1, () -> {
			scene.rewound();
			then.run();
		});
	}

	// ---- a noted place

	// A noted place is written back and then broken up. The world goes back to a moment before the write: the place is as
	// the write had made it, and undoing it leads to that moment. If the write and its undo are both undone, neither comes
	// again. Whom the rule lets through takes a write back like everything else. Somebody with an engine of their own hears of
	// every block and creature that it is held, and no undo breaks up afterwards what they have left there. Whom the rule lets
	// through with such an engine ends the write as far as they reach: no undo touches what they have taken back.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "note")
	public static void aWriteStandsWhenTheWorldGoesBack(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> new NotedPlace(scene).writeIt());
	}

	private static final class NotedPlace {
		private final WorldHistoryScene scene;
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final BlockPos pillar;
		private final BlockPos later;
		private final UUID pig;
		private final UUID note;
		private final AreaLabel write = label();

		private NotedPlace(WorldHistoryScene scene) {
			this.scene = scene;
			helper = scene.helper;
			level = scene.level;
			scene.floor(2);
			pillar = scene.at(2, 2, 1);
			later = scene.at(3, 2, 2);
			set(scene, pillar, Blocks.POLISHED_ANDESITE.defaultBlockState());
			Pig noted = pig(level, scene.at(2, 2, 2).getBottomCenter());
			pig = noted.getUUID();
			note = note(scene, shapeOf(scene));
			set(scene, pillar, Blocks.GOLD_BLOCK.defaultBlockState());
			set(scene, later, Blocks.DIAMOND_BLOCK.defaultBlockState());
			noted.remove(Entity.RemovalReason.KILLED);
		}

		private void requireAsNoted(String when) {
			helper.assertTrue(level.getBlockState(pillar).is(Blocks.POLISHED_ANDESITE) && level.getBlockState(later).isAir()
					&& countOf(level, Picture.area(scene), pig) == 1 && ours(scene.server).equals(List.of(write.id())),
					when + " the place is as the write has made it, and the write is known: " + level.getBlockState(pillar) + ", "
							+ level.getBlockState(later) + ", " + ours(scene.server));
		}

		/** @param pigs an undo leaves the one that the write had brought back */
		private void requireAsBefore(String when, int pigs) {
			helper.assertTrue(level.getBlockState(pillar).is(Blocks.GOLD_BLOCK)
					&& level.getBlockState(later).is(Blocks.DIAMOND_BLOCK) && countOf(level, Picture.area(scene), pig) == pigs,
					when + " the place is as it was before the write: " + level.getBlockState(pillar) + ", "
							+ level.getBlockState(later) + ", pigs " + countOf(level, Picture.area(scene), pig));
			helper.assertTrue(ours(scene.server).isEmpty(), when + " no write is known: " + ours(scene.server));
		}

		private void writeIt() {
			WholeWorldSession session = scene.open("area_hold");
			helper.runAfterDelay(1, () -> atSafePoint(scene,
					() -> write(scene, AreaHistory.planNote(scene.server, note, AreaRules.NONE), write), () -> {
				requireAsNoted("after the write");
				air(scene, pillar);
				set(scene, later, Blocks.COBBLESTONE.defaultBlockState());
				level.getEntity(pig).remove(Entity.RemovalReason.KILLED);
				rewind(scene, session, () -> {
					requireAsNoted("after the rewind");
					undoIt(session);
				});
			}));
		}

		private void undoIt(WholeWorldSession session) {
			atSafePoint(scene, () -> write(scene, AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE), label()), () -> {
				requireAsBefore("after the undo", 1);
				rewind(scene, session, () -> {
					requireAsBefore("after both were undone", 0);
					giveWay();
				});
			});
		}

		private void giveWay() {
			WholeWorldSession session = scene.open(STRONGER);
			helper.runAfterDelay(1, () -> atSafePoint(scene,
					() -> write(scene, AreaHistory.planNote(scene.server, note, AreaRules.NONE), label()),
					() -> rewind(scene, session, () -> {
						requireAsBefore("after the stronger rewind", 0);
						meetAnotherEngine();
					})));
		}

		private void meetAnotherEngine() {
			long point = level.getGameTime();
			AreaLabel last = label();
			helper.runAfterDelay(1, () -> atSafePoint(scene,
					() -> write(scene, AreaHistory.planNote(scene.server, note, AreaRules.NONE), last), () -> {
				whoAsksHears(point);
				RewindAppliedEvent.post(null, level, point, Picture.area(scene), SOMEBODY);
				atSafePoint(scene, () -> write(scene, AreaHistory.planUndo(scene.server, last.id(), AreaRules.NONE), label()), () -> {
					helper.assertTrue(level.getBlockState(pillar).is(Blocks.POLISHED_ANDESITE)
							&& level.getBlockState(later).is(Blocks.DIAMOND_BLOCK),
							"the undo only gives back what the write took: " + level.getBlockState(pillar) + ", "
									+ level.getBlockState(later));
					giveWayToAnotherEngine();
				});
			}));
		}

		/** At their moment the pillar stood there, as the write has made it again: they have nothing to do, but it is theirs. */
		private void giveWayToAnotherEngine() {
			long point = level.getGameTime();
			AABB area = Picture.area(scene);
			set(scene, pillar, Blocks.GOLD_BLOCK.defaultBlockState());
			AreaLabel partly = label();
			helper.runAfterDelay(1, () -> atSafePoint(scene,
					() -> write(scene, AreaHistory.planNote(scene.server, note, AreaRules.NONE), partly), () -> {
				RewindAppliedEvent.post(null, level, point, area.setMaxX(later.getX()), STRONGER_SOURCE);
				atSafePoint(scene, () -> write(scene, AreaHistory.planUndo(scene.server, partly.id(), AreaRules.NONE), label()), () -> {
					helper.assertTrue(level.getBlockState(pillar).is(Blocks.POLISHED_ANDESITE)
							&& level.getBlockState(later).is(Blocks.DIAMOND_BLOCK),
							"the undo turns back only what they have not taken back: " + level.getBlockState(pillar) + ", "
									+ level.getBlockState(later));
					atSafePoint(scene, () -> write(scene, AreaHistory.planNote(scene.server, note, AreaRules.NONE), label()), () -> {
						RewindAppliedEvent.post(null, level, point, area, STRONGER_SOURCE);
						helper.assertTrue(ours(scene.server).isEmpty(),
								"a write they have taken back as a whole is over: " + ours(scene.server));
						helper.succeed();
					});
				});
			}));
		}

		private void whoAsksHears(long point) {
			Rewinder somebody = new Rewinder(SOMEBODY, null);
			Rewinder stronger = new Rewinder(STRONGER_SOURCE, null);
			for (BlockPos pos : List.of(pillar, later)) {
				helper.assertTrue(TimeImmunities.exemptFromRewind(level, pos, point, somebody), pos + " is held");
				helper.assertFalse(TimeImmunities.exemptFromRewind(level, pos, point, stronger)
						|| TimeImmunities.exemptFromRewind(level, pos, point, new Rewinder(SOURCE, null)),
						pos + " is held neither against whom the rule lets through nor against the ability itself");
			}
			helper.assertTrue(TimeImmunities.exemptFromRewind(level, pig, point, somebody), "the pig is held");
			helper.assertFalse(TimeImmunities.exemptFromRewind(level, pillar.below(), point, somebody),
					"what the write has not changed is not held");
			helper.assertTrue(isHeldInItsChunk(pillar, point, somebody) && isHeldInItsChunk(later, point, somebody),
					"whoever asks for a chunk hears of the same blocks");
			helper.assertFalse(isHeldInItsChunk(pillar, point, stronger) || isHeldInItsChunk(later, point, stronger),
					"whoever asks for a chunk is let through by the same rule");
			helper.assertFalse(isHeldInItsChunk(pillar.below(), point, somebody)
					|| isHeldInItsChunk(pillar.west(64), point, somebody),
					"nothing else is held, neither in the write's chunk nor in one it has not touched");
		}

		private boolean isHeldInItsChunk(BlockPos pos, long point, Rewinder rewinder) {
			Predicate<BlockPos> exempt = TimeImmunities.blocksExemptFromRewind(level, new ChunkPos(pos), point, rewinder);
			return exempt != null && exempt.test(pos);
		}
	}

	// ---- what was mined there

	// Two writes stand while somebody with an engine of their own rewinds the place around them. A block that was mined since
	// stands again, a chest without what was in it. A hole stays where the block still lies there and where the later write had
	// made it, and what was built since stays.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "mined")
	public static void whatWasMinedInAHeldPlaceStandsAgain(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () ->
				whenRemembered(scene, scene.player(2.5, 2.0, 2.5), () -> mineAHeldPlace(scene)));
	}

	private static void mineAHeldPlace(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		BlockPos mined = scene.at(1, 2, 2);
		BlockPos lying = scene.at(3, 2, 2);
		BlockPos rebuilt = scene.at(2, 2, 1);
		BlockPos cut = scene.at(2, 2, 3);
		BlockPos chest = scene.at(1, 2, 1);
		scene.floor(2);
		for (BlockPos pos : List.of(mined, lying, rebuilt)) {
			set(scene, pos, Blocks.OAK_PLANKS.defaultBlockState());
		}
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		fill(scene, chest, Items.DIAMOND, 10);
		UUID withoutTheCut = note(scene, shapeOf(scene));
		set(scene, cut, Blocks.OAK_PLANKS.defaultBlockState());
		UUID whole = note(scene, shapeOf(scene));
		air(scene, mined, lying, rebuilt, cut, chest);
		long point = level.getGameTime();
		helper.runAfterDelay(1, () -> atSafePoint(scene,
				() -> write(scene, AreaHistory.planNote(scene.server, whole, ITSELF), label()), () -> atSafePoint(scene,
				() -> write(scene, AreaHistory.planNote(scene.server, withoutTheCut, ITSELF), label()), () -> {
			helper.assertTrue(level.getBlockState(mined).is(Blocks.OAK_PLANKS) && level.getBlockState(cut).isAir()
					&& holds(level, chest, Items.DIAMOND, 10), "Fixture: both writes stand");
			for (BlockPos pos : List.of(mined, lying, rebuilt, chest)) {
				level.destroyBlock(pos, true);
			}
			set(scene, rebuilt, Blocks.COBBLESTONE.defaultBlockState());
			List<ItemEntity> loose = level.getEntitiesOfClass(ItemEntity.class, Picture.area(scene));
			loose.stream().filter(item -> !item.blockPosition().equals(lying)).forEach(Entity::discard);
			helper.assertTrue(scene.itemsAround() == 1, "Fixture: one block still lies there: " + scene.itemsAround());
			RewindAppliedEvent.post(null, level, point, Picture.area(scene), SOMEBODY);
			helper.runAfterDelay(1, () -> {
				String found = "mined " + level.getBlockState(mined) + ", lying " + level.getBlockState(lying) + ", rebuilt "
						+ level.getBlockState(rebuilt) + ", cut " + level.getBlockState(cut) + ", chest " + level.getBlockState(chest);
				helper.assertTrue(found.equals("mined " + Blocks.OAK_PLANKS.defaultBlockState() + ", lying "
						+ Blocks.AIR.defaultBlockState() + ", rebuilt " + Blocks.COBBLESTONE.defaultBlockState() + ", cut "
						+ Blocks.AIR.defaultBlockState() + ", chest " + Blocks.CHEST.defaultBlockState()), found);
				helper.assertTrue(container(level, chest).isEmpty(), "what was in the chest is for them to count");
				helper.succeed();
			});
		})));
	}

	// A place goes back to a moment of its past at which two double chests with things in them stood there: the first was
	// emptied since and is filled again, the second was gone and is back. Then the first is broken, and one half of the second.
	// Others rewind the place around them with an engine of their own: both chests are whole again, and what was broken is empty.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "chests")
	public static void aBrokenChestStandsAgainWithoutWhatWasInIt(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> breakTheChests(scene));
	}

	private static void breakTheChests(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		BlockPos emptied = scene.at(1, 2, 1);
		BlockPos gone = scene.at(2, 2, 3);
		List<BlockPos> halves = List.of(emptied, emptied.east(), gone, gone.east());
		scene.floor(2);
		for (BlockPos half : halves) {
			boolean isLeft = half.equals(emptied) || half.equals(gone);
			set(scene, half, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
					.setValue(ChestBlock.TYPE, isLeft ? ChestType.LEFT : ChestType.RIGHT));
			fill(scene, half, Items.DIAMOND, 10);
		}
		whenRemembered(scene, scene.player(2.5, 2.0, 2.5), () -> {
			container(level, emptied).removeItem(0, 10);
			container(level, emptied.east()).removeItem(0, 10);
			air(scene, gone, gone.east());
			long point = level.getGameTime();
			helper.runAfterDelay(1, () -> atSafePoint(scene, () -> write(scene, AreaHistory.planMoment(level, shapeOf(scene),
					AreaHistory.rememberedTicks(level, shapeOf(scene)), ITSELF), label()), () -> {
				helper.assertTrue(halves.stream().allMatch(half -> holds(level, half, Items.DIAMOND, 10)),
						"Fixture: the place has gone back");
				for (BlockPos broken : List.of(emptied, emptied.east(), gone)) {
					level.destroyBlock(broken, true);
				}
				level.getEntitiesOfClass(ItemEntity.class, Picture.area(scene)).forEach(Entity::discard);
				RewindAppliedEvent.post(null, level, point, Picture.area(scene), SOMEBODY);
				helper.runAfterDelay(1, () -> {
					String found = halves.stream().map(level::getBlockEntity).map(block -> block instanceof ChestBlockEntity chest
							? chest.getBlockState().getValue(ChestBlock.TYPE).getSerializedName() + " with "
									+ chest.countItem(Items.DIAMOND)
							: "none").collect(Collectors.joining(", "));
					helper.assertTrue(found.equals("left with 0, right with 0, left with 0, right with 10"), found);
					helper.succeed();
				});
			}));
		});
	}

	// ---- a place with people in it

	// A place goes back to a moment of its past with two people in it, while a third beside it has things of their own in its
	// chest. The third empties the chest and one of the two leaves the server. Then the world goes back to before the write,
	// twice: the place and the two are as the write had left them, whoever is away once they are back; and what the third
	// had in the chest at that moment is still in it.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "moment")
	public static void nothingIsLostWhenAPlaceGoesBackOnceMore(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> new PlaceWithPeople(scene).live());
	}

	private static final class PlaceWithPeople {
		private final WorldHistoryScene scene;
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final BlockPos chest;
		private final BlockPos wall;
		private final UUID goer;
		private final UUID stayer;
		private final GameProfile leaver;
		private final AreaLabel write = label();

		private PlaceWithPeople(WorldHistoryScene scene) {
			this.scene = scene;
			helper = scene.helper;
			level = scene.level;
			scene.floor(2);
			chest = scene.at(1, 2, 1);
			wall = scene.at(3, 2, 1);
			set(scene, chest, Blocks.CHEST.defaultBlockState());
			fill(scene, chest, Items.DIAMOND, 10);
			goer = withThings(scene.player(2.5, 2.0, 2.5), new ItemStack(Items.OAK_PLANKS, 3)).getUUID();
			stayer = withThings(scene.player(0.5, 2.0, 0.5), new ItemStack(Items.EMERALD, 5)).getUUID();
			leaver = withThings(scene.player(1.5, 2.0, 3.5), new ItemStack(Items.BREAD, 8)).getGameProfile();
		}

		private static ServerPlayer withThings(ServerPlayer player, ItemStack things) {
			player.getInventory().setItem(0, things);
			return player;
		}

		private Inventory bagOf(UUID player) {
			return scene.online(player).getInventory();
		}

		private void live() {
			whenRemembered(scene, scene.online(goer), () -> {
				move(container(level, chest), 0, 4, bagOf(goer));
				move(bagOf(stayer), 0, 5, container(level, chest));
				bagOf(goer).removeItem(0, 1);
				set(scene, wall, Blocks.OAK_PLANKS.defaultBlockState());
				bagOf(leaver.getId()).removeItem(0, 2);
				WholeWorldSession session = scene.open("area_hold_moment");
				helper.runAfterDelay(1, () -> atSafePoint(scene, () -> write(scene, AreaHistory.planMoment(level, shapeOf(scene),
						AreaHistory.rememberedTicks(level, shapeOf(scene)), AreaRules.NONE), write), () -> {
					helper.assertTrue(bagOf(stayer).countItem(Items.EMERALD) == 5
							&& bagOf(leaver.getId()).countItem(Items.BREAD) == 8
							&& container(level, chest).countItem(Items.DIAMOND) == 10, "Fixture: the place has gone back");
					move(container(level, chest), 0, 10, bagOf(stayer));
					bagOf(leaver.getId()).removeItem(0, 5);
					scene.server.getPlayerList().remove(scene.online(leaver.getId()));
					rewind(scene, session, () -> {
						requireNothingLost("after the rewind");
						rewind(scene, session, () -> {
							requireNothingLost("after the same rewind once more");
							PendingWork.worldSaved(scene.server);
							int bread = scene.login(leaver).getInventory().countItem(Items.BREAD);
							helper.assertTrue(bread == 8, "whoever was away has " + bread + " of the 8 the write had left them");
							helper.succeed();
						});
					});
				}));
			});
		}

		private void requireNothingLost(String when) {
			String found = "chest " + container(level, chest).countItem(Items.DIAMOND) + " diamonds, "
					+ container(level, chest).countItem(Items.EMERALD) + " emeralds; who went back "
					+ bagOf(goer).countItem(Items.DIAMOND) + " diamonds, " + bagOf(goer).countItem(Items.OAK_PLANKS)
					+ " planks; who stayed " + bagOf(stayer).countItem(Items.DIAMOND) + " diamonds, "
					+ bagOf(stayer).countItem(Items.EMERALD) + " emeralds; " + level.getBlockState(wall) + "; stacks around "
					+ scene.itemsAround();
			helper.assertTrue(found.equals("chest 10 diamonds, 5 emeralds; who went back 0 diamonds, 3 planks; who stayed 0"
					+ " diamonds, 0 emeralds; " + Blocks.AIR.defaultBlockState() + "; stacks around 0"), when + ": " + found);
			helper.assertTrue(ours(scene.server).equals(List.of(write.id())), when + " the write is known: " + ours(scene.server));
		}
	}
}
