package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandItemSwapEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_externalcontainer._stand.input.ClStandItemInputPacket;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput.Action;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHeldItemLockGameTests {
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "lock");
	private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
	private static final InteractionHand OFF = InteractionHand.OFF_HAND;
	private static final String BATCH = "stand_held_item_locks";

	private StandHeldItemLockGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLockedHandCannotBeTakenThroughTheHandsMenu(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack diamond = scene.lockMainHand(new ItemStack(Items.DIAMOND));
			PlayerExternalContainers containers = PlayerExternalContainers.get(scene.user);
			int menuId = containers.openMenu(StandHandsContainerMenu.createServerSide(scene.stand), null).orElseThrow();
			try {
				StandHandsContainerMenu menu = (StandHandsContainerMenu) containers.getContainer(menuId);
				helper.assertTrue(!menu.getMainHandSlot().mayPickup(scene.user)
						&& !menu.getMainHandSlot().mayPlace(new ItemStack(Items.APPLE)), "Locked slot accepted a click");
				for (ClickType click : List.of(ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.THROW, ClickType.SWAP)) {
					menu.clicked(0, click == ClickType.SWAP ? Inventory.SLOT_OFFHAND : 0, click, scene.user);
					scene.assertMenuKeptDiamond(menu, diamond, click.name());
				}
				menu.clicked(1, Inventory.SLOT_OFFHAND, ClickType.SWAP, scene.user);
				helper.assertTrue(scene.stand.getOffhandItem().isEmpty(), "Swapping from the free hand copied the locked item");
				scene.assertMenuKeptDiamond(menu, diamond, "off hand swap");
				helper.assertTrue(menu.quickMoveStack(scene.user, 0).isEmpty(), "Direct quick move took the locked item");
				scene.assertMenuKeptDiamond(menu, diamond, "direct quick move");
				int slot = InventoryMenu.INV_SLOT_START;
				menu.handleCtrlClickAKAStandQuickMove(scene.user.inventoryMenu, slot, 0, scene.user);
				scene.assertMenuKeptDiamond(menu, diamond, "control-click take");

				ItemStack moreDiamonds = new ItemStack(Items.DIAMOND, 2);
				scene.user.inventoryMenu.getSlot(slot).setByPlayer(moreDiamonds);
				menu.handleCtrlClickAKAStandQuickMove(scene.user.inventoryMenu, slot, 0, scene.user);
				helper.assertTrue(scene.stand.getMainHandItem() == diamond && diamond.getCount() == 1
						&& scene.stand.getOffhandItem().is(Items.DIAMOND) && scene.stand.getOffhandItem().getCount() == 2,
						"Control-click give merged into the locked hand instead of giving to the free hand");

				ItemStack apple = new ItemStack(Items.APPLE);
				scene.user.inventoryMenu.getSlot(slot).setByPlayer(apple);
				for (int button : new int[] {0, 1}) {
					menu.handleCtrlClickAKAStandQuickMove(scene.user.inventoryMenu, slot, button, scene.user);
					helper.assertTrue(scene.stand.getMainHandItem() == diamond && diamond.getCount() == 1
							&& scene.user.inventoryMenu.getSlot(slot).getItem() == apple && apple.getCount() == 1,
							"Failed control-click give changed the locked item or the user's apple");
				}
			}
			finally {
				containers.closeMenu(menuId);
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLockedHandIgnoresTheStandItemKeys(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack diamond = scene.lockMainHand(new ItemStack(Items.DIAMOND));
			ItemStack emeralds = new ItemStack(Items.EMERALD, 3);
			scene.stand.setItemInHand(OFF, emeralds);
			try {
				StandItemInput.handlePacket(Action.DROP, scene.stand, scene.user);
				List<ItemEntity> drops = scene.nearbyItems();
				helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.EMERALD)
						&& drops.getFirst().getItem().getCount() == 1 && emeralds.getCount() == 2,
						"Drop did not toss one emerald from the unlocked off hand");
				StandItemInput.handlePacket(Action.SWAP_HANDS, scene.stand, scene.user);
				helper.assertTrue(scene.stand.getMainHandItem() == diamond && scene.stand.getOffhandItem() == emeralds,
						"Swap hands moved an item while one hand was locked");
				ItemStack apple = new ItemStack(Items.APPLE);
				scene.user.setItemInHand(MAIN, apple);
				StandItemInput.handlePacket(Action.SWAP_USER_AND_STAND, scene.stand, scene.user);
				helper.assertTrue(scene.stand.getMainHandItem() == diamond && diamond.getCount() == 1
						&& scene.stand.getOffhandItem() == emeralds && emeralds.getCount() == 2
						&& scene.user.getMainHandItem() == apple && apple.getCount() == 1
						&& scene.user.getOffhandItem().isEmpty(), "Swap with user changed a hand while one was locked");
				StandItemInput.handlePacket(Action.DROP_FULL_STACK, scene.stand, scene.user);
				drops = scene.nearbyItems();
				helper.assertTrue(drops.size() == 2 && drops.stream().allMatch(drop -> drop.getItem().is(Items.EMERALD))
						&& drops.stream().mapToInt(drop -> drop.getItem().getCount()).sum() == 3
						&& scene.stand.getOffhandItem().isEmpty() && scene.stand.getMainHandItem() == diamond,
						"Drop full stack did not toss the remaining emeralds from the unlocked off hand");
			}
			finally {
				scene.nearbyItems().stream().filter(drop -> drop.getItem().is(Items.EMERALD)).forEach(ItemEntity::discard);
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aListenerAnswersTheSwapKeyBeforeTheLockRefuses(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack diamond = scene.lockMainHand(new ItemStack(Items.DIAMOND));
			ItemStack apple = new ItemStack(Items.APPLE);
			scene.user.setItemInHand(MAIN, apple);
			List<StandItemSwapEvent> asked = scene.pressSwapKeyWithAListener();
			helper.assertTrue(asked.size() == 1 && asked.getFirst().getStand() == scene.stand,
					"One press asked the listener " + asked.size() + " times, or about another Stand");
			helper.assertTrue(scene.stand.getMainHandItem() == diamond && scene.stand.getOffhandItem().isEmpty()
					&& scene.user.getMainHandItem() == apple && scene.told.isEmpty(),
					"The core moved an item or refused after a listener had answered: " + scene.told);
			scene.pressSwapKey();
			helper.assertTrue(scene.told.size() == 1 && scene.stand.getMainHandItem() == diamond
					&& scene.user.getMainHandItem() == apple, "With no answer the locked hand did not refuse in one line: " + scene.told);
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aListenerThatAnswersTheSwapKeyKeepsTheItemWithTheUser(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack apple = new ItemStack(Items.APPLE);
			scene.user.setItemInHand(MAIN, apple);
			scene.pressSwapKeyWithAListener();
			helper.assertTrue(scene.user.getMainHandItem() == apple && apple.getCount() == 1
					&& scene.stand.getMainHandItem().isEmpty() && scene.stand.getOffhandItem().isEmpty(),
					"The user's item went to the Stand though a listener had answered");
			scene.pressSwapKey();
			helper.assertTrue(scene.user.getMainHandItem().isEmpty() && scene.stand.getMainHandItem().is(Items.APPLE)
					&& scene.told.isEmpty(), "With no answer the key did not give the item to the Stand: " + scene.told);
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLockedHandIsNotDroppedWhenTheStandIsRemoved(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack diamond = scene.lockMainHand(new ItemStack(Items.DIAMOND));
			helper.assertTrue(scene.stand.tossItem(EquipmentSlot.MAINHAND, 0, 0, 1) == null, "Direct toss took the diamond");
			scene.stand.dropItem(EquipmentSlot.MAINHAND);
			helper.assertTrue(scene.stand.getMainHandItem() == diamond, "Direct drop took the diamond");
			scene.type.forceUnsummon(scene.user, scene.power);
			helper.assertTrue(scene.stand.isRemoved() && scene.stand.getMainHandItem().isEmpty()
					&& scene.nearbyItems().stream().noneMatch(drop -> drop.getItem().is(Items.DIAMOND)),
					"Forced unsummon left a diamond in the Stand or dropped it into the world");
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
	public static void aLockedHandTakesNoPickedUpItems(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		try {
			ItemStack cobble = scene.lockMainHand(new ItemStack(Items.COBBLESTONE));
			scene.stand.setManuallyControlled(true);
			ItemEntity item = new ItemEntity(helper.getLevel(), scene.stand.getX(), scene.stand.getY(),
					scene.stand.getZ(), new ItemStack(Items.COBBLESTONE, 5), 0, 0, 0);
			item.setNoGravity(true);
			item.setTarget(scene.stand.getUUID());
			helper.assertTrue(helper.getLevel().addFreshEntity(item), "Could not spawn the cobblestone pickup");
			helper.runAfterDelay(60, () -> {
				try {
					helper.assertTrue(scene.stand.getMainHandItem() == cobble && cobble.getCount() == 1,
							"Stand pickup merged into the locked hand");
					helper.assertTrue(scene.stand.getOffhandItem().is(Items.COBBLESTONE)
							&& scene.stand.getOffhandItem().getCount() == 5 && item.isRemoved(),
							"Stand pickup did not move the cobblestone into the free off hand");
				}
				finally {
					item.discard();
					scene.close();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error failure) {
			scene.close();
			throw failure;
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void onlyTheOwnerChangesALockedHand(GameTestHelper helper) {
		withStand(helper, scene -> {
			ItemStack diamond = scene.lockMainHand(new ItemStack(Items.DIAMOND));
			ItemStack apple = new ItemStack(Items.APPLE);
			ResourceLocation other = ResourceLocation.fromNamespaceAndPath("rotp_test", "other_lock");
			helper.assertTrue(StandHeldItemLocks.lock(scene.stand, MAIN, OWNER)
					&& !StandHeldItemLocks.lock(scene.stand, MAIN, other)
					&& OWNER.equals(StandHeldItemLocks.owner(scene.stand, MAIN)), "Hand lock ownership changed");
			scene.stand.setItemInHand(MAIN, apple);
			scene.stand.handsPseudoInventory.setItem(0, apple);
			helper.assertTrue(scene.stand.handsPseudoInventory.removeItem(0, 1).isEmpty()
					&& scene.stand.handsPseudoInventory.removeItemNoUpdate(0).isEmpty()
					&& scene.stand.getMainHandItem() == diamond, "A direct equipment or inventory write changed the lock");
			helper.assertTrue(!StandHeldItemLocks.unlock(scene.stand, MAIN, other)
					&& !StandHeldItemLocks.set(scene.stand, MAIN, other, apple)
					&& scene.stand.getMainHandItem() == diamond, "Another owner changed the locked hand");
			helper.assertTrue(StandHeldItemLocks.set(scene.stand, MAIN, OWNER, apple)
					&& scene.stand.getMainHandItem() == apple, "The owner could not change the locked hand");
			helper.assertTrue(StandHeldItemLocks.unlock(scene.stand, MAIN, OWNER), "The owner could not unlock the hand");
			scene.stand.setItemInHand(MAIN, diamond);
			helper.assertTrue(scene.stand.getMainHandItem() == diamond, "An unlocked hand still rejected equipment writes");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theLockIsSyncedToTheClientFlags(GameTestHelper helper) {
		withStand(helper, scene -> {
			StandEntity receiver = (StandEntity) scene.stand.getType().create(helper.getLevel());
			helper.assertTrue(receiver != null, "Could not create an entity to receive the synced flags");
			try {
				StandHandsContainerMenu menu = new StandHandsContainerMenu(0, scene.user.getInventory(), receiver);
				helper.assertTrue(StandHeldItemLocks.lock(scene.stand, MAIN, OWNER), "Could not lock the main hand");
				receiver.getEntityData().assignValues(scene.stand.getEntityData().packDirty());
				helper.assertTrue(StandHeldItemLocks.isLocked(receiver, MAIN) && !StandHeldItemLocks.isLocked(receiver, OFF)
						&& StandHeldItemLocks.owner(receiver, MAIN) == null, "Main hand lock flag did not sync independently of its owner");
				helper.assertTrue(!menu.getMainHandSlot().mayPickup(scene.user) && menu.getOffHandSlot().mayPickup(scene.user),
						"The receiver's hands menu did not refuse pickup only from the synced main hand lock");

				helper.assertTrue(StandHeldItemLocks.lock(scene.stand, OFF, OWNER)
						&& StandHeldItemLocks.unlock(scene.stand, MAIN, OWNER), "Could not change the locked hand");
				receiver.getEntityData().assignValues(scene.stand.getEntityData().packDirty());
				helper.assertTrue(!StandHeldItemLocks.isLocked(receiver, MAIN) && StandHeldItemLocks.isLocked(receiver, OFF)
						&& StandHeldItemLocks.owner(receiver, OFF) == null, "Off hand lock or main hand unlock did not sync");
				helper.assertTrue(menu.getMainHandSlot().mayPickup(scene.user) && !menu.getOffHandSlot().mayPickup(scene.user),
						"The receiver's hands menu did not refuse pickup only from the synced off hand lock");

				helper.assertTrue(StandHeldItemLocks.unlock(scene.stand, OFF, OWNER), "Could not unlock the off hand");
				receiver.getEntityData().assignValues(scene.stand.getEntityData().packDirty());
				helper.assertTrue(!StandHeldItemLocks.isLocked(receiver, OFF), "Off hand unlock did not sync");
				helper.assertTrue(menu.getMainHandSlot().mayPickup(scene.user) && menu.getOffHandSlot().mayPickup(scene.user),
						"The receiver's hands menu did not allow pickup from both unlocked slots");
			}
			finally {
				receiver.discard();
			}
		});
	}

	private static void withStand(GameTestHelper helper, Consumer<Scene> test) {
		try (Scene scene = new Scene(helper)) {
			test.accept(scene);
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		/** What the user's action bar was told, oldest first. */
		final List<Component> told = new ArrayList<>();
		final GameTestHelper helper;
		final FakePlayer user;
		final StandType type;
		final StandPower power;
		final StandEntity stand;
		/** What a test in a cell beside this one had left lying here. */
		private final List<ItemEntity> foundHere;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			this.type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null, "Missing Star Platinum");
			this.user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "StandItemLock")) {
				@Override
				public void displayClientMessage(Component message, boolean actionBar) {
					told.add(message);
				}
			};
			Vec3 pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(pos.x, pos.y, pos.z);
			this.power = PowerClass.STAND.attachGet(user);
			try {
				helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand's mock user");
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
				helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
				this.stand = power.getSummonedStandEntity();
				helper.assertTrue(stand != null, "Star Platinum entity is missing");
				this.foundHere = itemsAround();
			}
			catch (RuntimeException | Error failure) {
				type.forceUnsummon(user, power);
				user.discard();
				throw failure;
			}
		}

		ItemStack lockMainHand(ItemStack stack) {
			helper.assertTrue(StandHeldItemLocks.lock(stand, MAIN, OWNER)
					&& StandHeldItemLocks.set(stand, MAIN, OWNER, stack), "Could not set the locked main hand");
			return stack;
		}

		void pressSwapKey() {
			GameTestClientPackets.send(user, ClStandItemInputPacket.packet(Action.SWAP_USER_AND_STAND),
					ClStandItemInputPacket.Handler::new);
		}

		/** One press that a listener answers; what the listener was asked. */
		List<StandItemSwapEvent> pressSwapKeyWithAListener() {
			List<StandItemSwapEvent> asked = new ArrayList<>();
			Consumer<StandItemSwapEvent> listener = event -> {
				if (event.getUser() == user) {
					asked.add(event);
					event.setCanceled(true);
				}
			};
			NeoForge.EVENT_BUS.addListener(StandItemSwapEvent.class, listener);
			try {
				pressSwapKey();
			}
			finally {
				NeoForge.EVENT_BUS.unregister(listener);
			}
			return asked;
		}

		/** What was thrown near the Stand since the scene began. */
		List<ItemEntity> nearbyItems() {
			List<ItemEntity> items = itemsAround();
			items.removeAll(foundHere);
			return items;
		}

		private List<ItemEntity> itemsAround() {
			return helper.getLevel().getEntitiesOfClass(ItemEntity.class, stand.getBoundingBox().inflate(8));
		}

		void assertMenuKeptDiamond(StandHandsContainerMenu menu, ItemStack diamond, String input) {
			helper.assertTrue(stand.getMainHandItem() == diamond && diamond.getCount() == 1
					&& menu.getCarried().isEmpty() && user.inventoryMenu.getCarried().isEmpty()
					&& !user.getInventory().contains(new ItemStack(Items.DIAMOND)) && nearbyItems().isEmpty(),
					input + " moved the locked diamond");
		}

		@Override
		public void close() {
			for (InteractionHand hand : InteractionHand.values()) {
				StandHeldItemLocks.set(stand, hand, OWNER, ItemStack.EMPTY);
				StandHeldItemLocks.unlock(stand, hand, OWNER);
				stand.setItemInHand(hand, ItemStack.EMPTY);
			}
			if (!stand.isRemoved()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
