package rotp.core.gametest;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.Ledger;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WorldCopies;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HistoryDoubles.Box;
import rotp.core.gametest.HistoryDoubles.BoxFault;
import rotp.core.impl.stands._entitybase.StandBlockTossAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.world.LoadedChunks;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandProofGameTests {
	private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM, JojoMod.resLoc("stand_proof"));
	private static final ResourceLocation PART_ID = JojoMod.resLoc("stand_proof_test_part");
	private static final Item ORDINARY = Items.COPPER_INGOT;
	/** What the game writes for an item that never vanishes. */
	private static final int UNLIMITED_AGE = -32768;

	private StandProofGameTests() {}

	@SubscribeEvent
	public static void registerFixture(RegisterEvent event) {
		if (Boolean.getBoolean("neoforge.gameTestServer")) {
			event.register(Registries.ITEM, items -> items.register(PART_ID, new Item(new Item.Properties().stacksTo(1))));
		}
	}

	static Item partItem() {
		return BuiltInRegistries.ITEM.get(PART_ID);
	}

	@GameTest(template = "empty", batch = "stand_proof_material", timeoutTicks = 20)
	public static void taggedMaterialIsIneligibleButOrdinaryMaterialStillWorks(GameTestHelper helper) {
		Runnable restoreTags = bindTestTag(partItem(), Items.COBBLESTONE);
		try {
			var part = part();
			var normal = new ItemStack(ORDINARY);
			helper.assertTrue(part.is(PROOF) && !normal.is(PROOF), "fixture item tag");
			helper.assertTrue(!GoldExperienceCreateLifeformAbility.canGiveLifeTo(part)
					&& GoldExperienceCreateLifeformAbility.canGiveLifeTo(normal), "life creation accepted a protected source");
			helper.assertTrue(!CrazyDRestoreTerrainAbility.consumeNeededItems(List.of(part.copy()), List.of(part), null)
					&& part.getCount() == 1, "terrain restoration consumed protected material");
			helper.assertTrue(CrazyDRestoreTerrainAbility.consumeNeededItems(List.of(normal.copy()), List.of(normal), null)
					&& normal.isEmpty(), "terrain restoration failed on ordinary material");
			helper.assertTrue(!StandBlockTossAbility.canBeTossed(new ItemStack(Items.COBBLESTONE))
					&& StandBlockTossAbility.canBeTossed(new ItemStack(Items.DIRT)), "block toss accepted a protected source");
		}
		finally {
			restoreTags.run();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_proof_pickup", timeoutTicks = 40)
	public static void pickedUpPartStaysInInventoryWithoutRecreatingTheDrop(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		var player = scene.player(1.5, 2, 1.5);
		Item part = partItem();
		var id = player.getUUID();
		Vec3 here = scene.at(2, 2, 2).getCenter();
		ItemEntity partDrop = drop(scene, here, part());
		ItemEntity ordinaryDrop = drop(scene, here, new ItemStack(ORDINARY));
		var mark = scene.open("stand_proof_pickup");
		helper.runAfterDelay(1, () -> {
			partDrop.playerTouch(player);
			ordinaryDrop.playerTouch(player);
			helper.assertTrue(player.getInventory().countItem(part) == 1
					&& player.getInventory().countItem(ORDINARY) == 1, "both fixture drops were picked up");
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			var current = scene.online(id);
			helper.assertTrue(current.getInventory().countItem(part) == 1
					&& scene.level.getEntity(partDrop.getUUID()) == null, "rewind erased or copied a collected protected item");
			helper.assertTrue(current.getInventory().countItem(ORDINARY) == 0
					&& scene.level.getEntity(ordinaryDrop.getUUID()) instanceof ItemEntity, "ordinary pickup still rewinds");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "stand_proof_death_drop", timeoutTicks = 40)
	public static void protectedDeathDropStaysWithoutReturningToRevivedWearer(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		Husk mob = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 2, 2));
		mob.setNoGravity(true);
		mob.setItemSlot(EquipmentSlot.MAINHAND, part());
		mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ORDINARY));
		mob.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
		mob.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
		var mobId = mob.getUUID();
		var mark = scene.open("stand_proof_death_drop");
		helper.runAfterDelay(1, () -> {
			mob.hurt(mob.damageSources().genericKill(), Float.MAX_VALUE);
			ItemEntity partDrop = findDrop(scene, partItem());
			ItemEntity ordinaryDrop = findDrop(scene, ORDINARY);
			var partId = partDrop.getUUID();
			partDrop.setNoGravity(true);
			partDrop.setDeltaMovement(Vec3.ZERO);
			Vec3 deathDropPlace = partDrop.position();
			helper.runAfterDelay(1, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
			helper.runAfterDelay(2, () -> {
				scene.rewound();
				Husk revived = (Husk) scene.level.getEntity(mobId);
				helper.assertTrue(scene.level.getEntity(partId) == partDrop && partDrop.position().equals(deathDropPlace)
						&& revived.getMainHandItem().isEmpty(), "rewind removed or duplicated the protected death drop");
				helper.assertTrue(scene.level.getEntity(ordinaryDrop.getUUID()) == null
						&& revived.getOffhandItem().is(ORDINARY), "ordinary death loot still rewinds");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = "stand_proof_changed_slots", timeoutTicks = 40)
	public static void whatLayWhereAPartLiesNowIsNeitherLostNorDoubled(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		ItemStack shield = new ItemStack(Items.SHIELD);
		ItemStack metal = new ItemStack(ORDINARY, 3);
		var player = scene.player(1.5, 2, 1.5);
		var id = player.getUUID();
		Inventory inventory = player.getInventory();
		inventory.setItem(0, part("in the hand"));
		inventory.setItem(3, box(metal));
		inventory.setItem(Inventory.SLOT_OFFHAND, shield.copy());
		player.getEnderChestInventory().setItem(0, part("put away"));
		Husk mob = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 2, 2));
		mob.setNoGravity(true);
		mob.setItemSlot(EquipmentSlot.MAINHAND, part("in a mob's hand"));
		mob.setItemSlot(EquipmentSlot.OFFHAND, shield.copy());
		var mobId = mob.getUUID();
		BlockPos chestPos = scene.at(3, 2, 3);
		scene.level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
		((Container) scene.level.getBlockEntity(chestPos)).setItem(0, metal.copy());
		var mark = scene.open("stand_proof_changed_slots");
		helper.runAfterDelay(1, () -> {
			player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
					ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
			helper.assertTrue(player.getMainHandItem().is(Items.SHIELD) && player.getOffhandItem().is(PROOF), "the hands were changed");
			mob.setItemSlot(EquipmentSlot.OFFHAND, mob.getMainHandItem());
			mob.setItemSlot(EquipmentSlot.MAINHAND, shield.copy());
			Container chest = (Container) scene.level.getBlockEntity(chestPos);
			inventory.setItem(5, chest.removeItemNoUpdate(0));
			chest.setItem(0, player.getEnderChestInventory().removeItemNoUpdate(0));
			inventory.setItem(3, box(metal, part("in the box")));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			var current = scene.online(id);
			assertHolds(helper, "player", current.getInventory(), Map.of(0, shield, 3, box(metal, part("in the box")),
					Inventory.SLOT_OFFHAND, part("in the hand")));
			assertHolds(helper, "Ender Chest", current.getEnderChestInventory(), Map.of());
			Husk held = (Husk) scene.level.getEntity(mobId);
			assertHolds(helper, "mob", new SimpleContainer(held.getMainHandItem(), held.getOffhandItem()),
					Map.of(0, shield, 1, part("in a mob's hand")));
			assertHolds(helper, "chest", (Container) scene.level.getBlockEntity(chestPos), Map.of(0, part("put away"), 1, metal));
			helper.succeed();
		});
	}

	// A box or bundle goes back like anything else, whatever lies in it: what was put in since the mark is out of it, what was
	// taken out is back. Only the part itself stays: in the box that lay in this bag at the mark, else where it lies now.
	@GameTest(template = "empty", batch = "stand_proof_boxes", timeoutTicks = 40)
	public static void aBoxGoesBackAndOnlyThePartInItStays(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		ItemStack metal = new ItemStack(ORDINARY, 3);
		ItemStack sticks = new ItemStack(Items.STICK, 2);
		ItemStack dirt = new ItemStack(Items.DIRT);
		var player = scene.player(1.5, 2, 1.5);
		var id = player.getUUID();
		Inventory inventory = player.getInventory();
		inventory.setItem(0, box(metal, part("taken out")));
		inventory.setItem(1, bundle(sticks));
		inventory.setItem(2, box(Items.RED_SHULKER_BOX, bundle(part("deep")), metal));
		inventory.setItem(3, box(Items.BLUE_SHULKER_BOX, metal));
		inventory.setItem(4, box(Items.GREEN_SHULKER_BOX, metal));
		BlockPos chestPos = scene.at(3, 2, 3);
		BlockPos placedPos = scene.at(3, 2, 1);
		scene.level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
		((Container) scene.level.getBlockEntity(chestPos)).setItem(0, box(Items.BLACK_SHULKER_BOX, metal));
		var mark = scene.open("stand_proof_boxes");
		helper.runAfterDelay(1, () -> {
			inventory.clearContent();
			((Container) scene.level.getBlockEntity(chestPos)).clearContent();
			inventory.setItem(7, box(dirt));
			inventory.setItem(9, part("taken out"));
			inventory.setItem(1, bundle(part("put in")));
			inventory.setItem(2, box(Items.RED_SHULKER_BOX, dirt));
			inventory.setItem(10, bundle(part("deep")));
			inventory.setItem(11, box(Items.BLACK_SHULKER_BOX, metal, part("carried off")));
			drop(scene, scene.at(1, 2, 3).getCenter(), box(Items.BLUE_SHULKER_BOX, metal, part("dropped")));
			scene.level.setBlockAndUpdate(placedPos, Blocks.GREEN_SHULKER_BOX.defaultBlockState());
			Container placed = (Container) scene.level.getBlockEntity(placedPos);
			placed.setItem(0, metal.copy());
			placed.setItem(5, part("placed"));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			// a part fills a bundle: the sticks that were in it at the mark lie beside it in the bag
			assertHolds(helper, "player", scene.online(id).getInventory(), Map.of(0, box(metal), 1, bundle(part("put in")),
					2, box(Items.RED_SHULKER_BOX, bundle(), metal), 3, box(Items.BLUE_SHULKER_BOX, metal),
					4, box(Items.GREEN_SHULKER_BOX, metal), 5, sticks, 9, part("taken out"), 10, part("deep"),
					11, part("carried off")));
			assertHolds(helper, "chest", (Container) scene.level.getBlockEntity(chestPos),
					Map.of(0, box(Items.BLACK_SHULKER_BOX, metal)));
			assertLies(scene, scene.at(1, 2, 3).getCenter(), part("dropped"));
			assertLies(scene, placedPos.getCenter(), part("placed"));
			helper.assertTrue(scene.level.getBlockState(placedPos).isAir() && scene.itemsAround() == 2,
					"the box that was placed did not go, or there is more on the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// Where no slot is left nothing is lost: what the mark has in the place of a part lies down where its holder is.
	@GameTest(template = "empty", batch = "stand_proof_full", timeoutTicks = 40)
	public static void whatHasNoPlaceLiesWhereItsHolderIs(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		ItemStack shield = new ItemStack(Items.SHIELD);
		ItemStack helmet = new ItemStack(Items.IRON_HELMET);
		var player = scene.player(0.5, 2, 0.5);
		var id = player.getUUID();
		Map<Integer, ItemStack> bag = fullBag();
		Map<Integer, ItemStack> chest = IntStream.range(0, player.getEnderChestInventory().getContainerSize()).boxed()
				.collect(Collectors.toMap(slot -> slot, slot -> new ItemStack(Items.STICK, slot + 1)));
		bag.forEach((slot, stack) -> player.getInventory().setItem(slot, stack.copy()));
		chest.forEach((slot, stack) -> player.getEnderChestInventory().setItem(slot, stack.copy()));
		Husk mob = husk(scene.level, scene.at(3, 2, 0));
		mob.setItemSlot(EquipmentSlot.MAINHAND, sword.copy());
		mob.setItemSlot(EquipmentSlot.OFFHAND, shield.copy());
		mob.setItemSlot(EquipmentSlot.HEAD, helmet.copy());
		ItemFrame frame = new ItemFrame(scene.level, scene.at(3, 2, 3), Direction.UP);
		frame.setItem(new ItemStack(Items.CLOCK), false);
		scene.level.addFreshEntity(frame);
		var mark = scene.open("stand_proof_full");
		helper.runAfterDelay(1, () -> {
			player.getInventory().setItem(4, part("in the bag"));
			player.getEnderChestInventory().setItem(6, part("put away"));
			// as a mob does that picks something up
			mob.setItemSlot(EquipmentSlot.MAINHAND, part("in a mob's hand"));
			mob.setGuaranteedDrop(EquipmentSlot.MAINHAND);
			mob.setPersistenceRequired();
			mob.setItemSlot(EquipmentSlot.HEAD, part("on its head"));
			frame.setItem(part("in the frame"), false);
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			var current = scene.online(id);
			ItemStack fromBag = bag.put(4, part("in the bag"));
			ItemStack fromChest = chest.put(6, part("put away"));
			assertHolds(helper, "player", current.getInventory(), bag);
			assertHolds(helper, "Ender Chest", current.getEnderChestInventory(), chest);
			assertLies(scene, current.position(), fromBag, fromChest);
			Husk held = (Husk) scene.level.getEntity(mob.getUUID());
			var worn = Stream.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
					EquipmentSlot.LEGS, EquipmentSlot.FEET).map(held::getItemBySlot).toArray(ItemStack[]::new);
			assertHolds(helper, "mob", new SimpleContainer(worn),
					Map.of(0, part("in a mob's hand"), 1, shield, 2, part("on its head")));
			assertLies(scene, held.position(), sword, helmet);
			float chance = held.saveWithoutId(new CompoundTag()).getList("HandDropChances", Tag.TAG_FLOAT).getFloat(0);
			helper.assertTrue(held.isPersistenceRequired() && chance == 2.0F, "the mob may vanish with the part, or keep it "
					+ "when it dies: " + held.isPersistenceRequired() + ", " + chance);
			ItemFrame hung = (ItemFrame) scene.level.getEntity(frame.getUUID());
			assertHolds(helper, "frame", new SimpleContainer(hung.getItem()), Map.of(0, part("in the frame")));
			assertLies(scene, hung.position(), new ItemStack(Items.CLOCK));
			helper.assertTrue(scene.itemsAround() == 5, "there is more on the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// A menu that closes lets fall what is on the cursor of somebody dead, and of somebody with a full bag. A part lies there.
	@GameTest(template = "empty", batch = "stand_proof_cursor", timeoutTicks = 40)
	public static void aPartOnTheCursorThatFindsNoPlaceLiesWhereItsHolderIs(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		var dead = scene.player(0.5, 2, 0.5);
		var full = scene.player(3.5, 2, 3.5);
		Map<Integer, ItemStack> bag = fullBag();
		bag.forEach((slot, stack) -> full.getInventory().setItem(slot, stack.copy()));
		var mark = scene.open("stand_proof_cursor");
		helper.runAfterDelay(1, () -> {
			dead.containerMenu.setCarried(part("a dead one's"));
			full.containerMenu.setCarried(part("beside a full bag"));
			dead.hurt(dead.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertTrue(!dead.isAlive() && scene.itemsAround() == 0, "Fixture: a dead player holds the part on the cursor");
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			var revived = scene.online(dead.getUUID());
			var current = scene.online(full.getUUID());
			helper.assertTrue(revived.isAlive() && revived.containerMenu.getCarried().isEmpty()
					&& current.containerMenu.getCarried().isEmpty(), "the dead one is not back, or a part is on a cursor too");
			assertHolds(helper, "revived player", revived.getInventory(), Map.of());
			assertHolds(helper, "player with a full bag", current.getInventory(), bag);
			assertLies(scene, revived.position(), part("a dead one's"));
			assertLies(scene, current.position(), part("beside a full bag"));
			helper.succeed();
		});
	}

	// For an add-on with a history of its own: whoever is taken out lets nothing fall, and their part is handed to the add-on.
	@GameTest(template = "empty", batch = "stand_proof_taken_out", timeoutTicks = 20)
	public static void whatIsTakenOutHandsItsPartsOver(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		Vec3 place = scene.at(2, 2, 2).getBottomCenter();
		MinecartChest cart = new MinecartChest(scene.level, place.x, place.y, place.z);
		cart.setItem(0, new ItemStack(Items.DIAMOND, 3));
		cart.setItem(1, part("in the cart"));
		cart.setItem(2, box(new ItemStack(ORDINARY, 3), part("in a box")));
		scene.level.addFreshEntity(cart);
		List<ItemStack> parts = WorldCopies.takeOut(cart);
		helper.assertTrue(cart.isRemoved() && scene.itemsAround() == 0, "something fell out of the cart: " + scene.itemsAround());
		helper.assertTrue(WorldCopies.takeOut(cart).isEmpty(), "a cart that is gone hands its parts over a second time");
		WorldCopies.lay(scene.level, place, parts);
		assertLies(scene, place, part("in the cart"), part("in a box"));
		helper.succeed();
	}

	// Where somebody has built since, the block of the mark is back with all that it held, whatever is in the one that goes.
	// Only the part lies there.
	@GameTest(template = "empty", batch = "stand_proof_in_its_place", timeoutTicks = 40)
	public static void whatStoodThereIsBackAndOnlyThePartLiesThere(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		ItemStack diamonds = new ItemStack(Items.DIAMOND, 10);
		var player = scene.player(1.5, 2, 1.5);
		Inventory inventory = player.getInventory();
		BlockPos chest = scene.at(3, 2, 0);
		BlockPos mined = scene.at(0, 2, 3);
		BlockPos dropper = scene.at(3, 2, 3);
		container(scene, chest, Blocks.CHEST).setItem(0, diamonds.copy());
		container(scene, dropper, Blocks.DROPPER).setItem(0, diamonds.copy());
		scene.level.setBlockAndUpdate(mined, Blocks.DIAMOND_BLOCK.defaultBlockState());
		var mark = scene.open("stand_proof_in_its_place");
		helper.runAfterDelay(1, () -> {
			inventory.setItem(0, ((Container) scene.level.getBlockEntity(chest)).removeItemNoUpdate(0));
			inventory.setItem(1, ((Container) scene.level.getBlockEntity(dropper)).removeItemNoUpdate(0));
			container(scene, chest, Blocks.BARREL).setItem(0, part("for the chest"));
			Container forTheOre = container(scene, mined, Blocks.BARREL);
			forTheOre.setItem(0, part("for the diamonds"));
			forTheOre.setItem(1, new ItemStack(Items.DIAMOND_BLOCK));
			// in data of its own this one does not say where the part lies
			scene.level.setBlockAndUpdate(dropper, HistoryDoubles.box(BoxFault.NONE));
			((Box) scene.level.getBlockEntity(dropper)).items.setStackInSlot(1, part("for the dropper"));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			assertHolds(helper, "player", scene.online(player.getUUID()).getInventory(), Map.of());
			assertHolds(helper, "chest", (Container) scene.level.getBlockEntity(chest), Map.of(0, diamonds));
			assertHolds(helper, "dropper", (Container) scene.level.getBlockEntity(dropper), Map.of(0, diamonds));
			assertLies(scene, chest.getCenter(), part("for the chest"));
			assertLies(scene, mined.getCenter(), part("for the diamonds"));
			assertLies(scene, dropper.getCenter(), part("for the dropper"));
			helper.assertTrue(scene.level.getBlockState(mined).is(Blocks.DIAMOND_BLOCK) && scene.itemsAround() == 3,
					"the mined block is not back, or there is more on the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// What came since the mark goes and doubles nothing that was put into it. Only the part lies there.
	@GameTest(template = "empty", batch = "stand_proof_made_since", timeoutTicks = 40)
	public static void whatCameSinceGoesAndOnlyThePartLiesThere(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		var player = scene.player(1.5, 2, 1.5);
		Inventory inventory = player.getInventory();
		Map<Integer, ItemStack> bag = Map.of(0, new ItemStack(Items.DIAMOND, 64), 1, new ItemStack(Items.DIAMOND, 64),
				2, new ItemStack(Items.DIAMOND, 64));
		bag.forEach((slot, stack) -> inventory.setItem(slot, stack.copy()));
		BlockPos chest = scene.at(3, 2, 0);
		MinecartChest cart = new MinecartChest(scene.level, scene.at(0, 2, 3).getX() + 0.5, scene.at(0, 2, 3).getY(),
				scene.at(0, 2, 3).getZ() + 0.5);
		Husk[] mob = new Husk[1];
		var mark = scene.open("stand_proof_made_since");
		helper.runAfterDelay(1, () -> {
			Container placed = container(scene, chest, Blocks.CHEST);
			placed.setItem(0, inventory.removeItemNoUpdate(0));
			placed.setItem(1, part("in a chest"));
			cart.setItem(0, inventory.removeItemNoUpdate(1));
			cart.setItem(1, part("in a cart"));
			scene.level.addFreshEntity(cart);
			mob[0] = husk(scene.level, scene.at(3, 2, 3));
			mob[0].setItemSlot(EquipmentSlot.MAINHAND, part("in a hand"));
			mob[0].setItemSlot(EquipmentSlot.OFFHAND, inventory.removeItemNoUpdate(2));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			assertHolds(helper, "player", scene.online(player.getUUID()).getInventory(), bag);
			helper.assertTrue(scene.level.getBlockState(chest).isAir() && scene.level.getEntity(cart.getUUID()) == null
					&& scene.level.getEntity(mob[0].getUUID()) == null, "what came since the mark is still there");
			assertLies(scene, chest.getCenter(), part("in a chest"));
			assertLies(scene, scene.at(0, 2, 3).getCenter(), part("in a cart"));
			assertLies(scene, scene.at(3, 2, 3).getCenter(), part("in a hand"));
			helper.assertTrue(scene.itemsAround() == 3, "there is more on the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// What the mark has where a part lies now goes where the block itself takes it, and lies beside it if it takes none: a
	// box of another mod has more places than its data names, ore is no fuel, and a jukebox or a pot has one place only.
	@GameTest(template = "empty", batch = "stand_proof_displaced", timeoutTicks = 40)
	public static void whatAPartHasDisplacedFindsAPlaceOrLiesThere(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		HistoryDoubles.writesLikeTheGame = true;
		scene.afterTest(() -> HistoryDoubles.writesLikeTheGame = false);
		scene.floor(2);
		ItemStack diamonds = new ItemStack(Items.DIAMOND, 64);
		ItemStack ore = new ItemStack(Items.RAW_IRON, 10);
		ItemStack iron = new ItemStack(Items.IRON_INGOT, 3);
		ItemStack disc = new ItemStack(Items.MUSIC_DISC_CAT);
		ItemStack metal = new ItemStack(ORDINARY, 3);
		Map<Integer, ItemStack> sticks = IntStream.range(0, 27).boxed()
				.collect(Collectors.toMap(slot -> slot, slot -> new ItemStack(Items.STICK, 64)));
		BlockPos foreign = scene.at(0, 2, 0);
		BlockPos full = scene.at(4, 2, 0);
		BlockPos furnace = scene.at(0, 2, 4);
		BlockPos jukebox = scene.at(4, 2, 4);
		BlockPos pot = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(foreign, HistoryDoubles.box(BoxFault.NONE));
		((Box) scene.level.getBlockEntity(foreign)).items.setStackInSlot(0, diamonds.copy());
		Container chest = container(scene, full, Blocks.CHEST);
		sticks.forEach((slot, stack) -> chest.setItem(slot, stack.copy()));
		Container smelts = container(scene, furnace, Blocks.FURNACE);
		smelts.setItem(0, ore.copy());
		smelts.setItem(2, iron.copy());
		container(scene, jukebox, Blocks.JUKEBOX).setItem(0, disc.copy());
		container(scene, pot, Blocks.DECORATED_POT).setItem(0, metal.copy());
		var mark = scene.open("stand_proof_displaced");
		helper.runAfterDelay(1, () -> {
			((Box) scene.level.getBlockEntity(foreign)).items.setStackInSlot(0, part("in another mod's"));
			chest.setItem(4, part("in the chest"));
			smelts.setItem(0, part("in the furnace"));
			((Container) scene.level.getBlockEntity(jukebox)).setItem(0, part("in the jukebox"));
			((Container) scene.level.getBlockEntity(pot)).setItem(0, part("in the pot"));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			var items = ((Box) scene.level.getBlockEntity(foreign)).items;
			assertHolds(helper, "another mod's box", new SimpleContainer(IntStream.range(0, items.getSlots())
					.mapToObj(items::getStackInSlot).toArray(ItemStack[]::new)), Map.of(0, part("in another mod's"), 1, diamonds));
			assertLies(scene, foreign.getCenter());
			ItemStack stick = sticks.put(4, part("in the chest"));
			assertHolds(helper, "chest", (Container) scene.level.getBlockEntity(full), sticks);
			assertLies(scene, full.getCenter(), stick);
			assertHolds(helper, "furnace", (Container) scene.level.getBlockEntity(furnace),
					Map.of(0, part("in the furnace"), 2, iron));
			assertLies(scene, furnace.getCenter(), ore);
			assertHolds(helper, "jukebox", (Container) scene.level.getBlockEntity(jukebox), Map.of(0, part("in the jukebox")));
			assertLies(scene, jukebox.getCenter(), disc);
			assertHolds(helper, "pot", (Container) scene.level.getBlockEntity(pot), Map.of(0, part("in the pot")));
			assertLies(scene, pot.getCenter(), metal);
			helper.succeed();
		});
	}

	// A box that got a part is the one that holds the same besides it, also if another like it lies in its place now.
	@GameTest(template = "empty", batch = "stand_proof_moved_boxes", timeoutTicks = 40)
	public static void aBoxThatGotAPartAndWasMovedIsThereOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		ItemStack metal = new ItemStack(ORDINARY, 3);
		ItemStack sticks = new ItemStack(Items.STICK, 2);
		ItemStack dirt = new ItemStack(Items.DIRT);
		var player = scene.player(1.5, 2, 1.5);
		Inventory inventory = player.getInventory();
		inventory.setItem(0, box(metal));
		inventory.setItem(1, box(dirt));
		inventory.setItem(2, box(Items.RED_SHULKER_BOX, sticks));
		var mark = scene.open("stand_proof_moved_boxes");
		helper.runAfterDelay(1, () -> {
			inventory.setItem(0, box(dirt));
			inventory.setItem(1, box(metal, part("in one of two")));
			inventory.setItem(2, ItemStack.EMPTY);
			inventory.setItem(8, box(Items.RED_SHULKER_BOX, sticks, part("carried on")));
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			assertHolds(helper, "player", scene.online(player.getUUID()).getInventory(), Map.of(
					0, box(metal, part("in one of two")), 1, box(dirt), 2, box(Items.RED_SHULKER_BOX, sticks, part("carried on"))));
			helper.assertTrue(scene.itemsAround() == 0, "something lies on the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// Whoever is out of sight at the rewind keeps a part like anybody else: a creature has it as soon as its chunk is loaded
	// again, and a player with a full bag gets all that is theirs at their login, for a file has no ground to lay it on.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", batch = "stand_proof_out_of_sight", timeoutTicks = 600)
	public static void whoeverIsOutOfSightKeepsTheirPart(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem()));
		scene.floor(2);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 35));
		tickets.holdChunk(chunk);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk));
		ItemStack metal = new ItemStack(ORDINARY, 3);
		Husk mob = husk(scene.level, chunk.getBlockAt(8, scene.at(0, 2, 0).getY(), 8));
		// the game would take it away at once, so far from the player
		mob.setPersistenceRequired();
		mob.setItemSlot(EquipmentSlot.MAINHAND, metal.copy());
		var player = scene.player(1.5, 2, 1.5);
		Map<Integer, ItemStack> bag = fullBag();
		bag.forEach((slot, stack) -> player.getInventory().setItem(slot, stack.copy()));
		var mark = scene.open("stand_proof_out_of_sight");
		helper.runAfterDelay(1, () -> {
			mob.setItemSlot(EquipmentSlot.MAINHAND, part("in a mob's hand"));
			player.getInventory().setItem(4, part("in the bag"));
			scene.server.getPlayerList().remove(player);
			tickets.release();
			scene.when(() -> LoadedChunks.find(scene.level, chunk.toLong()) == null
					&& mob.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK, 300,
					"the far chunk and the husk in it unload", () -> {
						scene.rewind(mark, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> {
							scene.rewound();
							PendingWork.worldSaved(scene.server);
							scene.login(player.getGameProfile());
							tickets.holdChunk(chunk);
							// a player is put back at the end of the tick they come in
							helper.runAfterDelay(1, () -> {
								helper.assertTrue(scene.level.getEntity(mob.getUUID()) instanceof Husk back && back != mob,
										"the husk of the mark is not there");
								Husk back = (Husk) scene.level.getEntity(mob.getUUID());
								var hands = new SimpleContainer(back.getMainHandItem(), back.getOffhandItem());
								assertHolds(helper, "mob", hands, Map.of(0, part("in a mob's hand"), 1, metal));
								assertLies(scene, back.position());
								var current = scene.online(player.getUUID());
								ItemStack fromBag = bag.put(4, part("in the bag"));
								assertHolds(helper, "player", current.getInventory(), bag);
								assertLies(scene, current.position(), fromBag);
								helper.succeed();
							});
						});
					});
		});
	}

	@GameTest(template = "empty", batch = "stand_proof_fate_loot", timeoutTicks = 40)
	public static void fatedDeathDoesNotRollAnotherProtectedDrop(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(bindTestTag(partItem(), Items.CHICKEN));
		ItemEntity originalLoot = drop(scene, scene.at(4, 2, 2).getCenter(), new ItemStack(Items.CHICKEN));
		var chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, new BlockPos(2, 2, 2));
		var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 2));
		pig.setItemSlot(EquipmentSlot.OFFHAND, part());
		pig.setDropChance(EquipmentSlot.OFFHAND, 0);
		var ledger = Ledger.builder(JojoMod.resLoc("gametest_stand_proof_fate"))
				.death(chicken.getUUID(), 2, null)
				.death(pig.getUUID(), 2, null)
				.build();
		var replay = FateLedger.apply(scene.server, ledger, ApplyRequest.plain()).orElseThrow();
		scene.afterTest(() -> replay.end(JojoMod.resLoc("stand_proof_test_done")));
		helper.runAfterDelay(5, () -> {
			AABB area = new AABB(scene.at(2, 2, 2)).inflate(5);
			var chickenDrops = scene.level.getEntitiesOfClass(ItemEntity.class, area, drop -> drop.getItem().is(Items.CHICKEN));
			helper.assertTrue(chickenDrops.size() == 1 && chickenDrops.getFirst() == originalLoot,
					"fated death rolled another protected loot stack");
			helper.assertTrue(!chicken.isAlive() && !pig.isAlive() && findDrop(scene, Items.PORKCHOP).isAlive(),
					"ordinary fated death and loot still occur");
			helper.assertTrue(pig.getOffhandItem().isEmpty() && findDrop(scene, partItem()).isAlive(),
					"fated death kept protected equipment from falling normally");
			helper.succeed();
		});
	}

	private static ItemEntity findDrop(WorldHistoryScene scene, Item item) {
		return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.at(2, 2, 2)).inflate(4),
				entity -> entity.getItem().is(item)).getFirst();
	}

	private static ItemEntity drop(WorldHistoryScene scene, Vec3 position, ItemStack stack) {
		ItemEntity item = new ItemEntity(scene.level, position.x, position.y, position.z, stack, 0, 0, 0);
		item.setNoGravity(true);
		scene.level.addFreshEntity(item);
		return item;
	}

	private static ItemStack part() {
		return new ItemStack(partItem());
	}

	static ItemStack part(String name) {
		ItemStack part = part();
		part.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return part;
	}

	static ItemStack box(ItemStack... contents) {
		return box(Items.SHULKER_BOX, contents);
	}

	private static ItemStack box(Item kind, ItemStack... contents) {
		ItemStack box = new ItemStack(kind);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
		return box;
	}

	private static ItemStack bundle(ItemStack... contents) {
		ItemStack bundle = new ItemStack(Items.BUNDLE);
		bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(Stream.of(contents).map(ItemStack::copy).toList()));
		return bundle;
	}

	/** Puts a block there, and gives what it holds. */
	private static Container container(WorldHistoryScene scene, BlockPos pos, Block block) {
		scene.level.setBlockAndUpdate(pos, block.defaultBlockState());
		return (Container) scene.level.getBlockEntity(pos);
	}

	/** Another stack in every slot, and the off hand is not free either. */
	private static Map<Integer, ItemStack> fullBag() {
		Map<Integer, ItemStack> bag = IntStream.range(0, Inventory.INVENTORY_SIZE).boxed()
				.collect(Collectors.toMap(slot -> slot, slot -> new ItemStack(ORDINARY, slot + 1)));
		bag.put(Inventory.SLOT_OFFHAND, new ItemStack(Items.SHIELD));
		return bag;
	}

	/** Unlike one of the test helper's it may vanish, as one that has never picked anything up. */
	static Husk husk(ServerLevel level, BlockPos pos) {
		Husk husk = EntityType.HUSK.create(level);
		husk.setNoAi(true);
		husk.setNoGravity(true);
		husk.setPos(pos.getBottomCenter());
		level.addFreshEntity(husk);
		return husk;
	}

	/** Looks at every slot: what is in none of these is not to be there at all. */
	static void assertHolds(GameTestHelper helper, String whose, Container container, Map<Integer, ItemStack> expected) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack found = container.getItem(slot);
			ItemStack wanted = expected.getOrDefault(slot, ItemStack.EMPTY);
			helper.assertTrue(ItemStack.matches(found, wanted),
					whose + ", slot " + slot + ": " + found + " " + found.getComponentsPatch() + " instead of " + wanted);
		}
	}

	/** Looks at all that lies within a block of the place, and no more is to lie there. A part has to lie there for good. */
	static void assertLies(WorldHistoryScene scene, Vec3 at, ItemStack... expected) {
		List<ItemEntity> lying = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(1));
		lying.forEach(item -> scene.helper.assertTrue(!item.getItem().is(PROOF) || item.getAge() == UNLIMITED_AGE,
				"a part would vanish: " + told(item.getItem()) + ", age " + item.getAge()));
		List<String> found = lying.stream().map(item -> told(item.getItem())).sorted().toList();
		List<String> wanted = Stream.of(expected).map(StandProofGameTests::told).sorted().toList();
		scene.helper.assertTrue(found.equals(wanted), "on the ground at " + at + " lies " + found + " instead of " + wanted);
	}

	private static String told(ItemStack stack) {
		return stack + " " + stack.getComponentsPatch();
	}

	/** Makes these the items that are proof against Stands. @return puts the tag back */
	static Runnable bindTestTag(Item... items) {
		Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
		BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
		Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
		modified.put(PROOF, java.util.Arrays.stream(items).<Holder<Item>>map(Item::builtInRegistryHolder).toList());
		BuiltInRegistries.ITEM.bindTags(modified);
		return () -> BuiltInRegistries.ITEM.bindTags(original);
	}
}
