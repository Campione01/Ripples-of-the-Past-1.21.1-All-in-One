package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.HistorySessionClosedEvent;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.journal.BlockJournal;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service's whole-world session: what a rewind puts back, what it leaves, how it is taken back, and
 * when a session opens and closes. Each test opens its session, lets the tick end (the mark is the tick's end),
 * changes the world in the next tick, rewinds at that tick's safe point and looks at the world one tick later.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryGameTests {
	private static final String BATCH = "jojo_ripples_world_history_";
	/** Whom the rewinds beside the exemptions name as their user. */
	private static final UUID REWINDER = UUID.randomUUID();
	private record AbsentExemption(ServerLevel level, UUID uuid, WholeWorldSession session) {}
	@Nullable private static AbsentExemption absentExemption;
	private static boolean absentRuleRegistered;

	private WorldHistoryGameTests() {}

	// A broken chest drops its contents, and the rewind puts the chest back with its contents: the drops must go, or
	// every item exists twice. A barrel filled without any block change differs only in its block entity.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "blocks")
	public static void blocksAndContainersReturnAndNothingIsDoubled(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(1);
		BlockPos stone = scene.at(1, 1, 1);
		BlockPos empty = scene.at(2, 1, 1);
		BlockPos chest = scene.at(1, 1, 3);
		BlockPos barrel = scene.at(3, 1, 3);
		scene.level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		scene.level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
		ChestBlockEntity originalChest = (ChestBlockEntity) scene.level.getBlockEntity(chest);
		BarrelBlockEntity originalBarrel = (BarrelBlockEntity) scene.level.getBlockEntity(barrel);
		originalChest.setItem(0, new ItemStack(Items.DIAMOND, 5));
		WholeWorldSession session = scene.open("blocks");
		helper.assertTrue(session.state() == HistorySession.State.OPENING && session.markGameTime() == -1L,
				"a whole-world session is sampled at the end of the tick that opened it");

		helper.runAfterDelay(1, () -> {
			helper.assertTrue(session.state() == HistorySession.State.OPEN, "the mark was taken at the tick's end");
			helper.assertTrue(session.markGameTime() == scene.level.getGameTime() - 1L,
					"the mark is the tick the session was opened in");
			scene.level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
			scene.level.setBlockAndUpdate(empty, Blocks.GOLD_BLOCK.defaultBlockState());
			((ChestBlockEntity) scene.level.getBlockEntity(chest)).removeItem(0, 2);
			scene.level.destroyBlock(chest, true);
			((BarrelBlockEntity) scene.level.getBlockEntity(barrel)).setItem(4, new ItemStack(Items.IRON_INGOT, 9));
			helper.assertTrue(scene.itemsAround() >= 2, "the broken chest dropped itself and its diamonds: "
					+ scene.itemsAround());
			helper.assertTrue(session.usage().journalledBlocks() == 3, "three blocks changed since the mark, journalled "
					+ session.usage().journalledBlocks());
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(scene.level.getBlockState(stone).is(Blocks.STONE), "the removed stone is back");
			helper.assertTrue(scene.level.getBlockState(empty).isAir(), "the placed gold block is gone");
			helper.assertTrue(scene.level.getBlockState(chest).is(Blocks.CHEST), "the broken chest is back");
			ChestBlockEntity restoredChest = (ChestBlockEntity) scene.level.getBlockEntity(chest);
			BarrelBlockEntity restoredBarrel = (BarrelBlockEntity) scene.level.getBlockEntity(barrel);
			ItemStack diamonds = restoredChest.getItem(0);
			int totalDiamonds = restoredChest.countItem(Items.DIAMOND);
			helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5 && totalDiamonds == 5,
					"the chest holds its five diamonds in slot zero, found " + diamonds + " there and " + totalDiamonds + " total");
			helper.assertTrue(restoredBarrel.isEmpty(), "the barrel is empty as at the mark");
			helper.assertTrue(scene.itemsAround() == 0, "what the chest dropped is gone with the rewind, left: "
					+ scene.itemsAround());
			helper.assertTrue(summary.blocksRestored() == 3, "three blocks were written back, " + summary.blocksRestored());
			// The summary also counts block entities elsewhere in the loaded world.
			helper.assertTrue(originalChest.isRemoved() && restoredChest != originalChest,
					"the broken chest's block entity was replaced");
			helper.assertTrue(originalBarrel.isRemoved() && restoredBarrel != originalBarrel,
					"the barrel's block entity was replaced");
			helper.assertTrue(summary.blockEntitiesRestored() >= 2,
					"the world count includes at least the two fixture replacements, " + summary.blockEntitiesRestored());
			helper.assertTrue(summary.entitiesRemoved() >= 2, "the drops were removed, " + summary.entitiesRemoved());
			helper.assertTrue(session.usage().journalledBlocks() == 0, "after its rewind the journal starts from the mark");
			session.close();
			helper.assertTrue(session.state() == HistorySession.State.CLOSED && session.usage().bytes() == 0L,
					"a closed session holds nothing");
			helper.assertTrue(!HistoryRuntime.anySession && !BlockJournal.active,
					"with no session open the block hook is off");
			helper.succeed();
		});
	}

	// An entity that changed is replaced by one created from the mark's data, a dead one returns, one created since
	// goes, and one that did not change keeps its object.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "entities")
	public static void entitiesAreReloadedReturnedRemovedOrLeft(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		// a marker never ticks, so its saved data is the same from one tick to the next
		Marker still = helper.spawn(EntityType.MARKER, new BlockPos(1, 2, 1));
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 1));
		pig.setNoGravity(true);
		pig.setNoAi(true);
		pig.setCustomName(Component.literal("before"));
		Vec3 pigPlace = pig.position();
		Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 3));
		cow.setNoGravity(true);
		cow.setNoAi(true);
		UUID pigId = pig.getUUID();
		UUID cowId = cow.getUUID();
		WholeWorldSession session = scene.open("entities");
		List<UUID> created = new ArrayList<>();

		helper.runAfterDelay(1, () -> {
			pig.setCustomName(Component.literal("after"));
			pig.setHealth(3.0F);
			pig.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 1));
			pig.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
			pig.teleportTo(pigPlace.x + 1.0, pigPlace.y + 1.0, pigPlace.z);
			cow.remove(Entity.RemovalReason.KILLED);
			ArmorStand late = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(3, 2, 3));
			late.setNoGravity(true);
			ItemEntity dropped = helper.spawnItem(Items.STICK, 2.5F, 2.5F, 2.5F);
			created.add(late.getUUID());
			created.add(dropped.getUUID());
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(scene.level.getEntity(still.getUUID()) == still && still.isAlive(),
					"an entity that did not change keeps its object");
			helper.assertTrue(pig.isRemoved(), "the changed pig's object was taken out");
			Entity pigNow = scene.level.getEntity(pigId);
			helper.assertTrue(pigNow instanceof Pig && pigNow != pig, "a pig created from the mark's data took its place");
			Pig restored = (Pig) pigNow;
			helper.assertTrue("before".equals(restored.getCustomName().getString()), "with the mark's name");
			helper.assertTrue(restored.getHealth() == restored.getMaxHealth(), "the mark's health: " + restored.getHealth());
			helper.assertTrue(!restored.hasEffect(MobEffects.MOVEMENT_SPEED), "without the effect it got later");
			helper.assertTrue(restored.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().isEmpty(),
					"and without that effect's attribute modifier");
			helper.assertTrue(!restored.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
					"without the attachment it got later");
			helper.assertTrue(restored.position().distanceToSqr(pigPlace) < 1.0E-6, "at the mark's place: "
					+ restored.position());
			Entity cowNow = scene.level.getEntity(cowId);
			helper.assertTrue(cowNow instanceof Cow && cowNow.isAlive(), "the cow that died after the mark lives again");
			for (UUID uuid : created) {
				helper.assertTrue(scene.level.getEntity(uuid) == null, "what was created after the mark is gone");
			}
			// other tests' entities may still be in the world, so the counts have a floor only
			helper.assertTrue(summary.entitiesReloaded() >= 1 && summary.entitiesReturned() >= 1
					&& summary.entitiesRemoved() >= 2 && summary.entitiesUnchanged() >= 1,
					"at least one reloaded, one returned, two removed, one unchanged: " + summary);
			helper.succeed();
		});
	}

	// A player is replaced by a new player object holding the mark's data: items, health, experience, effects and
	// their attribute modifiers, attachments, place.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "player")
	public static void aPlayerReturnsToTheMarkAsANewPlayerObject(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID uuid = player.getUUID();
		Vec3 place = player.position();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		player.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD, 2));
		player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
		player.setHealth(18.0F);
		int playersBefore = scene.server.getPlayerList().getPlayerCount();
		WholeWorldSession session = scene.open("player");

		helper.runAfterDelay(1, () -> {
			player.getInventory().clearContent();
			player.getInventory().setItem(1, new ItemStack(Items.DIRT, 3));
			player.getEnderChestInventory().clearContent();
			player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 9);
			player.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
			player.setHealth(6.0F);
			player.giveExperienceLevels(5);
			player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
			player.teleportTo(place.x + 1.0, place.y, place.z + 1.0);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			ServerPlayer now = scene.online(uuid);
			helper.assertTrue(now != null && now != player, "the player list holds a new object for him");
			helper.assertTrue(player.isRemoved() && scene.level.getEntity(uuid) == now, "which is the one in the level");
			helper.assertTrue(now.connection.player == now, "and the one his connection speaks for");
			helper.assertTrue(scene.server.getPlayerList().getPlayerCount() == playersBefore, "he is online once");
			ItemStack first = now.getInventory().getItem(0);
			helper.assertTrue(first.is(Items.DIAMOND) && first.getCount() == 7 && now.getInventory().getItem(1).isEmpty(),
					"his inventory is the mark's: " + first + ", " + now.getInventory().getItem(1));
			helper.assertTrue(now.getEnderChestInventory().getItem(0).is(Items.EMERALD), "his ender chest too");
			helper.assertTrue(now.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 3,
					"an attachment has the mark's value: " + now.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW));
			helper.assertTrue(!now.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
					"an attachment he got after the mark is gone");
			helper.assertTrue(now.getHealth() == 18.0F, "his health is the mark's: " + now.getHealth());
			helper.assertTrue(now.experienceLevel == 0, "his experience is the mark's: " + now.experienceLevel);
			helper.assertTrue(!now.hasEffect(MobEffects.DAMAGE_BOOST), "the effect he got after the mark is gone");
			helper.assertTrue(now.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers().isEmpty(),
					"with its attribute modifier: " + now.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers());
			helper.assertTrue(now.position().distanceToSqr(place) < 1.0E-6, "he stands at the mark's place: "
					+ now.position());
			helper.assertTrue(summary.playersRestored() == 1, "one player was restored: " + summary.playersRestored());
			helper.succeed();
		});
	}

	// A rider goes back together with what it rides, and a container cart that is taken out drops nothing: the cart
	// created from the mark holds those items again.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "riders")
	public static void ridersStayTogetherAndAContainerCartDropsNothing(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Minecart cart = helper.spawn(EntityType.MINECART, new BlockPos(1, 2, 3));
		cart.setNoGravity(true);
		Pig rider = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 3));
		rider.setNoAi(true);
		helper.assertTrue(rider.startRiding(cart, true), "the pig rides the cart");
		MinecartChest chestCart = helper.spawn(EntityType.CHEST_MINECART, new BlockPos(3, 2, 3));
		chestCart.setNoGravity(true);
		chestCart.setItem(0, new ItemStack(Items.DIAMOND, 5));
		UUID cartId = cart.getUUID();
		UUID riderId = rider.getUUID();
		UUID chestCartId = chestCart.getUUID();
		WholeWorldSession session = scene.open("riders");

		helper.runAfterDelay(1, () -> {
			rider.setCustomName(Component.literal("after"));
			chestCart.setItem(1, new ItemStack(Items.IRON_INGOT, 9));
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			Entity riderNow = scene.level.getEntity(riderId);
			helper.assertTrue(riderNow != null && riderNow != rider && !riderNow.hasCustomName(), "the rider is the mark's");
			helper.assertTrue(riderNow.getVehicle() != null && riderNow.getVehicle().getUUID().equals(cartId)
					&& riderNow.getVehicle() == scene.level.getEntity(cartId), "and rides its cart again");
			Entity chestCartNow = scene.level.getEntity(chestCartId);
			helper.assertTrue(chestCartNow instanceof MinecartChest && chestCartNow != chestCart, "the chest cart is replaced");
			MinecartChest restored = (MinecartChest) chestCartNow;
			helper.assertTrue(restored.getItem(0).is(Items.DIAMOND) && restored.getItem(0).getCount() == 5
					&& restored.getItem(1).isEmpty(), "and holds what it held at the mark");
			helper.assertTrue(scene.itemsAround() == 0, "the cart that was taken out dropped nothing: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// A chunk's and a level's data attachments go back to the mark, and one added since goes.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "attachments")
	public static void chunkAndLevelAttachmentsReturn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		LevelChunk chunk = level.getChunkAt(scene.at(1, 1, 1));
		// any saved attachment type will do: on a chunk or a level these two have no behaviour of their own
		chunk.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
		level.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 4);
		scene.afterTest(() -> {
			chunk.removeData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW);
			level.removeData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW);
		});
		WholeWorldSession session = scene.open("attachments");

		helper.runAfterDelay(1, () -> {
			chunk.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 9);
			chunk.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
			level.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 8);
			level.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(chunk.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 3
					&& !chunk.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
					"the chunk's attachment has the mark's value and the later one is gone");
			helper.assertTrue(level.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 4
					&& !level.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
					"the level's attachment has the mark's value and the later one is gone");
			helper.assertTrue(summary.chunkAttachmentsRestored() == 1 && summary.savedDataRestored() >= 1,
					"one chunk's attachments and the level's were put back: " + summary);
			helper.succeed();
		});
	}

	// Who the request names is left exactly as he is, entity or player; everything else still goes back.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "untouched")
	public static void whoTheRequestLeavesIsNotTouched(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig left = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 3));
		left.setNoGravity(true);
		left.setNoAi(true);
		Pig other = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 1));
		other.setNoGravity(true);
		other.setNoAi(true);
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("untouched");

		helper.runAfterDelay(1, () -> {
			left.setCustomName(Component.literal("after"));
			other.setCustomName(Component.literal("after"));
			player.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
		});
		helper.runAfterDelay(2, () -> scene.rewind(session,
				RewindRequest.EVERYTHING.leaving(left.getUUID(), player.getUUID())));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(scene.level.getEntity(left.getUUID()) == left && left.hasCustomName(),
					"the entity the request leaves keeps its object and what it became");
			helper.assertTrue(scene.online(player.getUUID()) == player && player.getInventory().getItem(0).is(Items.DIRT),
					"the player the request leaves keeps his object and his items");
			Entity otherNow = scene.level.getEntity(other.getUUID());
			helper.assertTrue(otherNow != other && otherNow != null && !otherNow.hasCustomName(),
					"an entity it does not name goes back to the mark");
			helper.assertTrue(summary.playersRestored() == 0 && summary.entitiesLeft() >= 1,
					"no player restored, an entity left: " + summary);
			helper.succeed();
		});
	}

	// The apply and its inverse are one journal entry: when a later entry of the caller's journal fails, the world is
	// as it was before the rewind, and the session can rewind again.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "inverse")
	public static void aFailedJournalTakesTheRewindBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = scene.at(1, 2, 3);
		BlockPos placed = scene.at(3, 2, 3);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) scene.level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 1));
		pig.setNoGravity(true);
		pig.setNoAi(true);
		UUID pigId = pig.getUUID();
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		UUID playerId = player.getUUID();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("inverse");
		AtomicRollbackJournal.Outcome[] outcome = new AtomicRollbackJournal.Outcome[1];
		boolean[] standsAfterRollback = new boolean[1];

		helper.runAfterDelay(1, () -> {
			((ChestBlockEntity) scene.level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.COAL, 1));
			scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
			pig.setCustomName(Component.literal("after"));
			player.getInventory().setItem(0, new ItemStack(Items.DIRT, 3));
		});
		helper.runAfterDelay(2, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
			outcome[0] = AtomicRollbackJournal.apply(List.of(rewind.asJournalEntry("gametest.rewind"),
					AtomicRollbackJournal.entry("gametest.fails", () -> {
						throw new IllegalStateException("a later step of the caller fails");
					}, () -> {})));
			rewind.commit();
			standsAfterRollback[0] = rewind.applied() || rewind.committed();
		}));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(outcome[0] != null && outcome[0].fullyRestored(),
					"the journal rolled back cleanly: " + (outcome[0] != null ? outcome[0].status() : "not run"));
			helper.assertTrue(!standsAfterRollback[0], "a rewind taken back cannot be committed");
			helper.assertTrue(((ChestBlockEntity) scene.level.getBlockEntity(chest)).getItem(0).is(Items.COAL),
					"the chest holds what it held before the rewind");
			helper.assertTrue(scene.level.getBlockState(placed).is(Blocks.GOLD_BLOCK), "the placed block is there again");
			Entity pigNow = scene.level.getEntity(pigId);
			helper.assertTrue(pigNow != null && pigNow.hasCustomName(), "the pig is what it was before the rewind");
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(now != null && now.getInventory().getItem(0).is(Items.DIRT),
					"the player holds what he held before the rewind");
			helper.assertTrue(session.state() == HistorySession.State.OPEN && session.usage().journalledBlocks() == 1,
					"the session is open and its journal is whole: " + session.usage());
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			helper.assertTrue(((ChestBlockEntity) scene.level.getBlockEntity(chest)).getItem(0).is(Items.DIAMOND),
					"the second rewind puts the chest back to the mark");
			helper.assertTrue(scene.level.getBlockState(placed).isAir(), "and removes the placed block");
			Entity pigNow = scene.level.getEntity(pigId);
			helper.assertTrue(pigNow != null && !pigNow.hasCustomName(), "the pig is the mark's");
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(now != null && now.getInventory().getItem(0).is(Items.DIAMOND), "the player's items too");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "block_immunity")
	public static void exemptBlocksAndContainerDataSurviveRewindAndInverse(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos replaced = scene.at(1, 2, 1);
		BlockPos contents = scene.at(2, 2, 1);
		BlockPos ordinary = replaced.offset(0, 0, (replaced.getZ() & 15) == 15 ? -1 : 1);
		level.setBlockAndUpdate(replaced, Blocks.CHEST.defaultBlockState());
		level.setBlockAndUpdate(contents, Blocks.BARREL.defaultBlockState());
		level.setBlockAndUpdate(ordinary, Blocks.STONE.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(replaced)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		BarrelBlockEntity keptContents = (BarrelBlockEntity) level.getBlockEntity(contents);
		Pig removed = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 3));
		removed.setNoGravity(true);
		UUID removedId = removed.getUUID();
		WholeWorldSession session = scene.open("block_immunity");
		scene.exemptBlocksAtMark(session, replaced, contents);
		exemptAbsentAtMark(scene, session, removedId);
		RewindRequest request = RewindRequest.by(REWINDER).respectingTimeImmunities();

		helper.runAfterDelay(1, () -> {
			removed.discard();
			((ChestBlockEntity) level.getBlockEntity(replaced)).clearContent();
			level.setBlockAndUpdate(replaced, Blocks.BARREL.defaultBlockState());
			BarrelBlockEntity replacement = (BarrelBlockEntity) level.getBlockEntity(replaced);
			replacement.setItem(0, new ItemStack(Items.COPPER_INGOT, 7));
			keptContents.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
			level.setBlockAndUpdate(ordinary, Blocks.GOLD_BLOCK.defaultBlockState());
			AtomicRollbackJournal.Outcome[] failed = new AtomicRollbackJournal.Outcome[1];
			boolean[] duringApply = new boolean[4];
			WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction rewind = session.prepareRewind(request);
				duringApply[3] = rewind.request().untouched().contains(removedId);
				failed[0] = AtomicRollbackJournal.apply(List.of(rewind.asJournalEntry("gametest.immunity_rewind"),
						AtomicRollbackJournal.entry("gametest.immunity_fails", () -> {
							duringApply[0] = level.getBlockEntity(replaced) == replacement;
							duringApply[1] = level.getBlockEntity(contents) == keptContents;
							duringApply[2] = level.getBlockState(ordinary).is(Blocks.STONE);
							throw new IllegalStateException("later step fails after the rewind");
						}, () -> {})));
			});
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(failed[0] != null && failed[0].fullyRestored() && duringApply[2]
								&& level.getBlockState(ordinary).is(Blocks.GOLD_BLOCK),
						"the ordinary block rewound and the inverse took it back");
				helper.assertTrue(duringApply[0], "the rewind wrote an exempt replacement block");
				helper.assertTrue(duringApply[1], "the rewind replaced the block entity at an exempt position");
				helper.assertTrue(duringApply[3], "the rewind does not say whom a rule leaves out");
				assertExemptContainers(helper, level, replaced, contents, replacement, keptContents);
				scene.rewind(session, request);
			});
			helper.runAfterDelay(2, () -> {
				scene.rewound();
				helper.assertTrue(level.getEntity(removedId) == null, "the rewind recreated an exempt absent entity");
				helper.assertTrue(level.getBlockState(ordinary).is(Blocks.STONE), "the ordinary block returned to the mark");
				assertExemptContainers(helper, level, replaced, contents, replacement, keptContents);
				helper.assertTrue(!TimeImmunities.exemptFromRewind(level, replaced, session.markGameTime(),
								new TimeImmunities.Rewinder(session.source(), REWINDER)),
						"a rule still hears of the whole-world rewind after it is over");
				scene.rewind(session, RewindRequest.EVERYTHING);
			});
			helper.runAfterDelay(3, () -> {
				scene.rewound();
				helper.assertTrue(level.getBlockEntity(replaced) instanceof ChestBlockEntity chest
								&& chest.getItem(0).is(Items.DIAMOND),
						"the next rewind could restore the skipped block and data");
				helper.assertTrue(level.getBlockEntity(contents) instanceof BarrelBlockEntity barrel && barrel.isEmpty(),
						"a request that did not opt in restored the marked inventory");
				helper.assertTrue(level.getEntity(removedId) instanceof Pig,
						"a request that did not opt in restored the marked entity");
				helper.succeed();
			});
		});
	}

	private static void exemptAbsentAtMark(WorldHistoryScene scene, WholeWorldSession session, UUID uuid) {
		if (!absentRuleRegistered) {
			TimeImmunities.registerRewindEntities(JojoMod.resLoc("gametest_world_history_absent"), (level, id, point, rewinder) -> {
				AbsentExemption active = absentExemption;
				return active != null && active.level() == level && active.uuid().equals(id)
						&& point == active.session().markGameTime()
						&& rewinder.equals(new TimeImmunities.Rewinder(active.session().source(), REWINDER));
			});
			absentRuleRegistered = true;
		}
		absentExemption = new AbsentExemption(scene.level, uuid, session);
		scene.afterTest(() -> absentExemption = null);
	}

	private static void assertExemptContainers(GameTestHelper helper, ServerLevel level, BlockPos replaced,
			BlockPos contents, BarrelBlockEntity replacement, BarrelBlockEntity keptContents) {
		helper.assertTrue(level.getBlockState(replaced).is(Blocks.BARREL) && level.getBlockEntity(replaced) == replacement
						&& replacement.getItem(0).is(Items.COPPER_INGOT) && replacement.getItem(0).getCount() == 7,
				"the exempt replacement must keep its block entity and contents");
		helper.assertTrue(level.getBlockEntity(contents) == keptContents && keptContents.getItem(0).is(Items.IRON_INGOT)
						&& keptContents.getItem(0).getCount() == 3, "the exempt barrel must keep its changed data");
	}

	// When a session opens, is refused, may rewind, and closes; and who is told.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "sessions")
	public static void sessionsOpenAreRefusedAndClose(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		List<String> closed = new ArrayList<>();
		String mark = "gametest_sessions_";
		NeoForge.EVENT_BUS.addListener(HistorySessionClosedEvent.class, event -> {
			if (event.getSession().source().getPath().startsWith(mark)) {
				closed.add(event.getSession().source().getPath().substring(mark.length()) + ":" + event.getReason());
			}
		});
		ServerPlayer owner = scene.player(2.5, 2.0, 2.5);
		WholeWorldSession first = scene.open("sessions_first");
		WholeWorldSession owned = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_sessions_owned"), owner.getUUID()));
		OpenResult<WholeWorldSession> third = WorldHistory.openWholeWorld(scene.server,
				WholeWorldRequest.of(JojoMod.resLoc("gametest_sessions_third"), null));
		helper.assertTrue(!third.opened() && third.refusal() == HistoryRefusal.SESSION_LIMIT,
				"a third whole-world session is refused: " + third.refusal());
		helper.assertTrue(WorldHistory.canOpenWholeWorld(scene.server) == HistoryRefusal.SESSION_LIMIT,
				"and the question says so beforehand");
		helper.assertTrue(first.prepareRewind(RewindRequest.EVERYTHING).refusal() == HistoryRefusal.SESSION_NOT_SAMPLED,
				"a session cannot rewind before its mark is taken");
		helper.assertTrue(WorldHistory.sessions(scene.server).size() == 2
				&& WorldHistory.find(scene.server, owned.id()).orElse(null) == owned, "open sessions can be found");

		helper.runAfterDelay(1, () -> {
			RewindTransaction outside = first.prepareRewind(RewindRequest.EVERYTHING);
			helper.assertTrue(!outside.ready() && outside.refusal() == HistoryRefusal.NOT_AT_SAFE_POINT && !outside.run(),
					"outside the safe point a rewind is refused: " + outside.refusal());
			scene.server.getPlayerList().remove(owner);
			helper.assertTrue(owned.state() == HistorySession.State.CLOSED
					&& owned.closeReason() == HistoryCloseReason.OWNER_LOGOUT, "its owner's logout closes a session");
			// a mark set later than the first session's
			WholeWorldSession later = scene.open("sessions_later");
			helper.runAfterDelay(2, () -> scene.rewind(first, RewindRequest.EVERYTHING));
			helper.runAfterDelay(3, () -> {
				scene.rewound();
				helper.assertTrue(later.state() == HistorySession.State.CLOSED
						&& later.closeReason() == HistoryCloseReason.MARK_UNDONE,
						"a rewind to an earlier mark ends the session whose mark it undid: " + later.closeReason());
				helper.assertTrue(first.state() == HistorySession.State.OPEN, "the session that rewound goes on");
				helper.assertTrue(WorldHistory.barrier(scene.server, JojoMod.resLoc("gametest_barrier")) == 1
						&& first.closeReason() == HistoryCloseReason.BARRIER, "a barrier closes every whole-world session");
				first.close();
				helper.assertTrue(closed.equals(List.of("owned:OWNER_LOGOUT", "later:MARK_UNDONE", "first:BARRIER")),
						"each close was told once, with its reason: " + closed);
				helper.succeed();
			});
		});
	}
}
