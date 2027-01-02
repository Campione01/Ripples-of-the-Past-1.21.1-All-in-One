package rotp.addons.sugarmountain;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpringViolationGameTests {
    private SpringViolationGameTests() {}

    private static void trial(GameTestHelper h, Item gift, Consumer<ServerPlayer> check) {
        ServerPlayer player = SpringPlayers.create(h, "GiftHolder", new Vec3(2.5, 2, 2.5));
        try {
            GlobalPos source = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(2, 1, 2)));
            SunsetLedger.grant(player, source, new ItemStack(gift));
            h.assertTrue(SunsetLedger.owned(player, player.getMainHandItem()), "Missing stamped gift");
            check.accept(player);
        } finally {
            if (player.containerMenu != player.inventoryMenu) player.doCloseContainer();
            player.getInventory().clearContent();
            long due = SunsetLedger.nextDeadline(player);
            if (due != 0) SunsetLedger.get(player.server).resolveTrial(player, due);
            player.discard();
        }
    }

    private static void open(ServerPlayer player, MenuConstructor constructor) {
        player.openMenu(new SimpleMenuProvider(constructor, Component.empty())).orElseThrow();
    }

    private static void stash(GameTestHelper h, ServerPlayer player, int index) {
        var menu = player.containerMenu;
        menu.clicked(index, 0, ClickType.SWAP, player);
        menu.broadcastChanges();
        h.assertTrue(SunsetLedger.stamped(menu.getSlot(index).getItem()) && SunsetLedger.violated(player),
                "Storage went undetected before close in " + menu.getClass().getSimpleName());
    }

    @GameTest(template = "empty", batch = "sugar_storage")
    public static void storageCountsBeforeAutomationCanExtract(GameTestHelper h) {
        trial(h, Items.RAW_IRON, player -> {
            open(player, (id, inv, who) -> new FurnaceMenu(id, inv));
            stash(h, player, 0);
        });
        trial(h, Items.BLAZE_POWDER, player -> {
            open(player, (id, inv, who) -> new BrewingStandMenu(id, inv));
            stash(h, player, 4);
        });
        trial(h, Items.DIAMOND, player -> {
            Donkey donkey = new Donkey(EntityType.DONKEY, h.getLevel());
            donkey.setChest(true);
            player.openHorseInventory(donkey, new SimpleContainer(16));
            stash(h, player, 2);
        });
        h.succeed();
    }

    // What comes back to its owner takes the violation back and can be spent; what others hold or a cactus took does not.
    @GameTest(template = "empty", batch = "sugar_storage")
    public static void whatComesBackTakesTheViolationBack(GameTestHelper h) {
        trial(h, Items.EMERALD, player -> {
            open(player, (id, inv, who) -> new DispenserMenu(id, inv));
            stash(h, player, 0);
            EventHooks.firePlayerTickPost(player);
            h.assertTrue(SunsetLedger.violated(player), "A gift still in the dispenser was forgiven");
            player.containerMenu.clicked(0, 0, ClickType.SWAP, player);
            player.doCloseContainer();
            EventHooks.firePlayerTickPost(player);
            h.assertTrue(SunsetLedger.outstanding(player) == 1 && !SunsetLedger.violated(player),
                    "Taking the gift out again did not take the violation back");

            h.assertTrue(player.drop(true) && SunsetLedger.violated(player), "Throwing the gift away went unnoticed");
            ItemEntity thrown = h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3)).getFirst();
            thrown.setNoPickUpDelay();
            ServerPlayer thief = SpringPlayers.create(h, "GiftTaker", new Vec3(2.5, 2, 2.5));
            thrown.playerTouch(thief);
            EventHooks.firePlayerTickPost(player);
            h.assertTrue(SunsetLedger.stamped(thief.getMainHandItem()) && SunsetLedger.violated(player),
                    "A gift in another player's hands was forgiven");
            player.setItemInHand(InteractionHand.MAIN_HAND, thief.getMainHandItem().split(1));
            thief.discard();
            EventHooks.firePlayerTickPost(player);
            h.assertFalse(SunsetLedger.violated(player), "The gift handed back did not take the violation back");
            SunsetLedger.purchase(player, player.getMainHandItem(), 1, ItemStack.EMPTY);
            h.assertTrue(SunsetLedger.nextDeadline(player) == 0, "The forgiven gift could not be spent");
        });
        trial(h, Items.DIAMOND, player -> {
            drop(h, player).hurt(player.damageSources().cactus(), 6);
            player.getInventory().add(new ItemStack(Items.DIAMOND));
            EventHooks.firePlayerTickPost(player);
            h.assertTrue(SunsetLedger.violated(player), "A destroyed gift was forgiven for another diamond");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_storage")
    public static void dispenserCloseIgnoresPlayerAndCursor(GameTestHelper h) {
        trial(h, Items.EMERALD, player -> {
            open(player, (id, inv, who) -> new DispenserMenu(id, inv));
            var menu = player.containerMenu;
            int hotbar = menu.findSlot(player.getInventory(), 0).orElseThrow();
            menu.getSlot(1).set(new ItemStack(Items.EMERALD));
            menu.clicked(hotbar, 0, ClickType.PICKUP, player);
            menu.broadcastChanges();
            h.assertTrue(SunsetLedger.stamped(menu.getCarried()) && !SunsetLedger.violated(player),
                    "Cursor or ordinary contents counted as a deposit");
            menu.clicked(hotbar, 0, ClickType.PICKUP, player);
            menu.broadcastChanges();
            h.assertFalse(SunsetLedger.violated(player), "Hotbar counted as external storage");
            menu.clicked(0, 0, ClickType.SWAP, player);
            h.assertTrue(SunsetLedger.stamped(menu.getSlot(0).getItem()), "Failed to fill dispenser");
            player.doCloseContainer();
            h.assertTrue(SunsetLedger.violated(player), "Close missed a deposit before the next update");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_storage")
    public static void tradeAndCraftingInputsAreNotStorage(GameTestHelper h) {
        trial(h, Items.EMERALD, player -> {
            Villager trader = new Villager(EntityType.VILLAGER, h.getLevel());
            trader.setTradingPlayer(player);
            trader.getOffers().clear();
            open(player, (id, inv, who) -> new MerchantMenu(id, inv, trader));
            checkInput(h, player, 0);
            open(player, (id, inv, who) -> new CraftingMenu(id, inv));
            checkInput(h, player, 1);
            h.assertTrue(SunsetLedger.outstanding(player) == 1 && !SunsetLedger.violated(player),
                    "A temporary input condemned the trial");
            SunsetLedger.purchase(player, player.getMainHandItem(), 1, ItemStack.EMPTY);
        });
        h.succeed();
    }

    private static void checkInput(GameTestHelper h, ServerPlayer player, int slot) {
        var menu = player.containerMenu;
        menu.clicked(slot, 0, ClickType.SWAP, player);
        menu.broadcastChanges();
        h.assertTrue(SunsetLedger.stamped(menu.getSlot(slot).getItem()) && !SunsetLedger.violated(player),
                "Working input treated as a stash in " + menu.getClass().getSimpleName());
        menu.clicked(slot, 0, ClickType.SWAP, player);
        player.doCloseContainer();
    }

    @GameTest(template = "empty", batch = "sugar_display")
    public static void framingRequiresAnActualDeposit(GameTestHelper h) {
        trial(h, Items.DIAMOND, player -> {
            ItemFrame frame = new ItemFrame(h.getLevel(), player.blockPosition(), Direction.NORTH);
            frame.setItem(new ItemStack(Items.STICK));
            frame.interact(player, InteractionHand.MAIN_HAND);
            h.assertFalse(SunsetLedger.violated(player), "Rotating an existing display counted as a deposit");
            frame.setItem(ItemStack.EMPTY);
            frame.interact(player, InteractionHand.MAIN_HAND);
            h.assertTrue(SunsetLedger.stamped(frame.getItem()) && SunsetLedger.violated(player),
                    "The gift was displayed without condemning its trial");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_display")
    public static void standRequiresSuccessfulEquipment(GameTestHelper h) {
        trial(h, Items.DIAMOND_SWORD, player -> {
            ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, h.getLevel());
            stand.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            h.assertFalse(SunsetLedger.violated(player), "A refused hand swap counted as a deposit");
            player.getMainHandItem().hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
            h.assertFalse(SunsetLedger.violated(player), "Ordinary tool wear counted as destruction");
            stand.setShowArms(true);
            stand.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            h.assertTrue(SunsetLedger.stamped(stand.getMainHandItem()) && SunsetLedger.violated(player),
                    "The armor stand accepted a gift without condemning its trial");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_placement")
    public static void onlySuccessfulStampedPlacementCounts(GameTestHelper h) {
        trial(h, Items.GOLD_BLOCK, player -> {
            BlockPos base = h.absolutePos(new BlockPos(5, 1, 5));
            h.setBlock(5, 1, 5, Blocks.BEDROCK);
            h.setBlock(5, 2, 5, Blocks.BEDROCK);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(base).add(0, 0.5, 0), Direction.UP, base, false);
            ItemStack hand = player.getMainHandItem();
            hand.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            h.assertTrue(!hand.isEmpty() && !SunsetLedger.violated(player), "Blocked placement condemned the player");
            h.setBlock(5, 2, 5, Blocks.AIR);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_BLOCK));
            player.getOffhandItem().useOn(new UseOnContext(player, InteractionHand.OFF_HAND, hit));
            h.assertTrue(h.getLevel().getBlockState(base.above()).is(Blocks.GOLD_BLOCK) && !SunsetLedger.violated(player),
                    "Placement checked the wrong hand");
            h.setBlock(5, 2, 5, Blocks.AIR);
            hand.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            h.assertTrue(hand.isEmpty() && h.getLevel().getBlockState(base.above()).is(Blocks.GOLD_BLOCK)
                    && SunsetLedger.violated(player), "Placing the last block lost its stamp");
        });
        h.succeed();
    }

    private static ItemEntity drop(GameTestHelper h, ServerPlayer player) {
        var item = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(),
                player.getInventory().removeItemNoUpdate(0));
        h.assertTrue(h.getLevel().addFreshEntity(item), "Could not spawn the stamped drop");
        return item;
    }

    @GameTest(template = "empty", batch = "sugar_destruction")
    public static void destructionIsDistinctFromPickupAndUnload(GameTestHelper h) {
        trial(h, Items.EMERALD, player -> {
            ItemEntity pickup = drop(h, player);
            pickup.playerTouch(player);
            h.assertTrue(pickup.isRemoved() && SunsetLedger.owned(player, player.getMainHandItem())
                    && !SunsetLedger.violated(player), "Pickup counted as destruction");
            ItemEntity item = drop(h, player);
            item.hurt(player.damageSources().cactus(), 1);
            h.assertTrue(!item.isRemoved() && !SunsetLedger.violated(player), "Surviving damage condemned the owner");
            item.hurt(player.damageSources().cactus(), 5);
            h.assertTrue(item.isRemoved() && SunsetLedger.violated(player), "Cactus disposal escaped the trial");
        });
        trial(h, Items.DIAMOND, player -> {
            ItemEntity item = drop(h, player);
            item.hurt(player.damageSources().lava(), 8);
            h.assertTrue(item.isRemoved() && SunsetLedger.violated(player), "Lava disposal escaped the trial");
        });
        trial(h, Items.DIAMOND, player -> {
            ItemEntity unloaded = drop(h, player);
            unloaded.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertFalse(SunsetLedger.violated(player), "Chunk unload counted as destruction");
            player.setItemInHand(InteractionHand.MAIN_HAND, unloaded.getItem());
            ItemEntity item = drop(h, player);
            item.kill();
            h.assertTrue(item.isRemoved() && SunsetLedger.violated(player), "Killing the drop escaped the trial");
        });
        h.succeed();
    }
}
