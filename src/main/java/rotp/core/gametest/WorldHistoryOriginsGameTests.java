package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.JojoModConfig;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi.MultiplayerMode;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.world.LoadedChunks;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Each pair differs only in what the caller asks of the square. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryOriginsGameTests {
	private static final String BATCH = "jojo_ripples_world_history_origins_";
	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	private final ServerPlayer user;
	private final boolean once;

	private WorldHistoryOriginsGameTests(GameTestHelper helper, boolean once) {
		this.helper = helper;
		this.once = once;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		user = player(2.5, 4.5);
	}

	private ServerPlayer player(double x, double z) {
		ServerPlayer player = scene.player(x, 2, z);
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	private WholeWorldSession mark(String name) {
		return WorldHistorySquareGameTests.open(scene, name + (once ? "_once" : "_ordinary"));
	}

	private void rewind(WholeWorldSession session, Runnable check) {
		RewindRequest request = RewindRequest.EVERYTHING.leaving(user.getUUID());
		scene.rewind(session, once ? request.withoutWhatOthersGot() : request);
		helper.runAfterDelay(1, () -> {
			scene.rewound();
			check.run();
			helper.succeed();
		});
	}

	private BlockPos set(int x, int z, Block block) {
		BlockPos pos = scene.at(x, 2, z);
		scene.level.setBlockAndUpdate(pos, block.defaultBlockState());
		return pos;
	}

	private Container stored(BlockPos pos) {
		return (Container) scene.level.getBlockEntity(pos);
	}

	private void count(Container holder, Item item, int expected) {
		int actual = holder.countItem(item);
		helper.assertTrue(actual == expected, holder + " holds " + actual + " of " + item + ", expected " + expected);
	}

	private void use(ServerPlayer player, BlockPos pos) {
		helper.assertTrue(player.gameMode.useItemOn(player, scene.level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false)).consumesAction(),
				"could not use " + pos);
	}

	private AbstractContainerMenu open(ServerPlayer player, BlockPos pos) {
		use(player, pos);
		helper.assertTrue(player.containerMenu != player.inventoryMenu, "did not open " + pos);
		return player.containerMenu;
	}

	private void carry(ServerPlayer player, BlockPos pos, Item item) {
		AbstractContainerMenu menu = open(player, pos);
		Slot slot = menu.slots.stream().filter(one -> one.getItem().is(item)).findFirst().orElseThrow();
		menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
		helper.assertTrue(!slot.hasItem(), "could not move " + item);
		player.closeContainer();
	}

	private List<ItemEntity> lying() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1),
				scene.at(5, 5, 5)).inflate(1), Entity::isAlive);
	}

	private ItemEntity lying(Item item) {
		return lying().stream().filter(drop -> drop.getItem().is(item)).findFirst().orElseThrow();
	}

	private ItemStack take(ServerPlayer player, ItemEntity item) {
		ItemStack stack = item.getItem().copy();
		item.playerTouch(player);
		helper.assertTrue(!item.isAlive(), "the player did not pick up " + stack);
		return stack;
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "mount_wardrobe")
	public static void theRiderKeepsTheOnlyHelmetTakenFromAMountsWardrobe(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).wardrobe();
	}

	private void wardrobe() {
		var mount = helper.spawnWithNoFreeWill(EntityType.HORSE, 2, 2, 2);
		UUID id = mount.getUUID();
		var clothes = mount.getData(ModDataAttachmentTypes.HUMANOID_CLOTHES);
		clothes.setItem(0, new ItemStack(Items.IRON_HELMET));
		float health = mount.getHealth();
		WholeWorldSession session = mark("mount_wardrobe");
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(user.startRiding(mount, true), "the rider must mount the horse");
			// A mount menu backed by the creature's attachment, with empty slots to fill the remaining row space.
			Container slots = new CompoundContainer(clothes, new SimpleContainer(27 - clothes.getContainerSize()));
			user.openMenu(new SimpleMenuProvider((window, bag, player) -> ChestMenu.threeRows(window, bag, slots), Component.empty()));
			helper.assertTrue(user.containerMenu instanceof ChestMenu, "the rider must open the wardrobe");
			user.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, user);
			user.closeContainer();
			user.stopRiding();
			helper.assertTrue(clothes.isEmpty(), "the helmet must have left the attachment");
			count(user.getInventory(), Items.IRON_HELMET, 1);
			mount.setHealth(health - 5);
		});
		helper.runAfterDelay(4, () -> rewind(session, () -> {
			var back = scene.level.getEntity(id);
			helper.assertTrue(back instanceof Horse horse && horse.getHealth() == health,
					"the horse must return to the mark");
			count(back.getData(ModDataAttachmentTypes.HUMANOID_CLOTHES), Items.IRON_HELMET, 0);
			count(user.getInventory(), Items.IRON_HELMET, 1);
			helper.assertTrue(lying().isEmpty(), "the helmet must not also drop");
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "chests_ordinary")
	public static void ordinaryChests(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).chests();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "chests_once")
	public static void chestsOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).chests();
	}

	private void chests() {
		BlockPos chest = set(0, 0, Blocks.CHEST);
		BlockPos closed = set(2, 0, Blocks.BARREL);
		BlockPos open = set(4, 0, Blocks.BARREL);
		BlockPos left = scene.at(0, 2, 2);
		BlockPos right = left.east();
		scene.level.setBlock(left, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
				.setValue(ChestBlock.TYPE, ChestType.LEFT), Block.UPDATE_CLIENTS);
		scene.level.setBlock(right, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
				.setValue(ChestBlock.TYPE, ChestType.RIGHT), Block.UPDATE_CLIENTS);
		for (BlockPos pos : List.of(chest, closed, open, right)) {
			stored(pos).setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
		}
		BlockPos full = scene.at(4, 2, 2);
		ServerPlayer other = once ? player(3.5, 3.5) : null;
		if (once) {
			set(4, 2, Blocks.CHEST);
			for (int slot = 0; slot < stored(full).getContainerSize(); slot++) {
				stored(full).setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
			}
			user.getInventory().setItem(1, new ItemStack(Items.EMERALD, 4));
			user.getInventory().setItem(2, new ItemStack(Items.LAPIS_LAZULI, 3));
		}
		WholeWorldSession session = mark("chests");
		helper.runAfterDelay(1, () -> {
			carry(user, chest, Items.GOLD_INGOT);
			if (once) carry(other, full, Items.COBBLESTONE);
		});
		helper.runAfterDelay(2, () -> carry(user, left, Items.GOLD_INGOT));
		if (once) {
			helper.runAfterDelay(3, () -> carry(user, chest, Items.EMERALD));
			helper.runAfterDelay(4, () -> carry(user, full, Items.LAPIS_LAZULI));
		}
		helper.runAfterDelay(5, () -> {
			takeTwo(closed);
			user.closeContainer();
		});
		helper.runAfterDelay(12, () -> {
			takeTwo(open);
			helper.assertTrue(!scene.level.getBlockState(closed).getValue(BlockStateProperties.OPEN)
					&& scene.level.getBlockState(open).getValue(BlockStateProperties.OPEN), "one lid must still be open");
			count(user.getInventory(), Items.GOLD_INGOT, 14);
			rewind(session, () -> {
				count(user.getInventory(), Items.GOLD_INGOT, 14);
				count(stored(chest), Items.GOLD_INGOT, once ? 0 : 5);
				count(stored(left), Items.GOLD_INGOT, 0);
				count(stored(right), Items.GOLD_INGOT, once ? 0 : 5);
				for (BlockPos pos : List.of(closed, open)) count(stored(pos), Items.GOLD_INGOT, once ? 3 : 5);
				if (once) {
					count(stored(chest), Items.EMERALD, 4);
					count(user.getInventory(), Items.EMERALD, 0);
					count(stored(full), Items.COBBLESTONE, 27 * 64);
					count(stored(full), Items.LAPIS_LAZULI, 0);
					count(user.getInventory(), Items.LAPIS_LAZULI, 3);
					count(scene.online(other.getUUID()).getInventory(), Items.COBBLESTONE, 0);
				}
				helper.assertTrue(lying().isEmpty(), "extra items on the ground");
			});
		});
	}

	private void takeTwo(BlockPos barrel) {
		AbstractContainerMenu menu = open(user, barrel);
		menu.clicked(0, 1, ClickType.PICKUP, user);
		menu.clicked(0, 1, ClickType.PICKUP, user);
		menu.clicked(27, 0, ClickType.PICKUP, user);
		count(stored(barrel), Items.GOLD_INGOT, 3);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bag_ordinary")
	public static void ordinaryBag(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).bag();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bag_once")
	public static void bagOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).bag();
	}

	private void bag() {
		ServerPlayer other = player(1.5, 1.5);
		other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 5));
		WholeWorldSession session = mark("bag");
		helper.runAfterDelay(1, () -> {
			other.drop(true);
			lying(Items.EMERALD).setDeltaMovement(Vec3.ZERO);
			WorldHistorySquareGameTests.send(other, scene.at(4, 2, 1));
		});
		helper.runAfterDelay(13, () -> {
			lying(Items.EMERALD).setNoPickUpDelay();
			take(user, lying(Items.EMERALD));
			rewind(session, () -> {
				count(user.getInventory(), Items.EMERALD, 5);
				count(scene.online(other.getUUID()).getInventory(), Items.EMERALD, once ? 0 : 5);
				helper.assertTrue(lying().isEmpty(), "the throw left a third stack");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "crafted")
	public static void aGiftOfPlanksSpendsTheFriendsLogs(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).crafted();
	}

	private void crafted() {
		ServerPlayer friend = player(1.5, 1.5);
		friend.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 3));
		WholeWorldSession session = mark("crafted");
		helper.runAfterDelay(1, () -> {
			friend.inventoryMenu.getCraftSlots().setItem(0, friend.getInventory().removeItem(0, 2));
			friend.inventoryMenu.clicked(0, 0, ClickType.QUICK_MOVE, friend);
			count(friend.getInventory(), Items.OAK_PLANKS, 8);
			count(friend.getInventory(), Items.OAK_LOG, 1);
		});
		for (int part : List.of(0, 1)) {
			helper.runAfterDelay(2 + 2 * part, () -> {
				Slot planks = friend.inventoryMenu.slots.stream().filter(slot -> slot.getItem().is(Items.OAK_PLANKS))
						.findFirst().orElseThrow();
				friend.inventoryMenu.clicked(planks.index, part, ClickType.THROW, friend);
				lying(Items.OAK_PLANKS).setDeltaMovement(Vec3.ZERO);
			});
			helper.runAfterDelay(3 + 2 * part, () -> {
				ItemEntity gift = lying(Items.OAK_PLANKS);
				gift.setNoPickUpDelay();
				helper.assertTrue(take(user, gift).getCount() == (part == 0 ? 1 : 7), "wrong share of the planks");
			});
		}
		helper.runAfterDelay(6, () -> rewind(session, () -> {
			Container bag = scene.online(friend.getUUID()).getInventory();
			count(bag, Items.OAK_LOG, 1);
			count(bag, Items.OAK_PLANKS, 0);
			count(user.getInventory(), Items.OAK_PLANKS, 8);
			count(user.getInventory(), Items.OAK_LOG, 0);
			helper.assertTrue(lying().isEmpty(), "a second gift was left on the ground");
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "planks_outside")
	public static void planksOutsideSpendTheLogLentThroughABarrel(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).planksOutside();
	}

	private void planksOutside() {
		ServerPlayer friend = player(1.5, 2.5);
		BlockPos inside = set(2, 1, Blocks.BARREL);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos outside = WorldHistorySquareGameTests.in(scene, far, 8, 8);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far, outside));
		scene.level.setBlockAndUpdate(outside, Blocks.CHEST.defaultBlockState());
		user.getInventory().setItem(9, new ItemStack(Items.OAK_LOG));
		WholeWorldSession session = mark("planks_outside");
		helper.runAfterDelay(1, () -> carry(user, inside, Items.OAK_LOG));
		helper.runAfterDelay(2, () -> carry(friend, inside, Items.OAK_LOG));
		helper.runAfterDelay(3, () -> {
			Slot log = friend.inventoryMenu.slots.stream().filter(slot -> slot.getItem().is(Items.OAK_LOG)).findFirst().orElseThrow();
			friend.inventoryMenu.clicked(log.index, 0, ClickType.PICKUP, friend);
			friend.inventoryMenu.clicked(1, 0, ClickType.PICKUP, friend);
			friend.inventoryMenu.clicked(0, 0, ClickType.QUICK_MOVE, friend);
			count(friend.getInventory(), Items.OAK_PLANKS, 4);
			WorldHistorySquareGameTests.send(friend, outside.west(2));
		});
		helper.runAfterDelay(4, () -> carry(friend, outside, Items.OAK_PLANKS));
		helper.runAfterDelay(5, () -> rewind(session, () -> {
			count(stored(outside), Items.OAK_PLANKS, 4);
			count(stored(outside), Items.OAK_LOG, 0);
			for (Container container : List.of(stored(inside), user.getInventory(), scene.online(friend.getUUID()).getInventory())) {
				count(container, Items.OAK_LOG, 0);
				count(container, Items.OAK_PLANKS, 0);
			}
			helper.assertTrue(lying().isEmpty() && scene.level.getEntitiesOfClass(ItemEntity.class,
					new AABB(outside).inflate(4), Entity::isAlive).isEmpty(), "a second payment fell to the ground");
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stranger_drop")
	public static void aStrangersCopperStaysWhereItLanded(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).strangerDrop();
	}

	private void strangerDrop() {
		ServerPlayer stranger = player(1.5, 2.5);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos there = WorldHistorySquareGameTests.in(scene, far, 8, 8);
		WorldHistorySquareGameTests.send(stranger, there);
		stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT, 3));
		WholeWorldSession session = mark("stranger_drop");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(stranger.drop(true), "the stranger did not throw the copper");
			ItemEntity copper = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(there).inflate(3),
					item -> item.getItem().is(Items.COPPER_INGOT)).getFirst();
			scene.afterTest(copper::discard);
			copper.setNoGravity(true);
			copper.setDeltaMovement(Vec3.ZERO);
			Vec3 landed = scene.at(3, 5, 2).getCenter();
			helper.runAfterDelay(1, () -> copper.setPos(scene.at(1, 5, 2).getCenter()));
			helper.runAfterDelay(2, () -> {
				copper.setPos(landed);
				copper.setDeltaMovement(Vec3.ZERO);
			});
			helper.runAfterDelay(5, () -> {
				int age = copper.getAge();
				helper.assertTrue(age > 0 && !session.playersReached().contains(stranger.getUUID()), "the stranger entered the square");
				helper.assertTrue(copper.position().equals(landed) && copper.getItem().getCount() == 3,
						"the stack did not settle before the rewind at " + landed + ", found " + copper);
				rewind(session, () -> {
					count(stranger.getInventory(), Items.COPPER_INGOT, 0);
					count(user.getInventory(), Items.COPPER_INGOT, 0);
					helper.assertTrue(lying().equals(List.of(copper)) && copper.position().equals(landed)
							&& copper.getItem().getCount() == 3 && copper.getAge() >= age,
							"expected the same three copper at " + landed + " from age " + age + ", found " + lying()
									+ " at " + copper.position() + " aged " + copper.getAge());
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "loose_sword")
	public static void aSwordWithItsOwnBodyStaysWhereTheUserThrewIt(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).looseSword();
	}

	private void looseSword() {
		// A frame facing up saves its sword under Item and exposes it as its pick result, like a loose blade.
		Map<TagKey<EntityType<?>>, List<Holder<EntityType<?>>>> before = new IdentityHashMap<>();
		BuiltInRegistries.ENTITY_TYPE.getTags().forEach(pair -> before.put(pair.getFirst(), pair.getSecond().stream().toList()));
		Map<TagKey<EntityType<?>>, List<Holder<EntityType<?>>>> during = new IdentityHashMap<>(before);
		var loose = new ArrayList<>(before.getOrDefault(StandProofHistory.LOOSE_ITEMS, List.of()));
		loose.add(EntityType.ITEM_FRAME.builtInRegistryHolder());
		during.put(StandProofHistory.LOOSE_ITEMS, loose);
		scene.afterTest(() -> BuiltInRegistries.ENTITY_TYPE.bindTags(before));
		BuiltInRegistries.ENTITY_TYPE.bindTags(during);
		user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		ServerPlayer other = player(1.5, 2.5);
		other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_SWORD));
		WholeWorldSession session = mark("loose_sword");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(user.drop(true) && other.drop(true), "both swords must leave their owners");
			ItemEntity thrown = lying(Items.IRON_SWORD);
			ItemFrame blade = new ItemFrame(scene.level, scene.at(2, 2, 2), Direction.UP);
			blade.setItem(thrown.getItem().copy());
			thrown.discard();
			helper.assertTrue(scene.level.addFreshEntity(blade) && blade.getPickResult().is(Items.IRON_SWORD),
					"the loose sword did not enter the world");
			Vec3 at = blade.position();
			helper.runAfterDelay(3, () -> rewind(session, () -> {
				count(user.getInventory(), Items.IRON_SWORD, 0);
				count(scene.online(other.getUUID()).getInventory(), Items.STONE_SWORD, 1);
				helper.assertTrue(scene.level.getEntity(blade.getUUID()) == blade && blade.position().equals(at)
						&& blade.getItem().is(Items.IRON_SWORD) && lying().isEmpty(), "only the user's sword should still be lying here");
			}));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cows_ordinary")
	public static void ordinaryCows(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).cows();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cows_once")
	public static void cowsOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).cows();
	}

	private void cows() {
		ServerPlayer other = player(4.5, 4.5);
		Cow first = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 2));
		Cow second = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 2));
		first.setAge(0);
		second.setAge(0);
		WholeWorldSession session = mark("cows");
		ItemEntity[] drops = new ItemEntity[2];
		helper.runAfterDelay(1, () -> {
			for (int index = 0; index < drops.length; index++) {
				Cow cow = index == 0 ? first : second;
				cow.hurt(scene.level.damageSources().generic(), 100);
				helper.assertTrue(cow.isDeadOrDying(), "the cow survived");
				ItemEntity beef = lying().stream().filter(item -> item.getItem().is(Items.BEEF) && item != drops[0])
						.findFirst().orElseThrow();
				beef.setDeltaMovement(Vec3.ZERO);
				beef.setNoGravity(true);
				drops[index] = beef;
			}
		});
		helper.runAfterDelay(23, () -> {
			helper.assertTrue(drops[0].isAlive() && drops[1].isAlive(), "the two drops must still be separate");
			// Same-tick pickups are matched by distance. Each player touches the stack at their feet.
			user.setPos(drops[0].position());
			other.setPos(drops[1].position());
			int kept = take(user, drops[0]).getCount();
			int lost = take(other, drops[1]).getCount();
			count(user.getInventory(), Items.BEEF, kept);
			count(other.getInventory(), Items.BEEF, lost);
			rewind(session, () -> {
				helper.assertTrue((scene.level.getEntity(first.getUUID()) instanceof Cow) == !once
						&& scene.level.getEntity(second.getUUID()) instanceof Cow, "only the source of the kept beef stays dead");
				count(user.getInventory(), Items.BEEF, kept);
				count(scene.online(other.getUUID()).getInventory(), Items.BEEF, 0);
				helper.assertTrue(lying().stream().noneMatch(item -> item.getItem().is(Items.BEEF)), "extra beef");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "furnace_ordinary")
	public static void ordinaryFurnace(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).furnace();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "furnace_once")
	public static void furnaceOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).furnace();
	}

	private void furnace() {
		BlockPos pos = litFurnace(2, 1, 1, 80);
		WholeWorldSession session = mark("furnace");
		helper.runAfterDelay(8, () -> {
			carry(user, pos, Items.IRON_INGOT);
			count(user.getInventory(), Items.IRON_INGOT, 1);
			rewind(session, () -> {
				count(user.getInventory(), Items.IRON_INGOT, 1);
				count(stored(pos), Items.RAW_IRON, once ? 0 : 1);
				count(stored(pos), Items.IRON_INGOT, 0);
			});
		});
	}

	private BlockPos litFurnace(int x, int z, int iron, int burnTicks) {
		BlockPos pos = set(x, z, Blocks.FURNACE);
		scene.level.setBlockAndUpdate(pos, scene.level.getBlockState(pos).setValue(BlockStateProperties.LIT, true));
		FurnaceBlockEntity furnace = (FurnaceBlockEntity) stored(pos);
		furnace.setItem(0, new ItemStack(Items.RAW_IRON, iron));
		CompoundTag data = furnace.saveWithFullMetadata(scene.level.registryAccess());
		data.putInt("BurnTime", burnTicks);
		data.putInt("CookTimeTotal", 200);
		data.putInt("CookTime", 195);
		furnace.loadWithComponents(data, scene.level.registryAccess());
		return pos;
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "ore_ordinary")
	public static void ordinaryOre(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).ore();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "ore_once")
	public static void oreOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).ore();
	}

	private void ore() {
		BlockPos natural = set(0, 0, Blocks.DIAMOND_ORE);
		BlockPos placed = scene.at(4, 2, 0);
		List<BlockPos> stone = List.of(scene.at(0, 2, 2), scene.at(1, 2, 2), scene.at(2, 2, 2), scene.at(4, 2, 2));
		user.getInventory().setItem(0, new ItemStack(Items.DIAMOND_ORE));
		user.getInventory().setItem(1, new ItemStack(Items.IRON_PICKAXE));
		if (once) {
			user.getInventory().setItem(2, new ItemStack(Items.STONE, stone.size()));
			set(4, 2, Blocks.STONE);
		}
		WholeWorldSession session = mark("ore");
		helper.runAfterDelay(1, () -> use(user, placed.below()));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(scene.level.getBlockState(placed).is(Blocks.DIAMOND_ORE), "ore was not placed");
			user.getInventory().selected = 1;
			for (BlockPos pos : List.of(natural, placed)) {
				helper.assertTrue(user.gameMode.destroyBlock(pos), "ore was not mined");
			}
			if (once) helper.assertTrue(user.gameMode.destroyBlock(stone.getLast()), "old stone was not mined");
			lying().forEach(item -> item.setDeltaMovement(Vec3.ZERO));
		});
		if (once) {
			helper.runAfterDelay(3, () -> {
				user.getInventory().selected = 2;
				stone.forEach(pos -> use(user, pos.below()));
				count(user.getInventory(), Items.STONE, 0);
			});
		}
		helper.runAfterDelay(14, () -> {
			lying().stream().filter(item -> item.getItem().is(Items.DIAMOND)).forEach(item -> take(user, item));
			count(user.getInventory(), Items.DIAMOND, 2);
			rewind(session, () -> {
				count(user.getInventory(), Items.DIAMOND, 2);
				count(user.getInventory(), Items.DIAMOND_ORE, once ? 0 : 1);
				helper.assertTrue(scene.level.getBlockState(natural).is(once ? Blocks.AIR : Blocks.DIAMOND_ORE)
						&& scene.level.getBlockState(placed).isAir(), "wrong ore returned");
				if (once) {
					stone.forEach(pos -> helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.STONE), "missing stone at " + pos));
					count(user.getInventory(), Items.STONE, 1);
				}
				helper.assertTrue(lying().isEmpty(), "extra drops after mining");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "blast_ordinary")
	public static void ordinaryBlast(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).blast();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "blast_once")
	public static void blastOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).blast();
	}

	private void blast() {
		BlockPos chest = set(0, 0, Blocks.CHEST);
		BlockPos loot = set(4, 0, Blocks.CHEST);
		stored(chest).setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
		((ChestBlockEntity) stored(loot)).setLootTable(BuiltInLootTables.SPAWN_BONUS_CHEST, 32L);
		WholeWorldSession session = mark("blast");
		helper.runAfterDelay(1, () -> {
			for (BlockPos pos : List.of(chest, loot)) {
				Vec3 at = pos.getCenter();
				scene.level.explode(null, at.x, at.y, at.z, 1.5F, Level.ExplosionInteraction.TNT);
				helper.assertTrue(scene.level.getBlockState(pos).isAir(), "the chest survived at " + pos);
			}
			lying().forEach(item -> item.setDeltaMovement(Vec3.ZERO));
		});
		helper.runAfterDelay(13, () -> {
			take(user, lying(Items.GOLD_INGOT));
			ItemStack kept = take(user, lying().stream().filter(item -> !item.getItem().is(Items.CHEST)
					&& item.position().distanceToSqr(loot.getCenter()) < 3).findFirst().orElseThrow());
			count(user.getInventory(), Items.GOLD_INGOT, 5);
			rewind(session, () -> {
				count(user.getInventory(), Items.GOLD_INGOT, 5);
				count(user.getInventory(), kept.getItem(), kept.getCount());
				count(stored(chest), Items.GOLD_INGOT, once ? 0 : 5);
				helper.assertTrue(once ? scene.level.getBlockState(loot).isAir()
						: ((ChestBlockEntity) stored(loot)).getLootTable() == BuiltInLootTables.SPAWN_BONUS_CHEST,
						"wrong state of the unopened chest");
				helper.assertTrue(lying().stream().noneMatch(item -> item.getItem().is(Items.GOLD_INGOT)), "extra gold");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = BATCH + "merged_ordinary")
	public static void ordinaryMergedStacks(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).mergedStacks();
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = BATCH + "merged_once")
	public static void mergedStacksOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).mergedStacks();
	}

	private ItemEntity stack(int x, int count) {
		Vec3 at = scene.at(x, 3, 2).getCenter();
		ItemEntity item = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.QUARTZ, count));
		item.setNoGravity(true);
		item.setDeltaMovement(Vec3.ZERO);
		helper.assertTrue(scene.level.addFreshEntity(item), "could not lay down the quartz");
		return item;
	}

	private void mergedStacks() {
		ItemEntity three = stack(1, 3);
		ItemEntity four = stack(3, 4);
		WholeWorldSession session = mark("merged");
		helper.runAfterDelay(1, () -> {
			three.setDeltaMovement(0.032, 0, 0);
			four.setDeltaMovement(-0.032, 0, 0);
			scene.when(() -> !three.isAlive() && four.getItem().getCount() == 7, 60, "quartz merges", () -> {
				helper.assertTrue(lying().size() == 1 && four.isAlive(), "one stack must remain after merging");
				take(user, four);
				count(user.getInventory(), Items.QUARTZ, 7);
				rewind(session, () -> {
					count(user.getInventory(), Items.QUARTZ, 7);
					List<Integer> left = lying().stream().filter(item -> item.getItem().is(Items.QUARTZ))
							.map(item -> item.getItem().getCount()).sorted().toList();
					helper.assertTrue(left.equals(once ? List.of() : List.of(3, 4)), "quartz lying after rewind " + left);
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "hopper_ordinary")
	public static void ordinaryHopper(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).hopper();
	}

	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "hopper_once")
	public static void hopperOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).hopper();
	}

	private void hopper() {
		BlockPos end = set(2, 1, Blocks.BARREL);
		BlockPos hopper = end.above();
		BlockPos start = hopper.above();
		scene.level.setBlockAndUpdate(hopper, Blocks.HOPPER.defaultBlockState());
		((HopperBlockEntity) stored(hopper)).setCooldown(10);
		scene.level.setBlockAndUpdate(start, Blocks.BARREL.defaultBlockState());
		stored(start).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
		stored(start).setItem(1, new ItemStack(Items.GOLD_INGOT, 2));
		BlockPos sign = set(4, 1, Blocks.OAK_SIGN);
		ServerPlayer other = player(3.5, 2.5);
		WholeWorldSession session = mark("hopper");
		helper.runAfterDelay(1, () -> {
			carry(other, start, Items.GOLD_INGOT);
			count(other.getInventory(), Items.GOLD_INGOT, 2);
			SignBlockEntity writing = (SignBlockEntity) scene.level.getBlockEntity(sign);
			helper.assertTrue(writing.setText(writing.getFrontText().setMessage(0, Component.literal(other.getStringUUID())), true),
					"the sign did not change");
			scene.when(() -> stored(end).countItem(Items.IRON_INGOT) == 5, 85, "the hopper carries five ingots", () -> {
				carry(user, end, Items.IRON_INGOT);
				count(user.getInventory(), Items.IRON_INGOT, 5);
				rewind(session, () -> {
					count(user.getInventory(), Items.IRON_INGOT, 5);
					count(stored(start), Items.IRON_INGOT, once ? 0 : 5);
					count(stored(start), Items.GOLD_INGOT, 2);
					count(scene.online(other.getUUID()).getInventory(), Items.GOLD_INGOT, 0);
					helper.assertTrue(stored(hopper).isEmpty() && stored(end).isEmpty() && lying().isEmpty(), "extra stock");
					SignBlockEntity back = (SignBlockEntity) scene.level.getBlockEntity(sign);
					helper.assertTrue(back.getFrontText().getMessage(0, false).getString().isEmpty(), "the writing stayed");
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 500, batch = BATCH + "piglin_ordinary")
	public static void ordinaryBarter(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).barter();
	}

	@GameTest(template = "empty", timeoutTicks = 500, batch = BATCH + "piglin_once")
	public static void barterOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).barter();
	}

	private void barter() {
		user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
		user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 3));
		Piglin piglin = helper.spawn(EntityType.PIGLIN, new BlockPos(2, 2, 2));
		piglin.setImmuneToZombification(true);
		piglin.setPersistenceRequired();
		piglin.setBaby(false);
		piglin.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		Vec3 then = piglin.position();
		WholeWorldSession session = mark("barter");
		Set<UUID> seen = new HashSet<>();
		helper.runAfterDelay(1, () -> trade(piglin, seen, () -> trade(piglin, seen, () -> trade(piglin, seen, () -> {
			count(user.getInventory(), Items.GOLD_INGOT, 0);
			helper.assertTrue(lying().size() == 3 && lying().stream().allMatch(item -> seen.contains(item.getUUID())),
					"three separate stacks must remain from the trades, found " + lying());
			ItemStack goods = take(user, lying().stream().filter(item -> !item.hasPickUpDelay()).findFirst().orElseThrow());
			piglin.setPos(then.add(1, 0, 0));
			rewind(session, () -> {
				count(user.getInventory(), Items.GOLD_INGOT, once ? 2 : 3);
				count(user.getInventory(), goods.getItem(), goods.getCount());
				Entity back = scene.level.getEntity(piglin.getUUID());
				helper.assertTrue(back instanceof Piglin trader && trader.position().distanceToSqr(then) < 0.001
						&& trader.getOffhandItem().isEmpty() && lying().isEmpty(), "the piglin or its trade did not rewind");
			});
		}))));
	}

	private void trade(Piglin piglin, Set<UUID> seen, Runnable next) {
		user.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(piglin, false, InteractionHand.MAIN_HAND));
		helper.assertTrue(piglin.getOffhandItem().is(Items.GOLD_INGOT), "the piglin did not accept the gold");
		scene.when(() -> lying().stream().anyMatch(item -> item.getOwner() == piglin && !seen.contains(item.getUUID())),
				150, "the piglin pays", () -> {
					ItemEntity goods = lying().stream().filter(item -> item.getOwner() == piglin && !seen.contains(item.getUUID()))
							.findFirst().orElseThrow();
					seen.add(goods.getUUID());
					// Keep the three payments apart and clear of the piglin until one is picked up.
					goods.setNoGravity(true);
					goods.setDeltaMovement(Vec3.ZERO);
					goods.setPos(scene.at(2 * seen.size() - 2, 5, 2).getCenter());
					helper.runAfterDelay(2, next);
				});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bucket_ordinary")
	public static void ordinaryBucket(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, false).buckets();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bucket_once")
	public static void bucketsOnce(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).buckets();
	}

	private void buckets() {
		BlockPos lava = set(0, 0, Blocks.LAVA);
		BlockPos water = scene.at(4, 2, 4);
		user.getInventory().setItem(0, new ItemStack(Items.BUCKET));
		if (once) user.getInventory().setItem(1, new ItemStack(Items.WATER_BUCKET));
		WholeWorldSession session = mark("buckets");
		helper.runAfterDelay(1, () -> bucket(lava, 0));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(scene.level.getBlockState(lava).isAir(), "lava was not scooped up");
			if (once) {
				bucket(water, 1);
				helper.assertTrue(scene.level.getFluidState(water).isSource(), "water was not poured");
			}
			rewind(session, () -> {
				count(user.getInventory(), Items.LAVA_BUCKET, 1);
				helper.assertTrue(scene.level.getBlockState(lava).is(once ? Blocks.AIR : Blocks.LAVA), "wrong lava cell");
				if (once) {
					count(user.getInventory(), Items.BUCKET, 1);
					count(user.getInventory(), Items.WATER_BUCKET, 0);
					helper.assertTrue(scene.level.getBlockState(water).is(Blocks.WATER)
							&& scene.level.getFluidState(water).isSource(), "water was lost");
				}
			});
		});
	}

	private void bucket(BlockPos pos, int slot) {
		WorldHistorySquareGameTests.send(user, pos.above(2));
		user.setXRot(90);
		user.getInventory().selected = slot;
		helper.assertTrue(user.gameMode.useItem(user, scene.level, user.getMainHandItem(), InteractionHand.MAIN_HAND)
				.consumesAction(), "bucket use failed at " + pos);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "discs")
	public static void oneStandThroughTwoDiscs(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).discs();
	}

	private void discs() {
		ModConfigSpec.ConfigValue<MultiplayerMode> mode = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Stand settings", "Stand uniqueness", "multiplayerMode"));
		MultiplayerMode before = mode.get();
		scene.afterTest(() -> mode.set(before));
		mode.set(MultiplayerMode.ALWAYS);
		helper.assertTrue(StandUniqueness.isOneAtATime(scene.server, ModStands.HIEROPHANT_GREEN.getId()),
				"the server must allow only one Stand of this family");
		StandHolders holders = StandHolders.get(scene.server);
		List<String> old = holders.discRecords();
		scene.afterTest(() -> holders.discRecords().stream().filter(record -> !old.contains(record)).toList()
				.forEach(holders::removeDiscRecord));
		ServerPlayer robbed = player(1.5, 1.5);
		ServerPlayer reader = player(2.5, 1.5);
		ServerPlayer other = player(3.5, 1.5);
		ServerPlayer stranger = player(4.5, 1.5);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		WorldHistorySquareGameTests.send(stranger, WorldHistorySquareGameTests.in(scene, far, 8, 8));
		PowerClass.STAND.attachGet(robbed).setStand(ModStands.HIEROPHANT_GREEN.get());
		PowerClass.STAND.attachGet(other).setStand(ModStands.THE_WORLD.get());
		WholeWorldSession session = mark("two_discs");
		helper.runAfterDelay(1, () -> {
			reader.setItemInHand(InteractionHand.MAIN_HAND, extract(robbed));
			PowerClass.STAND.attachGet(other).setStand(null);
		});
		helper.runAfterDelay(2, () -> {
			reader.gameMode.useItem(reader, scene.level, reader.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(reader.getMainHandItem().isEmpty()
					&& PowerClass.STAND.attachGet(reader).getPowerType() == ModStands.HIEROPHANT_GREEN.get(),
					"the middle player did not use the first disc");
		});
		helper.runAfterDelay(3, () -> {
			ItemStack disc = extract(reader);
			UUID id = StandDiscItem.discId(disc);
			stranger.setItemInHand(InteractionHand.MAIN_HAND, disc);
			helper.runAfterDelay(1, () -> rewind(session, () -> {
				for (ServerPlayer player : List.of(robbed, reader, other, stranger, user)) {
					ServerPlayer back = scene.online(player.getUUID());
					count(back.getInventory(), ModItems.STAND_DISC.get(), player == stranger ? 1 : 0);
					StandPower power = PowerClass.STAND.attachGet(back);
					helper.assertTrue(player == other ? power.getPowerType() == ModStands.THE_WORLD.get()
							&& ModStands.THE_WORLD.getId().equals(holders.getHeld(back.getUUID()))
							: !power.hasPower() && holders.getHeld(back.getUUID()) == null, "wrong holder after the second disc");
				}
				helper.assertTrue(id.equals(StandDiscItem.discId(stranger.getMainHandItem()))
						&& ModStands.HIEROPHANT_GREEN.getId().equals(holders.standsByDisc().get(id))
						&& holders.discRecords().size() == old.size() + 1 && lying().isEmpty(), "the disc record differs");
			}));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "rebuilt")
	public static void aCellCanPayForSeveralPlacementsAndForAnotherPlayersBlock(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).rebuilt();
	}

	private void rebuilt() {
		BlockPos reused = set(1, 0, Blocks.AIR);
		BlockPos replaced = set(2, 1, Blocks.SPRUCE_PLANKS);
		BlockPos lent = scene.at(3, 2, 1);
		BlockPos wall = set(1, 3, Blocks.STONE);
		ServerPlayer other = player(4.5, 3.5);
		other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BIRCH_PLANKS));
		user.getInventory().setItem(0, new ItemStack(Items.OAK_PLANKS));
		user.getInventory().setItem(1, new ItemStack(Items.TORCH));
		WholeWorldSession session = mark("rebuilt");
		helper.runAfterDelay(1, () -> {
			use(other, lent.below());
			user.getInventory().selected = 1;
			helper.assertTrue(user.gameMode.useItemOn(user, scene.level, user.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(wall.getCenter().add(0.5, 0, 0), Direction.EAST, wall, false)).consumesAction()
					&& scene.level.getBlockState(wall.east()).is(Blocks.WALL_TORCH), "the torch must be on the wall");
		});
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(user.gameMode.destroyBlock(lent) && user.gameMode.destroyBlock(replaced), "both blocks must break");
		});
		helper.runAfterDelay(3, () -> {
			pickUp(Items.BIRCH_PLANKS);
			pickUp(Items.SPRUCE_PLANKS);
		});
		helper.runAfterDelay(4, () -> place(replaced, Items.SPRUCE_PLANKS));
		for (int step = 5; step <= 11; step += 3) {
			helper.runAfterDelay(step, () -> place(reused, Items.OAK_PLANKS));
			helper.runAfterDelay(step + 1, () -> helper.assertTrue(user.gameMode.destroyBlock(reused), "the planks must break"));
			helper.runAfterDelay(step + 2, () -> pickUp(Items.OAK_PLANKS));
		}
		helper.runAfterDelay(14, () -> rewind(session, () -> {
			count(user.getInventory(), Items.OAK_PLANKS, 1);
			count(user.getInventory(), Items.SPRUCE_PLANKS, 0);
			count(user.getInventory(), Items.BIRCH_PLANKS, 1);
			count(scene.online(other.getUUID()).getInventory(), Items.BIRCH_PLANKS, 0);
			count(user.getInventory(), Items.TORCH, 0);
			helper.assertTrue(scene.level.getBlockState(replaced).is(Blocks.SPRUCE_PLANKS)
					&& scene.level.getBlockState(reused).isAir() && scene.level.getBlockState(lent).isAir()
					&& scene.level.getBlockState(wall.east()).is(Blocks.WALL_TORCH) && lying().isEmpty(), "wrong blocks after rewind");
		}));
	}

	private void place(BlockPos pos, Item item) {
		user.getInventory().selected = user.getInventory().findSlotMatchingItem(new ItemStack(item));
		helper.assertTrue(user.getMainHandItem().is(item), "missing block to place " + item);
		use(user, pos.below());
	}

	private void pickUp(Item item) {
		ItemEntity drop = lying(item);
		drop.setNoPickUpDelay();
		take(user, drop);
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "fixtures")
	public static void knockingOutAFrameAndTakingDownAnArmorStand(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).displays();
	}

	private void displays() {
		ItemFrame frame = new ItemFrame(scene.level, scene.at(1, 2, 1), Direction.UP);
		frame.setItem(new ItemStack(Items.EMERALD));
		helper.assertTrue(scene.level.addFreshEntity(frame), "missing frame");
		ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(3, 2, 1));
		WholeWorldSession session = mark("displays");
		helper.runAfterDelay(1, () -> {
			user.attack(frame);
			helper.assertTrue(frame.isAlive() && frame.getItem().isEmpty(), "the hit must empty the frame");
		});
		helper.runAfterDelay(2, () -> pickUp(Items.EMERALD));
		helper.runAfterDelay(3, () -> {
			user.attack(stand);
			if (stand.isAlive()) user.attack(stand);
			helper.assertTrue(stand.isRemoved(), "the stand was not taken down");
		});
		helper.runAfterDelay(4, () -> {
			pickUp(Items.ARMOR_STAND);
			rewind(session, () -> {
				count(user.getInventory(), Items.EMERALD, 1);
				count(user.getInventory(), Items.ARMOR_STAND, 1);
				helper.assertTrue(scene.level.getEntity(frame.getUUID()) instanceof ItemFrame back && back.getItem().isEmpty()
						&& scene.level.getEntity(stand.getUUID()) == null && lying().isEmpty(), "a display returned with the item");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "ejected")
	public static void aDropperDispenserAndCrafterPayForTheirOutput(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).ejected();
	}

	private void ejected() {
		BlockPos dropper = set(0, 2, Blocks.DROPPER);
		BlockPos dispenser = set(2, 2, Blocks.DISPENSER);
		BlockPos crafter = set(4, 2, Blocks.CRAFTER);
		for (BlockPos pos : List.of(dropper, dispenser)) {
			scene.level.setBlockAndUpdate(pos, scene.level.getBlockState(pos).setValue(DispenserBlock.FACING, Direction.NORTH));
		}
		stored(dropper).setItem(0, new ItemStack(Items.EMERALD));
		stored(dispenser).setItem(0, new ItemStack(Items.DIAMOND));
		stored(crafter).setItem(0, new ItemStack(Items.OAK_LOG));
		WholeWorldSession session = mark("ejected");
		helper.runAfterDelay(1, () -> {
			for (BlockPos pos : List.of(dropper, dispenser, crafter)) {
				scene.level.getBlockState(pos).tick(scene.level, pos, scene.level.getRandom());
				helper.assertTrue(stored(pos).isEmpty(), "no output from " + pos);
			}
		});
		helper.runAfterDelay(2, () -> {
			pickUp(Items.EMERALD);
			pickUp(Items.DIAMOND);
			pickUp(Items.OAK_PLANKS);
			rewind(session, () -> {
				count(user.getInventory(), Items.EMERALD, 1);
				count(user.getInventory(), Items.DIAMOND, 1);
				count(user.getInventory(), Items.OAK_PLANKS, 4);
				helper.assertTrue(stored(dropper).isEmpty() && stored(dispenser).isEmpty() && stored(crafter).isEmpty()
						&& lying().isEmpty(), "an output was refunded");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "doors")
	public static void twoDoorsInOneStackSpendBothPairsOfHalves(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).doors();
	}

	private void doors() {
		List<BlockPos> doors = List.of(scene.at(2, 2, 3), scene.at(2, 2, 0));
		for (BlockPos door : doors) {
			scene.level.setBlock(door, Blocks.OAK_DOOR.defaultBlockState(), Block.UPDATE_CLIENTS);
			scene.level.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState()
					.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
		}
		WholeWorldSession session = mark("door_pairs");
		helper.runAfterDelay(1, () -> {
			doors.forEach(pos -> helper.assertTrue(user.gameMode.destroyBlock(pos), "door was not mined"));
			List<ItemEntity> drops = lying();
			helper.assertTrue(drops.size() == 2, "each door should give one item");
			for (ItemEntity door : drops) {
				door.setNoGravity(true);
				door.setDeltaMovement(Vec3.ZERO);
				door.setPos(scene.at(2, 5, 2).getCenter());
			}
			scene.when(() -> lying().size() == 1 && lying(Items.OAK_DOOR).getItem().getCount() == 2, 60, "doors merge", () -> {
				pickUp(Items.OAK_DOOR);
				rewind(session, () -> {
					count(user.getInventory(), Items.OAK_DOOR, 2);
					for (BlockPos door : doors) {
						helper.assertTrue(scene.level.getBlockState(door).isAir() && scene.level.getBlockState(door.above()).isAir(),
								"one door paid twice and the other came back");
					}
				});
			});
		});
	}

	private BlockPos chute(BlockPos end) {
		scene.level.setBlockAndUpdate(end.above(), Blocks.HOPPER.defaultBlockState());
		((HopperBlockEntity) stored(end.above())).setCooldown(8);
		BlockPos source = end.above(2);
		scene.level.setBlockAndUpdate(source, Blocks.BARREL.defaultBlockState());
		return source;
	}

	@GameTest(template = "empty", timeoutTicks = 160, batch = BATCH + "refills")
	public static void unchangedEndsOfHopperChainsKeepTheirTransfers(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).refills();
	}

	private void refills() {
		BlockPos out = set(1, 1, Blocks.BARREL);
		BlockPos in = chute(out);
		BlockPos refilled = set(3, 1, Blocks.BARREL);
		BlockPos supply = chute(refilled);
		stored(refilled).setItem(0, new ItemStack(Items.EMERALD, 10));
		stored(supply).setItem(0, new ItemStack(Items.EMERALD, 10));
		ServerPlayer other = player(3.5, 3.5);
		user.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 10));
		WholeWorldSession session = mark("refills");
		helper.runAfterDelay(1, () -> {
			carry(user, in, Items.IRON_INGOT);
			carry(other, refilled, Items.EMERALD);
			count(other.getInventory(), Items.EMERALD, 10);
			scene.when(() -> stored(out).countItem(Items.IRON_INGOT) == 10
					&& stored(refilled).countItem(Items.EMERALD) == 10, 120, "both hoppers finish", () -> {
				carry(user, out, Items.IRON_INGOT);
				rewind(session, () -> {
					count(user.getInventory(), Items.IRON_INGOT, 10);
					count(scene.online(other.getUUID()).getInventory(), Items.EMERALD, 0);
					count(stored(refilled), Items.EMERALD, 20);
					for (BlockPos empty : List.of(in, out, supply, out.above(), refilled.above())) {
						helper.assertTrue(stored(empty).isEmpty(), "extra stock at " + empty);
					}
					helper.assertTrue(lying().isEmpty(), "loose stock from a hopper");
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "new_hopper")
	public static void aNewHopperKeepsWhatItDrewFromTheOldChest(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).newHopper(false, false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper_emptied")
	public static void anEmptiedNewHopperStillChargesTheChestAbove(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).newHopper(false, true);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper_in_hole")
	public static void aHopperInAMinedHoleKeepsTheOldChestEmpty(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).newHopper(true, false);
	}

	private void newHopper(boolean hole, boolean empty) {
		BlockPos pos = set(2, 1, hole ? Blocks.OAK_PLANKS : Blocks.AIR);
		scene.level.setBlockAndUpdate(pos.above(), Blocks.CHEST.defaultBlockState());
		stored(pos.above()).setItem(0, new ItemStack(Items.REDSTONE, 3));
		user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HOPPER));
		WholeWorldSession session = mark(hole ? "hopper_in_hole" : empty ? "hopper_emptied" : "new_hopper");
		if (hole) {
			helper.runAfterDelay(1, () -> helper.assertTrue(user.gameMode.destroyBlock(pos), "the hole was not mined"));
			helper.runAfterDelay(2, () -> pickUp(Items.OAK_PLANKS));
		}
		helper.runAfterDelay(hole ? 3 : 1, () -> {
			use(user, pos.below());
			scene.when(() -> stored(pos).countItem(Items.REDSTONE) == 3, 40, "the new hopper empties the chest", () -> {
				if (empty) carry(user, pos, Items.REDSTONE);
				count(stored(pos.above()), Items.REDSTONE, 0);
				count(stored(pos), Items.REDSTONE, empty ? 0 : 3);
				rewind(session, () -> {
					helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.HOPPER), "the hopper did not stay");
					count(stored(pos.above()), Items.REDSTONE, 0);
					count(stored(pos), Items.REDSTONE, empty ? 0 : 3);
					count(user.getInventory(), Items.REDSTONE, empty ? 3 : 0);
					count(user.getInventory(), Items.OAK_PLANKS, hole ? 1 : 0);
					count(user.getInventory(), Items.HOPPER, 0);
					helper.assertTrue(lying().isEmpty(), "the chest paid twice");
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bows")
	public static void aPlainBowDoesNotCostTheChestItsEnchantedBow(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).bows();
	}

	private void bows() {
		BlockPos end = set(2, 1, Blocks.BARREL);
		BlockPos source = chute(end);
		ItemStack enchanted = new ItemStack(Items.BOW);
		enchanted.enchant(scene.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER), 1);
		stored(end).setItem(0, enchanted.copy());
		stored(source).setItem(0, new ItemStack(Items.BOW));
		WholeWorldSession session = mark("bows");
		helper.runAfterDelay(1, () -> scene.when(() -> stored(end).countItem(Items.BOW) == 2, 40, "the plain bow arrives", () -> {
			AbstractContainerMenu menu = open(user, end);
			helper.assertTrue(ItemStack.matches(menu.getSlot(1).getItem(), new ItemStack(Items.BOW)), "wrong bow in the second slot");
			menu.clicked(1, 0, ClickType.QUICK_MOVE, user);
			user.closeContainer();
			rewind(session, () -> {
				count(user.getInventory(), Items.BOW, 1);
				count(stored(end), Items.BOW, 1);
				helper.assertTrue(ItemStack.matches(stored(end).getItem(0), enchanted) && stored(source).isEmpty()
						&& stored(end.above()).isEmpty(), "the enchanted bow paid for the plain one");
			});
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "gathered")
	public static void aHopperGatheredTheStackOfTheMark(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).gathered();
	}

	private void gathered() {
		BlockPos end = set(2, 2, Blocks.BARREL);
		BlockPos hopper = end.above();
		scene.level.setBlockAndUpdate(hopper.above(), Blocks.AIR.defaultBlockState());
		scene.level.setBlockAndUpdate(hopper, Blocks.HOPPER.defaultBlockState());
		((HopperBlockEntity) stored(hopper)).setCooldown(8);
		Vec3 at = hopper.above().getCenter();
		ItemEntity stack = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.QUARTZ, 6), 0, 0, 0);
		stack.setNoGravity(true);
		helper.assertTrue(scene.level.addFreshEntity(stack), "the quartz did not enter the world");
		WholeWorldSession session = mark("gathered");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(stack.isAlive(), "the stack must still be loose at the mark");
			// After taking the stack the hopper still needs six separate eight-tick pushes.
			scene.when(() -> stored(end).countItem(Items.QUARTZ) == 6, 80, "the hopper gathers the quartz", () -> {
				carry(user, end, Items.QUARTZ);
				rewind(session, () -> {
					count(user.getInventory(), Items.QUARTZ, 6);
					helper.assertTrue(stored(end).isEmpty() && stored(hopper).isEmpty() && lying().isEmpty()
							&& scene.level.getEntity(stack.getUUID()) == null, "the gathered quartz came back a second time");
				});
			});
		});
	}

	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 700, batch = BATCH + "stored")
	public static void aHopperFedFurnaceAndAnUnloadedChainKeepTheirStock(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).storedChain();
	}

	private void storedChain() {
		ChunkPos cold = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 38));
		ChunkPos center = new ChunkPos(cold.x + 8, cold.z);
		ChunkPos hot = new ChunkPos(center.x + 8, center.z);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper).holdChunk(cold);
		new GameTestChunkTickets(helper).holdChunk(hot);
		BlockPos end = WorldHistorySquareGameTests.in(scene, cold, 6, 6);
		BlockPos source = chuteWithBarrel(end);
		stored(source).setItem(0, new ItemStack(Items.GOLD_INGOT));
		BlockPos stone = end.east(4);
		scene.level.setBlockAndUpdate(stone.below(), Blocks.STONE.defaultBlockState());
		BlockPos furnace = WorldHistorySquareGameTests.in(scene, hot, 6, 6);
		scene.level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
		stored(furnace).setItem(1, new ItemStack(Items.COAL));
		BlockPos input = chute(furnace);
		scene.afterTest(() -> {
			WorldHistoryDataGameTests.clearFarPlace(scene.level, cold, source, end.above(), end, stone, stone.below());
			WorldHistoryDataGameTests.clearFarPlace(scene.level, hot, input, furnace.above(), furnace);
		});
		WorldHistorySquareGameTests.send(user, stone.south(2));
		user.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE));
		user.getInventory().setItem(1, new ItemStack(Items.RAW_IRON));
		WholeWorldSession session = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_square_stored_chain"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), center, 8)));
		helper.runAfterDelay(1, () -> {
			use(user, stone.below());
			scene.when(() -> stored(end).countItem(Items.GOLD_INGOT) == 1, 50, "the cold chain finishes", () -> {
				WorldHistorySquareGameTests.send(user, furnace.south(2));
				// The scene has no client to acknowledge the teleport and move the player's chunk tickets.
				scene.level.getChunkSource().move(user);
				tickets.release();
				carry(user, input, Items.RAW_IRON);
				count(stored(input), Items.RAW_IRON, 1);
				scene.when(() -> stored(furnace).countItem(Items.IRON_INGOT) == 1, 260, "the hopper feeds the furnace", () ->
						scene.when(() -> LoadedChunks.find(scene.level, cold.toLong()) == null, 300, "the cold chunk unloads", () -> {
					carry(user, furnace, Items.IRON_INGOT);
					rewind(session, () -> {
						helper.assertTrue(LoadedChunks.find(scene.level, cold.toLong()) == null, "the rewind loaded the cold chunk");
						count(user.getInventory(), Items.COBBLESTONE, 0);
						count(user.getInventory(), Items.IRON_INGOT, 1);
						count(user.getInventory(), Items.RAW_IRON, 0);
						count(stored(furnace), Items.RAW_IRON, 0);
						helper.assertTrue(stored(input).isEmpty() && stored(furnace.above()).isEmpty(), "ore returned to the feed");
						tickets.holdChunk(cold);
						helper.assertTrue(scene.level.getBlockState(stone).is(Blocks.COBBLESTONE), "the stored block was removed");
						count(stored(source), Items.GOLD_INGOT, 0);
						count(stored(end), Items.GOLD_INGOT, 1);
					});
				}));
			});
		});
	}

	private BlockPos chuteWithBarrel(BlockPos end) {
		scene.level.setBlockAndUpdate(end, Blocks.BARREL.defaultBlockState());
		return chute(end);
	}

	private ItemEntity throwOnHopper(BlockPos hopper) {
		helper.assertTrue(user.drop(true), "the user did not throw the diamonds");
		ItemEntity thrown = lying(Items.DIAMOND);
		thrown.setNoGravity(true);
		thrown.setDeltaMovement(Vec3.ZERO);
		thrown.setPos(hopper.above().getCenter());
		count(user.getInventory(), Items.DIAMOND, 0);
		return thrown;
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper_throw")
	public static void aThrownStackInANewHopperIsNotPaidToTheUser(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).hopperThrow();
	}

	private void hopperThrow() {
		BlockPos hopper = set(2, 1, Blocks.AIR);
		scene.level.setBlockAndUpdate(hopper.above(), Blocks.AIR.defaultBlockState());
		user.getInventory().setItem(0, new ItemStack(Items.HOPPER));
		user.getInventory().setItem(1, new ItemStack(Items.DIAMOND, 64));
		WholeWorldSession session = mark("hopper_throw");
		helper.runAfterDelay(1, () -> {
			use(user, hopper.below());
			((HopperBlockEntity) stored(hopper)).setCooldown(8);
		});
		helper.runAfterDelay(2, () -> {
			user.getInventory().selected = 1;
			ItemEntity thrown = throwOnHopper(hopper);
			scene.when(() -> !thrown.isAlive() && stored(hopper).countItem(Items.DIAMOND) == 64, 30, "the hopper takes the stack",
					() -> rewind(session, () -> {
						count(stored(hopper), Items.DIAMOND, 64);
						count(user.getInventory(), Items.DIAMOND, 0);
						count(user.getInventory(), Items.HOPPER, 0);
						helper.assertTrue(lying().isEmpty(), "a second stack was laid down");
					}));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 800, batch = BATCH + "sorter")
	public static void aKeptSorterPaysForBothAThrowAndTheStackInTheStream(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).sorter();
	}

	private void sorter() {
		BlockPos hopper = set(3, 1, Blocks.HOPPER);
		BlockPos end = hopper.below();
		scene.level.setBlockAndUpdate(end, Blocks.BARREL.defaultBlockState());
		((HopperBlockEntity) stored(hopper)).setCooldown(10);
		for (int x = 0; x <= 4; x++) {
			for (int z = 0; z <= 2; z++) {
				BlockPos pos = scene.at(x, 3, z);
				boolean channel = z == 1 && x > 0 && x < 4;
				scene.level.setBlockAndUpdate(pos, (channel ? Blocks.AIR : Blocks.STONE).defaultBlockState());
				if (channel && x < 3) scene.level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
			}
		}
		BlockPos spring = scene.at(1, 3, 1);
		scene.level.setBlockAndUpdate(spring, Blocks.WATER.defaultBlockState());
		Vec3 at = spring.getCenter();
		ItemEntity floating = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.QUARTZ, 6), 0.08, 0, 0);
		helper.assertTrue(scene.level.addFreshEntity(floating), "missing quartz");
		BlockPos furnace = litFurnace(4, 4, 1, 800);
		user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 64));
		WholeWorldSession session = mark("sorter");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(floating.isAlive() && !floating.blockPosition().equals(hopper.above()), "the quartz must travel after the mark");
			ItemEntity thrown = throwOnHopper(hopper);
			scene.when(() -> stored(end).countItem(Items.QUARTZ) == 6 && stored(end).countItem(Items.DIAMOND) == 64,
					730, "the sorter collects both stacks", () -> {
				helper.assertTrue(!floating.isAlive() && !thrown.isAlive(), "the sorter did not take both drops");
				carry(user, furnace, Items.IRON_INGOT);
				rewind(session, () -> {
					count(user.getInventory(), Items.IRON_INGOT, 1);
					count(stored(furnace), Items.RAW_IRON, 0);
					for (Item item : List.of(Items.DIAMOND, Items.QUARTZ)) {
						count(user.getInventory(), item, 0);
						count(stored(end), item, item == Items.DIAMOND ? 64 : 6);
					}
					helper.assertTrue(stored(hopper).isEmpty() && lying().isEmpty() && scene.level.getEntity(floating.getUUID()) == null,
							"a stack paid for by the sorter came back again");
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "harvested")
	public static void theDropTakenFromAHopperCostsTheBlockAboveIt(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).harvested();
	}

	private void harvested() {
		BlockPos hopper = set(2, 1, Blocks.HOPPER);
		BlockPos old = hopper.above();
		scene.level.setBlockAndUpdate(old, Blocks.OAK_PLANKS.defaultBlockState());
		((HopperBlockEntity) stored(hopper)).setCooldown(8);
		WholeWorldSession session = mark("harvested");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(user.gameMode.destroyBlock(old), "the old block was not mined");
			lying(Items.OAK_PLANKS).setDeltaMovement(Vec3.ZERO);
			scene.when(() -> stored(hopper).countItem(Items.OAK_PLANKS) == 1, 30, "the hopper catches the drop", () -> {
				carry(user, hopper, Items.OAK_PLANKS);
				rewind(session, () -> {
					count(user.getInventory(), Items.OAK_PLANKS, 1);
					helper.assertTrue(scene.level.getBlockState(old).isAir() && stored(hopper).isEmpty() && lying().isEmpty(),
							"the hopper gave back the drop and its block");
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 240, batch = BATCH + "last_placement")
	public static void onlyTheFinalBlockOfAStackStillStandsAtThePress(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).lastPlacement();
	}

	private void lastPlacement() {
		BlockPos pos = set(1, 0, Blocks.AIR);
		ServerPlayer builder = player(3.5, 2.5);
		builder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BIRCH_PLANKS, 64));
		WholeWorldSession session = mark("last_placement");
		for (int step = 1; step <= 190; step += 3) {
			helper.runAfterDelay(step, () -> use(builder, pos.below()));
			if (step < 190) {
				helper.runAfterDelay(step + 1, () -> helper.assertTrue(user.gameMode.destroyBlock(pos), "the block was not mined"));
				helper.runAfterDelay(step + 2, () -> pickUp(Items.BIRCH_PLANKS));
			}
		}
		helper.runAfterDelay(191, () -> {
			count(user.getInventory(), Items.BIRCH_PLANKS, 63);
			count(builder.getInventory(), Items.BIRCH_PLANKS, 0);
			helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.BIRCH_PLANKS), "the last block should stand");
			rewind(session, () -> {
				count(user.getInventory(), Items.BIRCH_PLANKS, 63);
				count(scene.online(builder.getUUID()).getInventory(), Items.BIRCH_PLANKS, 1);
				helper.assertTrue(scene.level.getBlockState(pos).isAir() && lying().isEmpty(), "the last block was returned twice");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 4300, batch = BATCH + "new_output")
	public static void aFurnacesNextBatchDoesNotRepayAnEarlierWithdrawal(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).newOutput();
	}

	private void newOutput() {
		BlockPos furnace = litFurnace(2, 1, 20, 4200);
		ServerPlayer other = player(3.5, 3.5);
		WholeWorldSession session = mark("new_output");
		helper.runAfterDelay(1, () -> scene.when(() -> stored(furnace).countItem(Items.IRON_INGOT) == 10,
				2000, "the first ten ingots", () -> {
			carry(other, furnace, Items.IRON_INGOT);
			count(other.getInventory(), Items.IRON_INGOT, 10);
			scene.when(() -> stored(furnace).countItem(Items.IRON_INGOT) == 1, 220, "the eleventh ingot", () -> {
				carry(user, furnace, Items.IRON_INGOT);
				scene.when(() -> stored(furnace).countItem(Items.IRON_INGOT) == 9, 1900, "the last nine ingots", () ->
						rewind(session, () -> {
							count(stored(furnace), Items.RAW_IRON, 0);
							count(stored(furnace), Items.IRON_INGOT, 19);
							count(user.getInventory(), Items.IRON_INGOT, 1);
							count(scene.online(other.getUUID()).getInventory(), Items.IRON_INGOT, 0);
							helper.assertTrue(lying().isEmpty(), "extra ingots were laid down");
						}));
			});
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "many_pickups")
	public static void fiveHundredPickupsAmongTwentyThousandChanges(GameTestHelper helper) {
		new WorldHistoryOriginsGameTests(helper, true).manyPickups();
	}

	private void manyPickups() {
		ChunkPos chunk = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos first = chunk.getBlockAt(3, scene.level.getMinBuildHeight() + 30, 3);
		BlockPos last = first.offset(9, 199, 9);
		WorldHistorySquareGameTests.send(user, first.offset(-1, 2, 5));
		scene.afterTest(() -> {
			for (BlockPos pos : BlockPos.betweenClosed(first, last)) {
				scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk);
		});
		for (BlockPos pos : BlockPos.betweenClosed(first, last)) {
			Block block = pos.getY() < first.getY() + 5 ? Blocks.OAK_PLANKS : Blocks.STONE;
			scene.level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		WholeWorldSession session = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_square_many_pickups"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)));
		helper.runAfterDelay(1, () -> {
			for (BlockPos pos : BlockPos.betweenClosed(first, last)) {
				if (pos.getY() < first.getY() + 5) scene.level.destroyBlock(pos.immutable(), true);
				else scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			List<ItemEntity> drops = scene.level.getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(first, last).inflate(2),
					item -> item.getItem().is(Items.OAK_PLANKS));
			helper.assertTrue(drops.size() == 500 && session.usage().journalledBlocks() == 20_000,
					"expected 500 separate drops and 20,000 changes, got " + drops.size() + " and " + session.usage());
			drops.forEach(ItemEntity::setNeverPickUp);
			helper.runAfterDelay(1, () -> {
				for (ItemEntity drop : drops) {
					drop.setNoPickUpDelay();
					take(user, drop);
				}
				count(user.getInventory(), Items.OAK_PLANKS, 500);
				rewind(session, () -> {
					count(user.getInventory(), Items.OAK_PLANKS, 500);
					helper.assertTrue(scene.summary.blocksRestored() == 19_500, "wrong number restored " + scene.summary);
					JojoMod.LOGGER.info("Square rewind of 500 pickups and 20000 cells staged in {} ms",
							scene.summary.stageNanos() / 1_000_000.0);
				});
			});
		});
	}

	private static ItemStack extract(ServerPlayer player) {
		StandPower power = PowerClass.STAND.get(player);
		ItemStack disc = StandDiscItem.withStand(StandPowerTransitions.extract(power, power.getPowerType().getId())
				.previous().orElseThrow());
		StandDiscItem.markPutOut(player, disc);
		return disc;
	}
}
