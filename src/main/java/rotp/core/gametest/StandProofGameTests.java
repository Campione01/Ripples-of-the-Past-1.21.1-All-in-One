package rotp.core.gametest;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandBlockTossAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandProofGameTests {
	private static final TagKey<Item> PROOF = TagKey.create(Registries.ITEM, JojoMod.resLoc("stand_proof"));
	private static final ResourceLocation PART_ID = JojoMod.resLoc("stand_proof_test_part");
	private static final Item ORDINARY = Items.COPPER_INGOT;

	private StandProofGameTests() {}

	@SubscribeEvent
	public static void registerFixture(RegisterEvent event) {
		if (Boolean.getBoolean("neoforge.gameTestServer")) {
			event.register(Registries.ITEM, items -> items.register(PART_ID, new Item(new Item.Properties().stacksTo(1))));
		}
	}

	private static Item partItem() {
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
