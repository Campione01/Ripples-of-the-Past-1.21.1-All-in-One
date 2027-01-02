package rotp.core.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.LeavesStandRightClickItems;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.input.AbilityInputState;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.StandHandsTrackingGameTests.RecordingConnection;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.subsystems.entity_externalcontainer.ModdedContainerClickType;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.entity_externalcontainer.packet.ClExtendedContainerClickPacket;
import rotp.core.subsystems.entity_useitem.ClStandClickPacket;
import rotp.core.subsystems.entity_useitem.HitResultSync;
import rotp.core.subsystems.entity_useitem.ServerSideLivingClick;
import rotp.core.subsystems.entity_useitem.StandItemUse;
import rotp.core.subsystems.entity_useitem.VanillaItemUseAsAction;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * G9: a Stand uses what it holds on its user's right click, through the packet's server handler as the client sends it. The client's
 * own part (who gets the press, the HUD) cannot be loaded here: its source is read for the wiring, and the in-game pass plays it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandItemUseGameTests {
	private static final List<String> CORE_HUMANOIDS = List.of("star_platinum", "the_world", "crazy_diamond", "gold_experience",
			"magicians_red", "silver_chariot", "hierophant_green");
	private static final List<String> LANGUAGES = List.of("en_us", "en_pt", "es_es", "es_ve", "it_it", "ja_jp", "lzh", "pt_br", "ru_ru",
			"uk_ua", "zh_cn", "zh_tw", "de_de", "fr_fr", "ko_kr");
	/** To a block this far before the user, on {@link #onOpenGround}. */
	private static final int ONLY_THE_USER_REACHES_BLOCKS = 4;

	private StandItemUseGameTests() {}

	@GameTest(template = "empty", batch = "stand_placement_reach")
	public static void standPlacementUsesThePlayersBlockReach(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandReach")) {
			Vec3 feet = scene.user.position().add(0, 0, 0.375);
			scene.user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			scene.stand.setPos(feet.add(0, 0, -1));
			Vec3 eye = scene.user.getEyePosition();
			BlockPos near = BlockPos.containing(eye).south(5);
			BlockPos far = near.south();
			var level = scene.level();
			var oldNear = level.getBlockState(near);
			var oldFar = level.getBlockState(far);
			var oldPlacement = level.getBlockState(near.north());
			try {
				scene.equipBlocks(3);
				level.setBlockAndUpdate(near.north(), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(near, Blocks.STONE.defaultBlockState());
				BlockHitResult hit = new BlockHitResult(new Vec3(eye.x, eye.y, near.getZ()), Direction.NORTH, near, false);
				helper.assertTrue(hit.getLocation().closerThan(eye, scene.user.blockInteractionRange())
						&& !ServerSideLivingClick.canInteractWithBlock(scene.stand, near, 1),
						"Fixture: the face must be in player reach only");
				scene.click(1, hit);
				helper.assertTrue(level.getBlockState(near.north()).is(Blocks.COBBLESTONE)
						&& scene.stand.getMainHandItem().getCount() == 2 && scene.user.getMainHandItem().isEmpty(),
						"The Stand one block behind did not place from its own stack at the face 4.125 blocks from the user");

				level.setBlockAndUpdate(near.north(), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(near, Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(far, Blocks.STONE.defaultBlockState());
				BlockHitResult beyond = new BlockHitResult(new Vec3(eye.x, eye.y, far.getZ()), Direction.NORTH, far, false);
				scene.click(2, beyond);
				helper.assertTrue(level.getBlockState(near).isAir() && scene.stand.getMainHandItem().getCount() == 2,
						"An out-of-reach click placed a block or spent one");

				scene.user.getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(5.5);
				StandItemInput.handlePacket(StandItemInput.Action.SWAP_HANDS, scene.stand, scene.user);
				scene.click(3, beyond);
				helper.assertTrue(level.getBlockState(near).is(Blocks.COBBLESTONE)
						&& scene.stand.getOffhandItem().getCount() == 1, "The off hand ignored the user's extended reach");
				String click = source("client/input/StandVanillaClickInput.java");
				helper.assertTrue(click.contains("mc.player.pick(mc.player.blockInteractionRange(),")
						&& click.contains("mc.getCameraEntity() != mc.player && !stand.isManuallyControlled() && (target"),
						"The placement pick must follow the player when the camera is elsewhere, and the Stand itself while it is steered");
			}
			finally {
				level.setBlockAndUpdate(near.north(), oldPlacement);
				level.setBlockAndUpdate(near, oldNear);
				level.setBlockAndUpdate(far, oldFar);
			}
		}
		helper.succeed();
	}

	/** Near by, and where only its user's hand would reach; a wall is what the water stands against. */
	@GameTest(template = "empty", batch = "stand_use_aim")
	public static void aStandPoursAndFillsABucketWhereItsUserLooks(GameTestHelper helper) {
		for (InteractionHand hand : InteractionHand.values()) {
			boolean standReaches = hand == InteractionHand.MAIN_HAND;
			try (Scene scene = new Scene(helper, "StandBucket")) {
				onOpenGround(scene, at -> {
					ServerLevel level = scene.level();
					BlockPos wall = at.above(2).south(standReaches ? 2 : ONLY_THE_USER_REACHES_BLOCKS);
					level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
					BlockHitResult aimed = scene.aimed();
					helper.assertTrue(aimed.getBlockPos().equals(wall)
							&& ServerSideLivingClick.canInteractWithBlock(scene.stand, wall, 1) == standReaches, "Fixture: the user aims at " + aimed.getBlockPos());
					scene.stand.setItemInHand(hand, new ItemStack(Items.WATER_BUCKET));
					int swings = swings(scene, hand, () -> scene.click(1, aimed));
					helper.assertTrue(level.getFluidState(wall.north()).isSource() && scene.stand.getItemInHand(hand).is(Items.BUCKET) && swings == 1,
							"The " + hand + " must pour before the wall and reach out once; there is " + level.getBlockState(wall.north())
									+ ", it holds " + scene.stand.getItemInHand(hand) + ", swings " + swings);
					swings = swings(scene, hand, () -> scene.click(2, aimed));
					helper.assertTrue(level.getFluidState(wall.north()).isEmpty() && scene.stand.getItemInHand(hand).is(Items.WATER_BUCKET) && swings == 1,
							"The " + hand + " must take the water up again and reach out once; there is " + level.getBlockState(wall.north())
									+ ", it holds " + scene.stand.getItemInHand(hand) + ", swings " + swings);
				});
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_use_aim")
	public static void aChestOnlyTheUserReachesStaysShutAsTheStandThrows(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandRing")) {
			onOpenGround(scene, at -> {
				BlockPos chest = at.above(2).south(ONLY_THE_USER_REACHES_BLOCKS);
				scene.level().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				BlockHitResult aimed = scene.aimed();
				helper.assertTrue(aimed.getBlockPos().equals(chest) && !ServerSideLivingClick.canInteractWithBlock(scene.stand, chest, 1),
						"Fixture: the user aims at " + aimed.getBlockPos());
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 3));
				scene.click(1, aimed);
				helper.assertTrue(scene.entities.made(Snowball.class).size() == 1 && scene.stand.getMainHandItem().getCount() == 2
						&& scene.user.containerMenu == scene.user.inventoryMenu, "The Stand must throw one snowball and leave the chest shut; it threw "
								+ scene.entities.made(Snowball.class) + ", its user has " + scene.user.containerMenu + " open");
			});
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_use_aim")
	public static void aStandPutsABoatDownWhereItsUserLooks(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandBoat")) {
			onOpenGround(scene, at -> {
				scene.user.setXRot(45);
				BlockHitResult aimed = scene.aimed();
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.OAK_BOAT));
				scene.click(1, aimed);
				List<Boat> boats = scene.entities.made(Boat.class);
				helper.assertTrue(boats.size() == 1 && boats.get(0).position().distanceTo(aimed.getLocation()) < 0.01D
						&& scene.stand.getMainHandItem().isEmpty(), "The boat must lie at " + aimed.getLocation() + "; there are " + boats
								+ ", in the Stand's hand " + scene.stand.getMainHandItem());
			});
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aStandReachesOutToPlaceButNotToDrawOrToBlock(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandSwing")) {
			scene.equipBlocks(2);
			int placing = swings(scene, InteractionHand.MAIN_HAND, () -> scene.place(1, 1));
			helper.assertTrue(placing == 1, "A placed block shows " + placing + " swings");
			scene.stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.ARROW));
			long click = 2;
			for (var held : List.of(Items.SHIELD, Items.BOW)) {
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(held));
				long generation = click++;
				int beginning = swings(scene, InteractionHand.MAIN_HAND, () -> scene.click(generation));
				helper.assertTrue(scene.stand.isUsingItem() && beginning == 0,
						held + " in use: " + scene.stand.isUsingItem() + ", swings on top of its own clip: " + beginning);
				AbilityInput.keyReleaseFromNetwork(InputKeyId.STAND_ITEM_RMB, scene.user, generation);
				LivingComponentAction.getComponent(scene.stand).setAction(null, SyncType.NO_SYNC);
			}
		}
		helper.succeed();
	}

	/** How often those who see the Stand are told that this hand swings while this runs. */
	private static int swings(Scene scene, InteractionHand hand, Runnable run) {
		RecordingConnection viewer = new RecordingConnection(scene.user);
		var tracked = scene.level().getChunkSource().chunkMap.entityMap.get(scene.stand.getId());
		tracked.seenBy.add(viewer);
		try {
			run.run();
		}
		finally {
			tracked.seenBy.remove(viewer);
		}
		int action = hand == InteractionHand.MAIN_HAND ? ClientboundAnimatePacket.SWING_MAIN_HAND : ClientboundAnimatePacket.SWING_OFF_HAND;
		return (int) viewer.packets.stream().filter(packet -> packet instanceof ClientboundAnimatePacket swing
				&& swing.getId() == scene.stand.getId() && swing.getAction() == action).count();
	}

	/** The user looks south over open ground from its northern edge, the Stand stands one block behind; all is put back in the same tick. */
	private static void onOpenGround(Scene scene, Consumer<BlockPos> test) {
		Vec3 feet = scene.user.position().add(0, 0, 0.375);
		scene.user.moveTo(feet.x, feet.y, feet.z, 0, 0);
		// a new player's head is turned anyhow
		scene.user.setYHeadRot(0);
		scene.stand.setPos(feet.add(0, 0, -1));
		BlockPos at = scene.user.blockPosition();
		ServerLevel level = scene.level();
		int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		Map<BlockPos, BlockState> before = new LinkedHashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, 0), at.offset(1, 3, 5))) {
			before.put(pos.immutable(), level.getBlockState(pos));
		}
		try {
			before.keySet().forEach(pos -> level.setBlock(pos,
					(pos.getY() < at.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), quietly));
			test.accept(at);
		}
		finally {
			before.forEach((pos, state) -> level.setBlock(pos, state, quietly));
		}
	}

	@GameTest(template = "empty", batch = "stand_hand_counts", timeoutTicks = 80)
	public static void swapKeyPlacementsStayVisibleUntilRecall(GameTestHelper helper) {
		Scene scene = new Scene(helper, "StandCounts");
		FakePlayer watcher = new FakePlayer(scene.level(), new GameProfile(UUID.randomUUID(), "StandCounter"));
		RecordingConnection owner = new RecordingConnection(scene.user);
		RecordingConnection other = new RecordingConnection(watcher);
		var tracked = scene.level().getChunkSource().chunkMap.entityMap.get(scene.stand.getId());
		helper.testInfo.addListener(new GameTestListener() {
			private void close() {
				tracked.seenBy.remove(owner);
				tracked.seenBy.remove(other);
				scene.close();
				watcher.discard();
			}
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
		});
		scene.user.setNoGravity(true);
		tracked.seenBy.add(owner);
		tracked.seenBy.add(other);
		scene.user.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 15));
		StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, scene.stand, scene.user);
		helper.assertTrue(scene.user.getMainHandItem().isEmpty() && scene.stand.getMainHandItem().getCount() == 15,
				"The swap key did not give the stack to the Stand");
		// Make vanilla's comparison report no change, including during each placement.
		var last = vanillaHands(scene.stand);
		last.set(0, scene.stand.getMainHandItem().copy());
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			checkViewers(scene, owner, other, 15);
			last.set(0, scene.stand.getMainHandItem().copyWithCount(14));
			scene.place(1, 14);
			checkViewers(scene, owner, other, 14);
		}).thenIdle(5).thenExecute(() -> {
			last.set(0, scene.stand.getMainHandItem().copyWithCount(13));
			scene.place(2, 13);
			checkViewers(scene, owner, other, 13);
		}).thenIdle(30).thenExecute(() -> {
			helper.assertTrue(shown(owner, scene.stand) == -1 && shown(other, scene.stand) == -1,
					"Unchanged hands were sent again");
			scene.entities.resume();
			scene.power.getPowerType().forceUnsummon(scene.user, scene.power);
			helper.assertTrue(scene.droppedBlocks() == 13, "The recalled Stand did not drop the shown thirteen blocks");
		}).thenSucceed();
	}

	@SuppressWarnings("unchecked")
	private static List<ItemStack> vanillaHands(StandEntity stand) {
		try {
			Field field = LivingEntity.class.getDeclaredField("lastHandItemStacks");
			field.setAccessible(true);
			return (List<ItemStack>) field.get(stand);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Cannot set up the vanilla hand comparison", error);
		}
	}

	private static void checkViewers(Scene scene, RecordingConnection owner, RecordingConnection other, int count) {
		int mine = shown(owner, scene.stand);
		int theirs = shown(other, scene.stand);
		scene.helper.assertTrue(mine == count && theirs == count,
				"Expected " + count + " in both views without vanilla detection, got " + mine + " and " + theirs);
		owner.packets.clear();
		other.packets.clear();
	}

	@GameTest(template = "empty")
	public static void aLockedThrowableStaysInTheHand(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandLockedUse")) {
			var key = JojoMod.resLoc("test_locked_use");
			ItemStack display = new ItemStack(Items.SNOWBALL, 3);
			helper.assertTrue(StandHeldItemLocks.lock(scene.stand, InteractionHand.MAIN_HAND, key)
					&& StandHeldItemLocks.set(scene.stand, InteractionHand.MAIN_HAND, key, display), "Could not lock the snowballs");
			scene.click(1);
			var thrown = scene.level().getEntitiesOfClass(Snowball.class, scene.stand.getBoundingBox().inflate(8),
					ball -> ball.getOwner() == scene.stand);
			thrown.forEach(Snowball::discard);
			helper.assertTrue(thrown.isEmpty() && scene.stand.getMainHandItem() == display && display.getCount() == 3,
					"A click used the locked display snowballs");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aLockedMainHandStillOpensADoor(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandLockedDoor")) {
			var key = JojoMod.resLoc("test_locked_door");
			ItemStack display = new ItemStack(Items.COBBLESTONE, 15);
			helper.assertTrue(StandHeldItemLocks.lock(scene.stand, InteractionHand.MAIN_HAND, key)
					&& StandHeldItemLocks.set(scene.stand, InteractionHand.MAIN_HAND, key, display), "Could not lock the blocks");
			BlockPos pos = BlockPos.containing(scene.stand.getEyePosition()).south();
			var level = scene.level();
			var support = level.getBlockState(pos.below());
			var lower = level.getBlockState(pos);
			var upper = level.getBlockState(pos.above());
			try {
				level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
				var door = Blocks.OAK_DOOR.defaultBlockState();
				level.setBlock(pos, door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				level.setBlock(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				scene.click(1, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
				helper.assertTrue(level.getBlockState(pos).getValue(DoorBlock.OPEN)
						&& scene.stand.getMainHandItem() == display && display.getCount() == 15,
						"A locked block prevented the empty-hand door interaction");
			}
			finally {
				level.setBlock(pos.above(), upper, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				level.setBlock(pos, lower, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				level.setBlockAndUpdate(pos.below(), support);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void eachStandPlacementUpdatesBothViewers(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandBuilder")) {
			FakePlayer watcher = new FakePlayer(scene.level(), new GameProfile(UUID.randomUUID(), "StandWatcher"));
			RecordingConnection owner = new RecordingConnection(scene.user);
			RecordingConnection other = new RecordingConnection(watcher);
			ChunkMap.TrackedEntity tracked = scene.level().getChunkSource().chunkMap.entityMap.get(scene.stand.getId());
			helper.assertTrue(tracked != null, "Fixture: the Stand is not tracked");
			tracked.seenBy.add(owner);
			tracked.seenBy.add(other);
			try {
				scene.equipBlocks(15);
				for (int click = 1; click <= 2; click++) {
					owner.packets.clear();
					other.packets.clear();
					scene.place(click, 15 - click);
					int mine = shown(owner, scene.stand);
					int theirs = shown(other, scene.stand);
					helper.assertTrue(mine == 15 - click && theirs == mine,
							"After placement " + click + " the Stand holds " + (15 - click)
							+ " but the owner and watcher received " + mine + " and " + theirs + " (-1 means no update)");
				}
			}
			finally {
				tracked.seenBy.remove(owner);
				tracked.seenBy.remove(other);
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				watcher.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void recallDropsExactlyTheLastShownCount(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandRecall")) {
			RecordingConnection owner = new RecordingConnection(scene.user);
			var tracked = scene.level().getChunkSource().chunkMap.entityMap.get(scene.stand.getId());
			tracked.seenBy.add(owner);
			try {
				scene.user.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 15));
				StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, scene.stand, scene.user);
				helper.assertTrue(scene.user.getMainHandItem().isEmpty() && scene.stand.getMainHandItem().getCount() == 15,
						"The original stack was not transferred to the Stand");
				scene.stand.detectEquipmentUpdates();
				scene.user.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 4));
				scene.place(1, 14);
				scene.user.drop(scene.user.getInventory().removeItem(0, 1), false);
				ItemStack moved = scene.user.getInventory().removeItem(0, 3);
				scene.user.getInventory().setItem(5, moved);
				int ownDrop = scene.droppedBlocks();
				scene.power.getPowerType().forceUnsummon(scene.user, scene.power);
				int dropped = scene.droppedBlocks() - ownDrop;
				helper.assertTrue(dropped == 14 && scene.stand.getMainHandItem().isEmpty()
						&& ownDrop == 1 && scene.user.getInventory().countItem(Items.COBBLESTONE) == 3 && shown(owner, scene.stand) == dropped,
						"Recall dropped " + dropped + " after showing " + shown(owner, scene.stand));
			}
			finally {
				tracked.seenBy.remove(owner);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void logoutSavesTheRemainingStandBlocksOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandLogout")) {
			scene.equipBlocks(15);
			scene.place(1, 14);
			EventHandler.onStandUserLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(scene.user));
			CompoundTag saved = scene.user.saveWithoutId(new CompoundTag());
			FakePlayer returning = new FakePlayer(scene.level(), scene.user.getGameProfile());
			try {
				returning.getInventory().load(saved.getList("Inventory", Tag.TAG_COMPOUND));
				helper.assertTrue(returning.getInventory().countItem(Items.COBBLESTONE) == 14
						&& scene.stand.getMainHandItem().isEmpty() && scene.droppedBlocks() == 0,
						"Logout did not save the fourteen remaining blocks exactly once");
			}
			finally {
				returning.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aLockedCopyCannotPlaceOrBecomeReloadedStock(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandCopy")) {
			var lock = JojoMod.resLoc("test_hand_copy");
			helper.assertTrue(StandHeldItemLocks.lock(scene.stand, InteractionHand.MAIN_HAND, lock)
					&& StandHeldItemLocks.set(scene.stand, InteractionHand.MAIN_HAND, lock, new ItemStack(Items.COBBLESTONE, 15)),
					"Could not set up the locked copy");
			scene.stand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE, 4));
			scene.place(1, 15);
			StandEntity loaded = (StandEntity) scene.stand.getType().create(scene.level());
			loaded.load(scene.stand.saveWithoutId(new CompoundTag()));
			helper.assertTrue(loaded.getMainHandItem().isEmpty() && loaded.getOffhandItem().is(Items.COBBLESTONE)
					&& loaded.getOffhandItem().getCount() == 3, "The save promoted a locked copy or lost the free hand");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void removedHandsCannotTakeFromTheUser(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandDeath")) {
			scene.equipBlocks(15);
			scene.place(1, 14);
			scene.user.setHealth(0);
			scene.user.remove(Entity.RemovalReason.KILLED);
			scene.stand.tick();
			helper.assertTrue(scene.stand.isRemoved() && scene.droppedBlocks() == 14
					&& scene.stand.getMainHandItem().isEmpty(), "The dead user's Stand lost or doubled the remainder");
		}
		try (Scene scene = new Scene(helper, "StandRemoval")) {
			PlayerExternalContainers menus = PlayerExternalContainers.get(scene.user);
			int id = menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				scene.equipBlocks(15);
				scene.place(1, 14);
				scene.stand.remove(Entity.RemovalReason.KILLED);
				scene.user.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 3));
				scene.user.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 5));
				StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, scene.stand, scene.user);
				ModdedContainerClickType.clicked(scene.user.inventoryMenu, InventoryMenu.INV_SLOT_START, 0,
						ModdedContainerClickType.STAND_QUICK_MOVE, scene.user);
				helper.assertTrue(scene.droppedBlocks() == 14 && scene.stand.getMainHandItem().isEmpty()
						&& scene.user.getInventory().countItem(Items.COBBLESTONE) == 8,
						"An input arriving after removal put blocks into a dead Stand");
			}
			finally {
				menus.closeMenu(id);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aChestAStandOpensPutsNothingIntoItsUsersBag(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandChest")) {
			var level = scene.level();
			BlockPos pos = BlockPos.containing(scene.stand.getEyePosition()).south();
			var before = level.getBlockState(pos);
			var above = level.getBlockState(pos.above());
			PlayerExternalContainers menus = PlayerExternalContainers.get(scene.user);
			int handsId = menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
				((Container) level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.DIAMOND, 5));
				scene.equipBlocks(3);
				scene.click(1, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
				var chest = scene.user.containerMenu;
				helper.assertTrue(chest != scene.user.inventoryMenu && chest.getSlot(0).getItem().is(Items.DIAMOND),
						"Fixture: the Stand did not open the chest");
				for (var menu : List.of(chest, menus.getContainer(handsId))) {
					PlayerExternalContainers.click(menu, 0, 0, ModdedContainerClickType.SWAP, scene.user);
					PlayerExternalContainers.click(menu, 0, 0, ModdedContainerClickType.QUICK_MOVE, scene.user);
				}
				PlayerExternalContainers.click(chest, 0, Inventory.SLOT_OFFHAND, ModdedContainerClickType.SWAP, scene.user);
				helper.assertTrue(scene.user.getInventory().isEmpty() && chest.getSlot(0).getItem().getCount() == 5
						&& scene.stand.getMainHandItem().getCount() == 3,
						"A key or a shift-click carried something past the Stand; in the bag " + scene.user.getInventory().items
								+ ", in the chest " + chest.getSlot(0).getItem() + ", in the Stand's hand " + scene.stand.getMainHandItem());
				PlayerExternalContainers.click(chest, 0, 0, ModdedContainerClickType.PICKUP, scene.user);
				scene.user.closeContainer();
				List<ItemEntity> fallen = level.getEntitiesOfClass(ItemEntity.class, scene.stand.getBoundingBox().inflate(1),
						item -> item.getItem().is(Items.DIAMOND));
				helper.assertTrue(scene.user.getInventory().isEmpty() && fallen.size() == 1 && fallen.get(0).getItem().getCount() == 5,
						"What was on the cursor must fall at the Stand; in the bag " + scene.user.getInventory().items + ", there " + fallen);
			}
			finally {
				menus.closeMenu(handsId);
				level.setBlockAndUpdate(pos, before);
				level.setBlockAndUpdate(pos.above(), above);
				level.getEntitiesOfClass(ItemEntity.class, scene.stand.getBoundingBox().inflate(4)).forEach(ItemEntity::discard);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void anEnderChestAStandOpensIsItsUsersOwn(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandEnderChest")) {
			var level = scene.level();
			BlockPos pos = BlockPos.containing(scene.stand.getEyePosition()).south();
			var before = level.getBlockState(pos);
			var above = level.getBlockState(pos.above());
			PlayerExternalContainers menus = PlayerExternalContainers.get(scene.user);
			int handsId = menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(pos, Blocks.ENDER_CHEST.defaultBlockState());
				scene.equipBlocks(3);
				scene.click(1, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
				var chest = scene.user.containerMenu;
				helper.assertTrue(chest != scene.user.inventoryMenu, "Fixture: the Stand did not open the ender chest");
				PlayerExternalContainers.click(menus.getContainer(handsId), 0, 0, ModdedContainerClickType.PICKUP, scene.user);
				PlayerExternalContainers.click(chest, 0, 0, ModdedContainerClickType.PICKUP, scene.user);
				ItemStack kept = scene.user.getEnderChestInventory().getItem(0);
				helper.assertTrue(kept.is(Items.COBBLESTONE) && kept.getCount() == 3 && scene.stand.getMainHandItem().isEmpty(),
						"What the Stand put in must be in its user's ender chest; there " + kept + ", in the Stand's hand "
								+ scene.stand.getMainHandItem());

				Vec3 at = scene.user.position();
				scene.user.setPos(at.add(20, 0, 0));
				boolean openForTheStand = chest.stillValid(scene.user);
				scene.user.setPos(at);
				scene.power.getPowerType().forceUnsummon(scene.user, scene.power);
				helper.assertTrue(openForTheStand && !chest.stillValid(scene.user),
						"It must stay open while the Stand is there, wherever its user is, and close with the recall; open before "
								+ openForTheStand);
			}
			finally {
				menus.closeMenu(handsId);
				scene.user.closeContainer();
				level.setBlockAndUpdate(pos, before);
				level.setBlockAndUpdate(pos.above(), above);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void whatOnlyAPlayerPutsOnOrTakesInStaysInTheStandsHand(GameTestHelper helper) {
		ItemStack cap = ModItems.CLOTHES_BASE_ITEM.get().showcasePiece(helper.getLevel().registryAccess()
				.registryOrThrow(JojoRegistries.CLOTHES_SETS_REG_KEY).getHolderOrThrow(
						ResourceKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, JojoMod.resLoc("jotaro_p3_anime"))));
		ItemStack disc = StandDiscItem.withStand(new StandInstance(
				JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"))));
		try (Scene scene = new Scene(helper, "StandWears")) {
			long generation = 0;
			// a sheet for the camera
			scene.stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.PAPER));
			for (ItemStack given : List.of(new ItemStack(Items.IRON_HELMET), cap, disc, ModItems.STAND_ARROW_SHARD.toStack(),
					ModItems.POLAROID.toStack())) {
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, given.copy());
				scene.click(++generation);
				helper.assertTrue(ItemStack.matches(scene.stand.getMainHandItem(), given) && scene.stand.getOffhandItem().is(Items.PAPER),
						"The Stand used up " + given + "; in its hands " + scene.stand.getMainHandItem() + " and " + scene.stand.getOffhandItem());
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aResultGivenToAStandIsPaidForEachTime(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandResult")) {
			PlayerExternalContainers menus = PlayerExternalContainers.get(scene.user);
			int handsId = menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				scene.user.giveExperienceLevels(5);
				AnvilMenu anvil = new AnvilMenu(1, scene.user.getInventory());
				anvil.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.IRON_SWORD));
				anvil.setItemName("Emerald Splash");
				ctrlClick(scene, anvil, AnvilMenu.RESULT_SLOT, 2);
				helper.assertTrue(scene.stand.getMainHandItem().is(Items.IRON_SWORD) && scene.stand.getOffhandItem().isEmpty()
						&& anvil.getSlot(AnvilMenu.INPUT_SLOT).getItem().isEmpty() && scene.user.experienceLevel == 4,
						"One sword renamed once costs one level of five; the Stand holds " + scene.stand.getMainHandItem() + " and "
								+ scene.stand.getOffhandItem() + ", the user has " + scene.user.experienceLevel);

				WanderingTrader trader = EntityType.WANDERING_TRADER.create(scene.level());
				trader.moveTo(scene.user.position());
				trader.setTradingPlayer(scene.user);
				trader.getOffers().clear();
				trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), new ItemStack(Items.ARROW, 4), 9, 0, 0.0F));
				MerchantMenu trade = new MerchantMenu(2, scene.user.getInventory(), trader);
				trade.getSlot(0).set(new ItemStack(Items.EMERALD, 5));
				scene.stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STICK));
				ctrlClick(scene, trade, 2, 1);
				helper.assertTrue(trade.getSlot(0).getItem().getCount() == 5 && scene.stand.isHolding(Items.IRON_SWORD)
						&& scene.stand.isHolding(Items.STICK), "Full hands take nothing, so nothing is paid; left to pay with "
								+ trade.getSlot(0).getItem());
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				ctrlClick(scene, trade, 2, 3);
				helper.assertTrue(scene.stand.getMainHandItem().is(Items.ARROW) && scene.stand.getMainHandItem().getCount() == 8
						&& trade.getSlot(0).getItem().getCount() == 1,
						"Five emeralds buy four arrows for two of them twice, not a third time; the Stand holds "
								+ scene.stand.getMainHandItem() + ", left to pay with " + trade.getSlot(0).getItem());
			}
			finally {
				menus.closeMenu(handsId);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theFirstSlotAnswersCtrlClickAndTheStandsOwnSlotsDoNot(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandFirstSlot")) {
			PlayerExternalContainers menus = PlayerExternalContainers.get(scene.user);
			// as after many summons: each opens the menu of the Stand's hands anew
			for (int summon = 0; summon < 130; summon++) {
				menus.closeMenu(menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow());
			}
			int handsId = menus.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				ChestMenu chest = ChestMenu.threeRows(1, scene.user.getInventory(), new SimpleContainer(27));
				chest.getSlot(0).set(new ItemStack(Items.DIAMOND, 5));
				ctrlClick(scene, chest, 0, 1);
				helper.assertTrue(chest.getSlot(0).getItem().isEmpty() && scene.stand.getMainHandItem().getCount() == 5,
						"The first slot of a chest did not go to the Stand; there " + chest.getSlot(0).getItem() + ", in the Stand's hand "
								+ scene.stand.getMainHandItem());
				AbstractContainerMenu hands = menus.getContainer(handsId);
				clickMenu(scene, hands, 0, Inventory.SLOT_OFFHAND, ModdedContainerClickType.SWAP);
				helper.assertTrue(scene.stand.getMainHandItem().isEmpty() && scene.stand.getOffhandItem().getCount() == 5,
						"The key that swaps the hands does nothing in the Stand's; they hold " + scene.stand.getMainHandItem() + " and "
								+ scene.stand.getOffhandItem());
				clickMenu(scene, hands, 1, Inventory.SLOT_OFFHAND, ModdedContainerClickType.SWAP);
				// a changed client may name a slot that does not exist
				clickMenu(scene, hands, -1, Inventory.SLOT_OFFHAND, ModdedContainerClickType.SWAP);
				clickMenu(scene, hands, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, Inventory.SLOT_OFFHAND, ModdedContainerClickType.SWAP);
				ctrlClick(scene, hands, 0, 2);
				ctrlClick(scene, hands, 1, 2);
				helper.assertTrue(scene.stand.getMainHandItem().getCount() == 5 && scene.stand.getOffhandItem().isEmpty(),
						"From the Stand's hands into the same hands nothing moves; they hold " + scene.stand.getMainHandItem() + " and "
								+ scene.stand.getOffhandItem());

				EnchantmentMenu enchanting = new EnchantmentMenu(2, scene.user.getInventory());
				ctrlClick(scene, enchanting, 0, 1);
				ctrlClick(scene, chest, 0, 1);
				helper.assertTrue(enchanting.getSlot(0).getItem().getCount() == 1 && chest.getSlot(0).getItem().getCount() == 4
						&& scene.stand.getMainHandItem().isEmpty(), "One of five fits into an enchanting table, four go back into the chest; there "
								+ enchanting.getSlot(0).getItem() + " and " + chest.getSlot(0).getItem());

				InventoryMenu crafting = scene.user.inventoryMenu;
				crafting.getSlot(InventoryMenu.CRAFT_SLOT_START).set(new ItemStack(Items.OAK_LOG, 2));
				ctrlClick(scene, crafting, InventoryMenu.RESULT_SLOT, 3);
				helper.assertTrue(scene.stand.getMainHandItem().is(Items.OAK_PLANKS) && scene.stand.getMainHandItem().getCount() == 8
						&& crafting.getSlot(InventoryMenu.CRAFT_SLOT_START).getItem().isEmpty(),
						"Two logs make eight planks and are gone; the Stand holds " + scene.stand.getMainHandItem() + ", left to craft with "
								+ crafting.getSlot(InventoryMenu.CRAFT_SLOT_START).getItem());
			}
			finally {
				menus.closeMenu(handsId);
			}
		}
		helper.succeed();
	}

	private static void ctrlClick(Scene scene, AbstractContainerMenu menu, int slot, int times) {
		for (int click = 0; click < times; click++) {
			clickMenu(scene, menu, slot, 0, ModdedContainerClickType.STAND_QUICK_MOVE);
		}
	}

	/** Through the packet's server handler, as the user's client sends it from the screen they have open. */
	private static void clickMenu(Scene scene, AbstractContainerMenu menu, int slot, int button, ModdedContainerClickType type) {
		boolean ofTheHands = menu instanceof StandHandsContainerMenu;
		if (!ofTheHands) {
			scene.user.containerMenu = menu;
		}
		PuppetScene.send(scene.user, new ClExtendedContainerClickPacket(menu.containerId, ofTheHands, menu.getStateId(), slot, button,
				type, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()), ClExtendedContainerClickPacket.Handler::new);
		scene.user.containerMenu = scene.user.inventoryMenu;
	}

	/** Every batch starts at midnight: a player would lie down here. */
	@GameTest(template = "empty")
	public static void aBedOrACoffinAStandPressesStaysFree(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandBed")) {
			var level = scene.level();
			int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
			BlockPos foot = BlockPos.containing(scene.stand.getEyePosition()).south();
			BlockPos head = foot.south();
			var beforeFoot = level.getBlockState(foot);
			var beforeHead = level.getBlockState(head);
			try {
				long generation = 0;
				for (Block bed : List.of(Blocks.WHITE_BED, ModBlocks.WOODEN_COFFIN_OAK.get(DyeColor.WHITE).get())) {
					var half = bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
					level.setBlock(foot, half.setValue(BlockStateProperties.BED_PART, BedPart.FOOT), quietly);
					level.setBlock(head, half.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), quietly);
					scene.equipBlocks(3);
					scene.click(++generation, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
					helper.assertTrue(scene.stand.getMainHandItem().getCount() == 3, "Fixture: the Stand did not press " + bed);
					helper.assertTrue(!level.getBlockState(head).getValue(BlockStateProperties.OCCUPIED)
							&& scene.user.getRespawnPosition() == null,
							"Nobody lies there, but it is " + level.getBlockState(head) + " and its user comes back at "
									+ scene.user.getRespawnPosition());
				}
			}
			finally {
				level.setBlock(head, beforeHead, quietly);
				level.setBlock(foot, beforeFoot, quietly);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void whatAStandTamesBelongsToItsUser(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandTames")) {
			long generation = 0;
			for (Animal animal : List.of(new Wolf(EntityType.WOLF, scene.level()), new HorseWonByFood(scene.level()))) {
				animal.setPos(scene.stand.position());
				EntityHitResult touched = new EntityHitResult(animal);
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND,
						new ItemStack(animal instanceof Wolf ? Items.BONE : Items.GOLDEN_CARROT, 64));
				ServerSideLivingClick.rightClick(scene.stand, null, touched, InteractionHand.MAIN_HAND);
				helper.assertTrue(ownerOf(animal) == null && scene.stand.getMainHandItem().getCount() == 64,
						"With no player behind the hands nobody tames " + animal + "; it belongs to " + ownerOf(animal)
								+ ", left of the food " + scene.stand.getMainHandItem());
				// one bone in three wins a wolf
				for (int food = 0; food < 64 && ownerOf(animal) == null; food++) {
					scene.click(++generation, touched);
				}
				helper.assertTrue(scene.user.getUUID().equals(ownerOf(animal)),
						animal + " belongs to " + ownerOf(animal) + ", not to the Stand's user " + scene.user.getUUID());
			}
		}
		helper.succeed();
	}

	@Nullable
	private static UUID ownerOf(Animal animal) {
		return ((OwnableEntity) animal).getOwnerUUID();
	}

	/** As the mounts of other mods are tamed; vanilla's horse is won only by a player who sits on it. */
	private static final class HorseWonByFood extends Horse {
		HorseWonByFood(Level level) {
			super(EntityType.HORSE, level);
		}

		@Override
		public InteractionResult mobInteract(Player player, InteractionHand hand) {
			ItemStack food = player.getItemInHand(hand);
			if (isTamed() || !isFood(food)) {
				return super.mobInteract(player, hand);
			}
			food.consume(1, player);
			tameWithName(player);
			return InteractionResult.SUCCESS;
		}
	}

	@GameTest(template = "empty")
	public static void whatAStandTouchesIsNotTiedToItsBorrowedHands(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandTouches")) {
			var level = scene.level();
			CocoJumboTurtleEntity turtle = new CocoJumboTurtleEntity(level);
			turtle.setPos(scene.stand.position());
			scene.equipBlocks(3);
			scene.click(1L, new EntityHitResult(turtle));
			helper.assertTrue(!turtle.isPassenger(), "The turtle would never be saved while it sits on " + turtle.getVehicle());

			Cow cow = new Cow(EntityType.COW, level);
			cow.setPos(scene.stand.position());
			helper.assertTrue(level.addFreshEntity(cow), "Fixture: no cow");
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.LEAD, 3));
			scene.click(2L, new EntityHitResult(cow));
			helper.assertTrue(cow.getLeashHolder() == scene.stand, "The Stand holds the lead it tied, not " + cow.getLeashHolder());
			scene.click(3L, new EntityHitResult(cow));
			helper.assertTrue(!cow.isLeashed(), "A second press lets go of it; it is held by " + cow.getLeashHolder());
			scene.click(4L, new EntityHitResult(cow));

			BlockPos pos = BlockPos.containing(scene.stand.getEyePosition()).south();
			var before = level.getBlockState(pos);
			try {
				var aimed = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
				level.setBlockAndUpdate(pos, Blocks.OAK_FENCE.defaultBlockState());
				scene.click(5L, aimed);
				helper.assertTrue(cow.getLeashHolder() instanceof LeashFenceKnotEntity,
						"The Stand ties what it leads to a fence, but it is held by " + cow.getLeashHolder());

				level.setBlockAndUpdate(pos, Blocks.VAULT.defaultBlockState().setValue(VaultBlock.STATE, VaultState.ACTIVE));
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIAL_KEY));
				scene.click(6L, aimed);
				ListTag rewarded = level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess()).getCompound("server_data")
						.getList("rewarded_players", Tag.TAG_INT_ARRAY);
				helper.assertTrue(rewarded.size() == 1 && NbtUtils.loadUUID(rewarded.get(0)).equals(scene.user.getUUID()),
						"A vault gives each player one treasure; it remembers " + rewarded + ", the user is " + scene.user.getUUID());
			}
			finally {
				level.setBlockAndUpdate(pos, before);
			}
		}
		helper.succeed();
	}

	/** The egg has an item tag of Curios in the data pack simple-tag-fixtures. */
	@GameTest(template = "empty")
	public static void whatOtherModsWearStaysInTheStandsHandAndIsUsed(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandCharm")) {
			List<ItemStack> worn = new ArrayList<>();
			boolean[] forbidden = new boolean[1];
			// as a mod that protects a claim, or a stun, does it
			Consumer<PlayerInteractEvent.RightClickItem> forbid = event -> {
				if (forbidden[0] && event.getEntity().getId() == scene.stand.getId()) {
					event.setCanceled(true);
				}
			};
			// as those mods do it: into a slot of whoever right-clicks, and the click is over
			Consumer<PlayerInteractEvent.RightClickItem> putOn = event -> {
				if (event.getEntity().getId() == scene.stand.getId()) {
					worn.add(event.getItemStack().copyAndClear());
					event.setCancellationResult(InteractionResult.SUCCESS);
					event.setCanceled(true);
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, forbid);
			NeoForge.EVENT_BUS.addListener(putOn);
			try {
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 3));
				scene.click(1L);
				helper.assertTrue(worn.size() == 1 && scene.stand.getMainHandItem().isEmpty(),
						"Fixture: the listener did not take what has no such tag; in the Stand's hand " + scene.stand.getMainHandItem());
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.EGG, 3));
				scene.click(2L);
				helper.assertTrue(worn.size() == 2 && scene.stand.getMainHandItem().is(Items.EGG) && scene.stand.getMainHandItem().getCount() == 2,
						"Three were put on borrowed hands, so they stay in the Stand's, and one is thrown; put on " + worn
								+ ", in the Stand's hand " + scene.stand.getMainHandItem());
				forbidden[0] = true;
				scene.click(3L);
				helper.assertTrue(worn.size() == 2 && scene.stand.getMainHandItem().getCount() == 2,
						"Where a click is forbidden nothing is thrown; put on " + worn + ", in the Stand's hand " + scene.stand.getMainHandItem());
			}
			finally {
				NeoForge.EVENT_BUS.unregister(putOn);
				NeoForge.EVENT_BUS.unregister(forbid);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void standClicksFollowTheCurrentInventoryCursor(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandCursor")) {
			scene.equipBlocks(15);
			scene.place(1, 14);
			var menu = new StandHandsContainerMenu(1, scene.user.getInventory(), scene.stand);
			var inventory = scene.user.inventoryMenu;
			try {
				inventory.getSlot(InventoryMenu.INV_SLOT_START).set(new ItemStack(Items.EMERALD, 2));
				PlayerExternalContainers.click(inventory, InventoryMenu.INV_SLOT_START, 0, ModdedContainerClickType.PICKUP, scene.user);
				PlayerExternalContainers.click(menu, 0, 0, ModdedContainerClickType.PICKUP, scene.user);
				ItemStack cursor = inventory.getCarried();
				helper.assertTrue(cursor.is(Items.COBBLESTONE) && cursor.getCount() == 14
						&& scene.stand.getMainHandItem().is(Items.EMERALD) && scene.stand.getMainHandItem().getCount() == 2,
						"Switching menus in one tick lost the stack on the cursor");
			}
			finally {
				inventory.setCarried(ItemStack.EMPTY);
				scene.stand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			}
		}
		helper.succeed();
	}

	private static int shown(RecordingConnection viewer, StandEntity stand) {
		int count = -1;
		for (var packet : viewer.packets) {
			if (packet instanceof ClientboundSetEquipmentPacket update && update.getEntity() == stand.getId()) {
				for (var slot : update.getSlots()) {
					if (slot.getFirst() == EquipmentSlot.MAINHAND) count = slot.getSecond().getCount();
				}
			}
		}
		return count;
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void aStandDrawsAndShootsABowOnItsUsersRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, "StandBow");
		try {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			scene.stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.ARROW, 5));
			scene.click(1L);
			EntityActionInstance drawing = scene.stand.getCurStandAction();
			helper.assertTrue(scene.stand.isUsingItem() && drawing != null && drawing.ability == ModSpecialActions.RMB_USING_ITEM.get(),
					"A right click did not make the Stand draw its bow: using " + scene.stand.isUsingItem() + ", action " + drawing);
			helper.assertTrue(scene.holdsTheRightButton(), "The draw is not held on the right button");
		}
		catch (RuntimeException | AssertionError e) {
			scene.close();
			throw e;
		}
		helper.runAfterDelay(25, () -> {
			scene.entities.resume();
			try {
				helper.assertTrue(scene.stand.isUsingItem(), "The Stand let go of its bow before the release");
				helper.assertTrue(AbilityInput.keyReleaseFromNetwork(InputKeyId.STAND_ITEM_RMB, scene.user, 1L)
						== AbilityInput.ReleaseResult.RELEASED, "The release of the button did not reach the draw");
				List<Arrow> arrows = scene.level().getEntitiesOfClass(Arrow.class, new AABB(scene.user.blockPosition()).inflate(16),
						arrow -> arrow.getOwner() == scene.stand);
				helper.assertTrue(arrows.size() == 1, "The released bow shot " + arrows.size() + " arrows owned by the Stand");
				helper.assertTrue(arrows.get(0).getDeltaMovement().length() > 1, "The arrow left at speed "
						+ arrows.get(0).getDeltaMovement().length() + ": the draw did not charge the bow");
				helper.assertTrue(scene.stand.getOffhandItem().getCount() == 4, "The arrow did not come from the Stand's other hand: "
						+ scene.stand.getOffhandItem());
				helper.assertTrue(!scene.stand.isUsingItem(), "The Stand still draws after the shot");
				arrows.forEach(Arrow::discard);
			}
			finally {
				scene.close();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void aStandLoadsItsCrossbowWithOneUseAndFiresItWithTheNext(GameTestHelper helper) {
		Scene scene = new Scene(helper, "StandCrossbow");
		ItemStack crossbow = new ItemStack(Items.CROSSBOW);
		int chargeTicks = CrossbowItem.getChargeDuration(crossbow, scene.stand);
		try {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.ARROW, 5));
			scene.stand.setItemSlot(EquipmentSlot.OFFHAND, crossbow);
			scene.click(1L);
			EntityActionInstance loading = scene.stand.getCurStandAction();
			helper.assertTrue(scene.stand.isUsingItem() && loading != null && loading.ability == ModSpecialActions.RMB_USING_ITEM.get(),
					"A right click did not make the Stand load its crossbow: " + loading);
			helper.assertTrue(loading.getPhase() == ActionPhase.BUTTON_CHARGE
					&& loading.phasesLength.getFloat(ActionPhase.BUTTON_CHARGE) == chargeTicks,
					"The loading part does not last the crossbow's " + chargeTicks + " ticks: " + loading.phasesLength);
			helper.assertTrue("crossbow_shoot_left".equals(loading.getEntityAnim().name()),
					"The off hand of a right-handed user loads with " + loading.getEntityAnim());
		}
		catch (RuntimeException | AssertionError e) {
			scene.close();
			throw e;
		}
		helper.runAfterDelay(chargeTicks + 10, () -> {
			scene.entities.resume();
			try {
				EntityActionInstance holding = scene.stand.getCurStandAction();
				helper.assertTrue(scene.stand.isUsingItem() && holding != null && holding.getPhase() == ActionPhase.WINDUP,
						"The Stand does not hold the loaded crossbow until the release: " + (holding != null ? holding.getPhase() : null));
				helper.assertTrue(AbilityInput.keyReleaseFromNetwork(InputKeyId.STAND_ITEM_RMB, scene.user, 1L)
						== AbilityInput.ReleaseResult.RELEASED, "The release of the button did not reach the loading");
				AABB around = new AABB(scene.user.blockPosition()).inflate(16);
				helper.assertTrue(CrossbowItem.isCharged(scene.stand.getOffhandItem()) && holding.getPhase() == ActionPhase.RECOVERY
						&& scene.level().getEntitiesOfClass(Arrow.class, around, arrow -> arrow.getOwner() == scene.stand).isEmpty(),
						"The release did not leave the crossbow loaded and unfired: " + scene.stand.getOffhandItem() + ", " + holding.getPhase());

				scene.click(2L);
				List<Arrow> arrows = scene.level().getEntitiesOfClass(Arrow.class, around, arrow -> arrow.getOwner() == scene.stand);
				arrows.forEach(Arrow::discard);
				EntityActionInstance shot = scene.stand.getCurStandAction();
				helper.assertTrue(arrows.size() == 1 && !CrossbowItem.isCharged(scene.stand.getOffhandItem()),
						"The next click shot " + arrows.size() + " arrows");
				helper.assertTrue(shot != null && shot.ability == ModSpecialActions.RMB_CLICK_ITEM.get() && shot.getPhase() == ActionPhase.PERFORM
						&& "crossbow_shoot_left".equals(shot.getEntityAnim().name()), "The shot right after the loading does not play its part: "
						+ (shot != null ? shot.getPhase() + " of " + shot.getEntityAnim() : null));
			}
			finally {
				scene.close();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void aStandShowsWhatItDoesWithEachKindOfItem(GameTestHelper helper) {
		Scene scene = new Scene(helper, "StandPoses");
		try {
			long click = 1L;
			for (var use : List.of(Map.entry(Items.SHIELD, "shield_block"), Map.entry(Items.POTION, "item_consume"),
					Map.entry(Items.SPYGLASS, "item_to_face"))) {
				for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)) {
					scene.stand.setItemSlot(slot, new ItemStack(use.getKey()));
					scene.click(click);
					checkPose(scene, ModSpecialActions.RMB_USING_ITEM.get(), ActionPhase.PERFORM, sided(use.getValue(), slot));
					AbilityInput.keyReleaseFromNetwork(InputKeyId.STAND_ITEM_RMB, scene.user, click++);
					checkPose(scene, ModSpecialActions.RMB_USING_ITEM.get(), ActionPhase.RECOVERY, sided(use.getValue(), slot));
					scene.stand.setItemSlot(slot, ItemStack.EMPTY);
					LivingComponentAction.getComponent(scene.stand).setAction(null, SyncType.NO_SYNC);
				}
			}
			scene.stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SNOWBALL));
			scene.click(click);
			checkPose(scene, ModSpecialActions.RMB_CLICK_ITEM.get(), ActionPhase.PERFORM, "item_throw_left");
			LivingComponentAction.getComponent(scene.stand).setAction(null, SyncType.NO_SYNC);

			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
			long tridentClick = click + 1;
			scene.click(tridentClick);
			checkPose(scene, ModSpecialActions.RMB_USING_ITEM.get(), ActionPhase.BUTTON_CHARGE, "trident_throw_right");
			helper.runAfterDelay(TridentItem.THROW_THRESHOLD_TIME + 5, () -> {
				scene.entities.resume();
				try {
					checkPose(scene, ModSpecialActions.RMB_USING_ITEM.get(), ActionPhase.WINDUP, "trident_throw_right");
					AbilityInput.keyReleaseFromNetwork(InputKeyId.STAND_ITEM_RMB, scene.user, tridentClick);
					int thrown = scene.entities.made(ThrownTrident.class).size();
					helper.assertTrue(thrown == 1, "The release threw " + thrown + " tridents");
					checkPose(scene, ModSpecialActions.RMB_USING_ITEM.get(), ActionPhase.PERFORM, "trident_throw_right");
				}
				finally {
					scene.close();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | AssertionError e) {
			scene.close();
			throw e;
		}
	}

	private static String sided(String clip, EquipmentSlot slot) {
		return clip + (slot == EquipmentSlot.MAINHAND ? "_right" : "_left");
	}

	private static void checkPose(Scene scene, Object ability, ActionPhase phase, String clip) {
		EntityActionInstance action = scene.stand.getCurStandAction();
		scene.helper.assertTrue(action != null && action.ability == ability && action.getPhase() == phase
				&& action.getEntityAnim() != null && clip.equals(action.getEntityAnim().name()), "Expected " + phase + " of " + clip + ", got "
				+ (action != null ? action.getPhase() + " of " + action.getEntityAnim() + " in " + action.ability : null));
	}

	/** By the files: a Stand of the core with hands finds a clip for every kind of item use, for either hand, as the client looks it up. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyStandWithHandsHasAClipForEachItemUse(GameTestHelper helper) {
		JsonObject shared = StandClipPoses116GameTests.readJson(helper, "animations/stand_default.animation.json");
		for (String clip : List.of("crossbow_shoot", "trident_throw", "shield_block", "item_consume", "item_to_face", "item_throw")) {
			JsonObject written = shared.getAsJsonObject("animations").getAsJsonObject(clip);
			helper.assertTrue(written != null && written.has("timeline") && written.get("timeline").toString().contains("phase ="),
					"stand_default's " + clip + (written == null ? " is missing" : " does not mark its phases, so no Stand would play it"));
		}
		Set<String> generic = clipNames(shared);
		int withHands = 0;
		for (StandType type : JojoRegistries.DEFAULT_STANDS_REG) {
			ResourceLocation id = JojoRegistries.DEFAULT_STANDS_REG.getKey(type);
			String files = "stand_skins/" + id.getPath() + "/assets/jojo_ripples/";
			String geo = files + "geo/" + id.getPath() + ".geo.json";
			String clips = files + "animations/" + id.getPath() + ".animation.json";
			if (!(type instanceof EntityStandType) || !isAsset(geo)) {
				continue;
			}
			String model = StandClipPoses116GameTests.readJson(helper, geo).toString();
			boolean hasHands = List.of("left", "right").stream().allMatch(
					side -> model.contains("\"" + side + "_arm_bend\"") || model.contains("\"" + side + "_item\""));
			withHands += hasHands ? 1 : 0;
			Set<String> own = isAsset(clips) ? clipNames(StandClipPoses116GameTests.readJson(helper, clips)) : Set.of();
			for (ActionAnimIdentifier request : VanillaItemUseAsAction.itemClips()) {
				String clip = AnimationSet.itemClipName(request.name(), own::contains, generic::contains, hasHands);
				helper.assertTrue(clip != null == hasHands, id + (hasHands ? " has hands and" : " has no hands but") + " finds " + clip + " for " + request);
			}
		}
		helper.assertTrue(withHands >= CORE_HUMANOIDS.size(), "Only " + withHands + " Stands with hands were looked at");
		helper.succeed();
	}

	private static boolean isAsset(String path) {
		return StandItemUseGameTests.class.getResource("/assets/jojo_ripples/" + path) != null;
	}

	// a clip with a side of its own is asked for by its sides once it is loaded
	private static Set<String> clipNames(JsonObject file) {
		Set<String> names = new HashSet<>();
		JsonObject clips = file.getAsJsonObject("animations");
		for (String name : clips.keySet()) {
			boolean mirrored = clips.getAsJsonObject(name).has("timeline") && clips.getAsJsonObject(name).get("timeline").toString().contains("mirror.default");
			names.addAll(mirrored ? List.of(name, name + "_left", name + "_right") : List.of(name));
		}
		return names;
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandWithNoArrowInItsHandsDoesNotDraw(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandBowEmpty")) {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			scene.user.getInventory().add(new ItemStack(Items.ARROW, 5));
			scene.click(1L);
			helper.assertTrue(!scene.stand.isUsingItem() && scene.stand.getCurStandAction() == null,
					"The Stand drew its bow with no arrow in its hands, or from its user's inventory");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandThrowsWhatItHolds(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandThrow")) {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 3));
			var tracked = scene.level().getChunkSource().chunkMap.entityMap.get(scene.stand.getId());
			RecordingConnection owner = new RecordingConnection(scene.user);
			tracked.seenBy.add(owner);
			try {
				scene.click(1L);
			}
			finally {
				tracked.seenBy.remove(owner);
			}
			List<Snowball> thrown = scene.level().getEntitiesOfClass(Snowball.class, new AABB(scene.user.blockPosition()).inflate(16),
					snowball -> snowball.getOwner() == scene.stand);
			helper.assertTrue(thrown.size() == 1 && scene.stand.getMainHandItem().getCount() == 2,
					"The Stand threw " + thrown.size() + " snowballs, " + scene.stand.getMainHandItem() + " left");
			EntityActionInstance action = scene.stand.getCurStandAction();
			helper.assertTrue(action != null && action.ability == ModSpecialActions.RMB_CLICK_ITEM.get(), "The throw set no item action: " + action);
			thrown.forEach(Snowball::discard);
			helper.assertTrue(shown(owner, scene.stand) == 2, "The throw did not immediately sync the remaining snowballs");
		}
		helper.succeed();
	}

	// the official's rule, which its text states: another move of the Stand keeps the button
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anotherMoveOfTheStandKeepsTheClick(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandBusy")) {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
			Ability barrage = scene.power.getAbility("barrage");
			short key = 1;
			var held = AbilityInput.keyPress(key, barrage, scene.user, null, InputMethod.HOLD, 0, BufferingState.clickOnly(), barrage.abilityId);
			EntityActionInstance running = scene.stand.getCurStandAction();
			helper.assertTrue(held != null && running != null && running.ability == barrage, "Fixture: the barrage did not start");
			helper.assertTrue(!StandItemUse.takesRightClick(scene.power, scene.stand), "The rule let the click through a running barrage");
			scene.click(1L);
			helper.assertTrue(!scene.stand.isUsingItem() && scene.stand.getCurStandAction() == running,
					"A right click raised the shield through the Stand's barrage: action " + scene.stand.getCurStandAction());
			AbilityInput.keyReleaseFromNetwork(key, scene.user, held.generation);
		}
		helper.succeed();
	}

	// the throw is on the bare button by default (MovesetBuilder.DEFAULT_GRAB_THROW_INPUT)
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aGrabbingStandKeepsTheButtonForItsThrow(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandGrabbing")) {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
			Cow cow = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(cow != null, "Fixture: no cow");
			cow.moveTo(scene.user.position());
			helper.getLevel().addFreshEntity(cow);
			var grab = scene.stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			try {
				grab.setGrabTarget(cow);
				helper.assertTrue(cow.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).isGrabbed(), "Fixture: the Stand did not grab the cow");
				scene.click(1L);
				helper.assertTrue(!scene.stand.isUsingItem(), "The right click went to the Stand's item while it holds an entity to throw");
				grab.setGrabTarget(null);
				scene.click(2L);
				helper.assertTrue(scene.stand.isUsingItem(), "The Stand does not take the click again once it has let go");
			}
			finally {
				grab.setGrabTarget(null);
				cow.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aLockedSkillLeavesTheClickToTheUser(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "StandLocked")) {
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
			StandTypePersistentData data = scene.power.getCurTypeData();
			helper.assertTrue(data.isSkillUnlocked(StandItemUse.SKILL), "A new Star Platinum does not start with the skill");
			data._setSkillUnlocked(StandItemUse.SKILL, false, false);
			scene.click(1L);
			helper.assertTrue(!scene.stand.isUsingItem(), "The Stand used its item with the skill locked");
			data._setSkillUnlocked(StandItemUse.SKILL, true, false);
			scene.click(2L);
			helper.assertTrue(scene.stand.isUsingItem(), "The Stand does not use its item with the skill unlocked");
		}
		helper.succeed();
	}

	// a Stand that is no humanoid does not list the skill, and keeps the click for what its own abilities hand it
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aMovesetThatDoesNotListTheSkillKeepsTheClick(GameTestHelper helper) {
		helper.assertTrue(StandItemUse.skillAllows(false, false), "A Stand whose moveset does not list the skill lost the click");
		helper.assertTrue(StandItemUse.skillAllows(true, true), "An unlocked skill did not allow the click");
		helper.assertTrue(!StandItemUse.skillAllows(true, false), "A locked skill allowed the click");
		EntityStandType notHumanoid = standOf(new MovesetBuilder().addAbility("punch", ModStandAbilities.PUNCH), "gametest_not_humanoid");
		helper.assertTrue(!notHumanoid.getUnlockableSkills().containsKey(StandItemUse.SKILL), "A moveset that never called the humanoid method lists the skill");
		StandType bodiless = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("mr_president"));
		helper.assertTrue(bodiless != null && !bodiless.getUnlockableSkills().containsKey(StandItemUse.SKILL), "Mr. President lists the skill");
		helper.succeed();
	}

	// the 13 add-on modules that call addHumanoidStandStuff alone: the skill and nothing else of addHumanoidStandSkills, which would change their guard and manual control
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aHumanoidStandStartsWithTheSkillAndNotWithTheRestOfTheSkillsMethod(GameTestHelper helper) {
		EntityStandType stuffOnly = standOf(new MovesetBuilder().addHumanoidStandStuff().addAbility("punch", ModStandAbilities.PUNCH)
				.addSkill(StandUnlockableSkill.startingAbility("punch")), "gametest_stuff_only");
		var skills = stuffOnly.getUnlockableSkills();
		helper.assertTrue(skills.containsKey(StandItemUse.SKILL) && skills.get(StandItemUse.SKILL).isStarting, "A humanoid Stand does not start with the skill");
		helper.assertTrue(!skills.containsKey("guard") && !skills.containsKey("manual_control"), "The rule also added the skills method's others: " + skills.keySet());
		helper.assertTrue(List.of("punch", StandItemUse.SKILL).equals(List.copyOf(skills.keySet())), "The skill is not at the end of the list: " + skills.keySet());
		EntityStandType both = standOf(new MovesetBuilder().addHumanoidStandStuff().addSkill(StandUnlockableSkill.startingAbility("manual_control"))
				.addHumanoidStandSkills().addSkill(new StandUnlockableSkill("a_later_one")), "gametest_both_calls");
		helper.assertTrue(List.of("manual_control", "guard", StandItemUse.SKILL, "a_later_one").equals(List.copyOf(both.getUnlockableSkills().keySet())),
				"A moveset with the skills method lost its order: " + both.getUnlockableSkills().keySet());
		helper.succeed();
	}

	// nothing in its hands, nothing changes: the click stays the user's, whatever the skill list says and whatever the user aims at
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandWithEmptyHandsLeavesTheClickToItsUser(GameTestHelper helper) {
		BlockPos trapdoor = new BlockPos(2, 2, 3);
		try (Scene scene = new Scene(helper, "StandEmptyHands")) {
			helper.assertTrue(scene.power.getCurTypeData().isSkillUnlocked(StandItemUse.SKILL), "Fixture: the skill is locked");
			helper.assertTrue(scene.stand.getMainHandItem().isEmpty() && scene.stand.getOffhandItem().isEmpty(), "Fixture: the Stand holds something");
			helper.assertTrue(StandItemUse.takesRightClick(scene.power, scene.stand), "Fixture: the shared rule already refuses the click");
			scene.click(1L);
			helper.assertTrue(!scene.stand.isUsingItem() && scene.stand.getCurStandAction() == null && !scene.holdsTheRightButton(),
					"A Stand with nothing in its hands took the click: action " + scene.stand.getCurStandAction());
			// aimed at nothing, empty hands do nothing with or without the packet's rule: only a click at something shows the rule at work
			helper.setBlock(trapdoor, Blocks.OAK_TRAPDOOR);
			BlockPos at = helper.absolutePos(trapdoor);
			BlockHitResult aimed = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
			scene.click(2L, aimed);
			helper.assertTrue(!helper.getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN), "A Stand with nothing in its hands opened the trapdoor its user aimed at");
			// the two controls: past the rule the same empty hands do open it, and the packet does carry the aim to a Stand that holds something
			ServerSideLivingClick.rightClick(scene.stand, scene.user, aimed, InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND);
			helper.assertTrue(helper.getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN), "Fixture: empty hands cannot work the trapdoor even past the rule");
			scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
			scene.click(3L, aimed);
			helper.assertTrue(!helper.getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN), "Fixture: the aim of the click did not reach a Stand that holds something");
		}
		finally {
			helper.setBlock(trapdoor, Blocks.AIR);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aWeaponThatLeavesTheRightClickCountsAsEmptyHands(GameTestHelper helper) {
		BlockPos trapdoor = new BlockPos(2, 2, 3);
		try (Scene scene = new Scene(helper, "StandWeapon")) {
			scene.lockInMainHand(new ItemStack(Items.IRON_SWORD));
			helper.setBlock(trapdoor, Blocks.OAK_TRAPDOOR);
			BlockPos at = helper.absolutePos(trapdoor);
			BlockHitResult aimed = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
			Runnable restoreTags = StandOutItemUseGameTests.bindTag(LeavesStandRightClickItems.TAG, Items.IRON_SWORD);
			try {
				helper.assertTrue(StandItemUse.itemForRightClick(scene.stand).isEmpty(), "The button still belongs to the tagged weapon");
				scene.click(1L, aimed);
				helper.assertTrue(!helper.getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN),
						"A Stand holding nothing but the tagged weapon took the click from its user");
			}
			finally {
				restoreTags.run();
			}
			scene.click(2L, aimed);
			helper.assertTrue(helper.getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN),
					"Without the tag the same locked sword no longer takes the click");
		}
		finally {
			helper.setBlock(trapdoor, Blocks.AIR);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aWeaponThatLeavesTheRightClickLeavesItToTheOtherHand(GameTestHelper helper) {
		Runnable restoreTags = StandOutItemUseGameTests.bindTag(LeavesStandRightClickItems.TAG, Items.IRON_SWORD);
		try (Scene scene = new Scene(helper, "StandWeaponAndBlock")) {
			ItemStack sword = scene.lockInMainHand(new ItemStack(Items.IRON_SWORD));
			ItemStack blocks = new ItemStack(Items.COBBLESTONE, 4);
			scene.stand.setItemInHand(InteractionHand.OFF_HAND, blocks);
			helper.assertTrue(StandItemUse.itemForRightClick(scene.stand) == blocks,
					"The button does not belong to the blocks beside the tagged weapon: " + StandItemUse.itemForRightClick(scene.stand));
			scene.place(1, 1);
			helper.assertTrue(scene.stand.getMainHandItem() == sword && scene.stand.getOffhandItem().getCount() == 3,
					"The blocks beside the tagged weapon were not used: " + scene.stand.getOffhandItem());
		}
		finally {
			restoreTags.run();
		}
		helper.succeed();
	}

	private static EntityStandType standOf(MovesetBuilder moveset, String id) {
		return new EntityStandType(new StandStats.Builder().power(1).speed(1).range(1, 2).durability(1).precision(1).build(), moveset, JojoMod.resLoc(id),
				StandControlType.CLOSE_RANGE_DIRECT, 1, 2, true, true);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void everyCoreHumanoidStartsWithTheSkillAndOldDataGetsIt(GameTestHelper helper) {
		for (String id : CORE_HUMANOIDS) {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(id));
			helper.assertTrue(type != null, "Missing Stand type " + id);
			var skill = type.getUnlockableSkills().get(StandItemUse.SKILL);
			helper.assertTrue(skill != null && skill.isStarting, id + " does not start with the Use Item skill");
		}
		try (Scene scene = new Scene(helper, "StandOldData")) {
			StandTypePersistentData data = scene.power.getCurTypeData();
			CompoundTag saved = data.serializeNBT(helper.getLevel().registryAccess());
			ListTag old = new ListTag();
			for (Tag skill : saved.getList("skills", Tag.TAG_STRING)) {
				if (!StandItemUse.SKILL.equals(skill.getAsString())) {
					old.add(StringTag.valueOf(skill.getAsString()));
				}
			}
			saved.put("skills", old);
			data._setSkillUnlocked(StandItemUse.SKILL, false, false);
			data.deserializeNBT(helper.getLevel().registryAccess(), saved);
			helper.assertTrue(data.isSkillUnlocked(StandItemUse.SKILL), "A save from before the skill does not get it");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void movesOnTheButtonStepAsideUnlessTheyWantTheItem(GameTestHelper helper) {
		int plain = 1 << AbilityInputState.IS_ACTIVE | 1 << AbilityInputState.VISIBLE_WHEN_INACTIVE | 1 << AbilityInputState.HIGH_PRIORITY;
		helper.assertTrue(StandItemUse.inputStateBesideTheItem(plain) == 1 << AbilityInputState.HIGH_PRIORITY,
				"A plain move stays on the button or the HUD while the Stand holds an item, or lost another flag: " + plain + " -> "
						+ StandItemUse.inputStateBesideTheItem(plain));
		int wantsTheItem = 1 << AbilityInputState.IS_ACTIVE | 1 << AbilityInputState.WITH_ITEM_HELD;
		helper.assertTrue(StandItemUse.inputStateBesideTheItem(wantsTheItem) == wantsTheItem,
				"A move that wants the item stepped aside: " + StandItemUse.inputStateBesideTheItem(wantsTheItem));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theSkillHasItsWordsItsIconAndItsClip(GameTestHelper helper) {
		for (String language : LANGUAGES) {
			JsonObject words = StandClipPoses116GameTests.readJson(helper, "lang/" + language + ".json");
			for (String key : List.of("jojo_ripples.skill.item_use", "jojo_ripples.skill.item_use.controls",
					"jojo_ripples.ability.item_use")) {
				if (SmallLocales.lacks(language, words, key)) {
					continue;
				}
				helper.assertTrue(words.has(key) && !words.get(key).getAsString().isBlank(), language + " lacks " + key);
			}
		}
		try (InputStream in = StandItemUseGameTests.class.getResourceAsStream("/assets/jojo_ripples/textures/ability/item_use.png")) {
			helper.assertTrue(in != null, "The skill has no icon");
			BufferedImage icon = ImageIO.read(in);
			helper.assertTrue(icon.getWidth() == 16 && icon.getHeight() == 16, "The icon is " + icon.getWidth() + "x" + icon.getHeight());
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
		JsonObject bow = StandClipPoses116GameTests.readJson(helper, "animations/stand_default.animation.json")
				.getAsJsonObject("animations").getAsJsonObject("bow_shoot");
		helper.assertTrue(bow != null && bow.has("timeline") && bow.getAsJsonObject("bones").has("right_arm"),
				"A humanoid Stand without its own bow_shoot has nothing to play");
		helper.succeed();
	}

	/*
	 * Client wiring, by its source: a raw press whose moves stepped aside leaves a timer that lets vanilla through, and the first
	 * port's handler returned on any timer, so a normal press never reached the Stand. Variation and the independently bound grab keep the button.
	 */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theClientSendsAPressWhoseMovesSteppedAside(GameTestHelper helper) {
		String click = source("client/input/StandVanillaClickInput.java");
		int timer = click.indexOf("HeldKeyTimer existingHeldKey = inputHandler.getHeldKeyTimer(key);");
		int released = click.indexOf("boolean rawPressAlreadyReleased = existingHeldKey == null;", timer);
		int cancelling = click.indexOf("if (existingHeldKey.cancelVanilla) {", released);
		int generation = click.indexOf("long inputGeneration = AbilityInput.nextInputGeneration(", cancelling);
		helper.assertTrue(timer >= 0 && released > timer && cancelling > released && generation > cancelling
				&& click.substring(cancelling, generation).indexOf("return false;") < 0,
				"A held key timer that lets vanilla through stops the Stand's click again");
		int rule = click.indexOf("private static boolean clickGoesToStand(StandEntity stand) {");
		helper.assertTrue(rule >= 0 && click.indexOf("mc.player.isSecondaryUseActive()", rule) > rule
				&& click.indexOf("return clickGoesToStand(sneaking, input != null && input.isVariationKeyHeld(),", rule) > rule
				&& click.indexOf("input.usesModifiedGrabBinding(", rule) > rule
				&& click.indexOf("StandItemUse.takesRightClick(", rule) > rule, "The client did not route Sneak, Variation and Grab through the shared rule");
		helper.assertTrue(click.contains("|| ClStandClickPacket.isUnsummoning(stand)\n\t\t\t\t|| !clickGoesToStand(stand)) {"),
				"The press does not ask the client's rule");
		helper.assertTrue(click.contains("StandItemUse.inputStateBesideTheItem(move.clientInputState)"), "The moves on the button do not step aside");
		helper.assertTrue(source("client/ClientPowerCache.java").contains("StandVanillaClickInput.movesGiveWayToTheItem(power, availableAbilitiesCache[i]);"),
				"The moves' update does not reach the rule");
		helper.assertTrue(source("client/ui/hud_power/PowerHudControlsElement.java").contains("StandVanillaClickInput.itemOnRightClick(controlScheme, key)"),
				"The HUD does not show the item on the button");
		int shown = click.indexOf("public static ItemStack itemOnRightClick(");
		helper.assertTrue(shown >= 0 && click.indexOf("return StandItemUse.itemForRightClick(stand);", shown) > shown,
				"The HUD shows another item on the button than the one the click goes to");
		helper.succeed();
	}

	private static String source(String file) {
		for (Path at = Path.of("").toAbsolutePath(); at != null; at = at.getParent()) {
			Path path = at.resolve("src/main/java/rotp/core").resolve(file);
			if (Files.isRegularFile(path)) {
				try {
					return Files.readString(path).replace("\r\n", "\n");
				}
				catch (IOException e) {
					throw new IllegalStateException("Could not read " + path, e);
				}
			}
		}
		throw new IllegalStateException("No source of " + file + " above " + Path.of("").toAbsolutePath());
	}

	// left behind, a shot or what the recalled Stand held would lie in the searches of the tests next door
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void anItemUseSceneTakesAwayWhatItMadeWhetherItsTestPassesOrFails(GameTestHelper helper) {
		for (boolean passes : new boolean[] { true, false }) {
			Set<Integer> before = StandTaskTargetOffsetGameTests.entityIds(helper);
			GameTestAssertException failure = null;
			try (Scene scene = new Scene(helper, "StandLitter")) {
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
				helper.assertTrue(scene.level().addFreshEntity(new Snowball(scene.level(), scene.stand)), "Fixture: could not add the snowball");
				helper.assertTrue(passes, "the test of this scene fails");
			}
			catch (GameTestAssertException e) {
				failure = e;
			}
			helper.assertTrue(passes ? failure == null : failure != null && failure.getMessage().equals("the test of this scene fails"),
					"Fixture: the scene that " + (passes ? "passes" : "fails") + " ended with " + failure);
			Set<Integer> left = StandTaskTargetOffsetGameTests.entityIds(helper);
			left.removeAll(before);
			helper.assertTrue(left.isEmpty(), "A scene whose test " + (passes ? "passed" : "failed") + " left behind "
					+ left.stream().map(helper.getLevel()::getEntity).toList());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSceneThatEndsInALaterTickLeavesWhatOtherTestsMadeMeanwhile(GameTestHelper helper) {
		Scene scene = new Scene(helper, "StandLater");
		scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
		helper.runAfterDelay(1, () -> {
			Vec3 at = scene.stand.position();
			ItemEntity theirs = new ItemEntity(scene.level(), at.x, at.y, at.z, new ItemStack(Items.COBBLESTONE));
			try {
				helper.assertTrue(scene.level().addFreshEntity(theirs), "Fixture: could not add the other test's item");
				Set<Integer> before = StandTaskTargetOffsetGameTests.entityIds(helper);
				before.remove(scene.stand.getId());
				before.remove(scene.user.getId());
				scene.close();
				helper.assertTrue(!theirs.isRemoved(), "The scene took away what another test made after it began");
				helper.assertTrue(StandTaskTargetOffsetGameTests.entityIds(helper).equals(before), "The scene left its shield behind");
			}
			finally {
				scene.close();
				theirs.discard();
			}
			helper.succeed();
		});
	}

	static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final SceneEntities entities;
		final FakePlayer user;
		final StandPower power;
		final StandEntity stand;
		private boolean closed;

		Scene(GameTestHelper helper, String name) {
			this.helper = helper;
			entities = new SceneEntities(helper.getLevel());
			user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(at.x, at.y, at.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand's user");
			try {
				StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
				helper.assertTrue(type != null, "Missing Star Platinum");
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Could not give the Stand");
				helper.assertTrue(type.summon(user, power), "Could not summon the Stand");
				stand = power.getSummonedStandEntity();
				helper.assertTrue(stand != null, "The summoned Stand is missing");
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
			}
			catch (RuntimeException | AssertionError e) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw e;
			}
		}

		ServerLevel level() {
			return helper.getLevel();
		}

		int droppedBlocks() {
			return entities.made(ItemEntity.class).stream().map(ItemEntity::getItem).filter(drop -> drop.is(Items.COBBLESTONE))
					.mapToInt(ItemStack::getCount).sum();
		}

		ItemStack lockInMainHand(ItemStack shown) {
			var key = JojoMod.resLoc("test_locked_weapon");
			helper.assertTrue(StandHeldItemLocks.lock(stand, InteractionHand.MAIN_HAND, key)
					&& StandHeldItemLocks.set(stand, InteractionHand.MAIN_HAND, key, shown), "Could not lock " + shown);
			return shown;
		}

		void equipBlocks(int count) {
			stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, count));
			stand.detectEquipmentUpdates();
		}

		void place(long generation, int expected) {
			BlockPos base = BlockPos.containing(stand.getEyePosition()).south();
			BlockPos target = base.south();
			var oldBase = level().getBlockState(base);
			var oldTarget = level().getBlockState(target);
			try {
				level().setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
				level().setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
				click(generation, new BlockHitResult(Vec3.atCenterOf(base).add(0, 0, 0.5), Direction.SOUTH, base, false));
				helper.assertTrue(level().getBlockState(target).is(Blocks.COBBLESTONE), "The Stand did not place the block");
				helper.assertTrue(stand.getMainHandItem().getCount() == expected,
						"After placement expected " + expected + " blocks in the Stand hand, got " + stand.getMainHandItem());
			}
			finally {
				level().setBlockAndUpdate(target, oldTarget);
				level().setBlockAndUpdate(base, oldBase);
			}
		}

		boolean holdsTheRightButton() {
			return user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.containsKey(InputKeyId.STAND_ITEM_RMB);
		}

		/** What the user's client has in its crosshair, as vanilla picks a block. */
		BlockHitResult aimed() {
			return (BlockHitResult) user.pick(user.blockInteractionRange(), 1, false);
		}

		void click(long generation) {
			click(generation, null);
		}

		// through the packet's server handler, as the user's client sends it on a right click, with what it aims at if anything
		void click(long generation, HitResult target) {
			IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return user;
						}
						throw new UnsupportedOperationException("Fixture: the handler asked the context for " + method.getName());
					});
			// the Handler constructor sets the packet's static type; put back the registered one
			Field typeField;
			Object registeredType;
			try {
				typeField = ClStandClickPacket.class.getDeclaredField("type");
				typeField.setAccessible(true);
				registeredType = typeField.get(null);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Fixture: cannot read the packet type", e);
			}
			try {
				new ClStandClickPacket.Handler(JojoMod.resLoc("clstandclick")).handle(new ClStandClickPacket(
						new HitResultSync(target), generation, InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND), context);
			}
			finally {
				try {
					typeField.set(null, registeredType);
				}
				catch (ReflectiveOperationException e) {
					throw new IllegalStateException("Fixture: cannot restore the packet type", e);
				}
			}
		}

		@Override
		public void close() {
			if (closed) return;
			closed = true;
			entities.resume();
			if (stand != null && stand.isUsingItem()) stand.stopUsingItem();
			if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
			user.discard();
			entities.discard();
		}
	}
}
