package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.RestorableRow;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.powersystem.PowerClass;

/** A being that is a thing now lives as long as nobody saw the thing end, wherever the thing goes. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohVesselTrailGameTests {
    private static final String BATCH = "twoh_vessel_trail";
    private static final BlockPos START = new BlockPos(2, 2, 2);
    /** Three checks, 40 ticks apart, and what the last one starts. */
    private static final int LOST = 130;

    private TwohVesselTrailGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aThingInAnEnderChestWaitsForItsOwner(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.player(Items.STICK);
        var stored = scene.carry();
        store(scene.holder(), new SimpleMenuProvider((id, inventory, player) ->
                ChestMenu.threeRows(id, inventory, player.getEnderChestInventory()), Component.empty()),
                scene.holder().getEnderChestInventory(), stored);
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in an ender chest");
                    scene.holder.logout();
                })
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in the ender chest of a player who left");
                    helper.assertValueEqual(scene.row().status(), Code.OK, "Undoing a thing out of reach must be possible");
                    helper.assertValueEqual(scene.undo(), ResultCode.WAITS, "The answer to an undo that waits");
                    helper.assertTrue(scene.record() != null && PlayerVessels.isBound(victim.player()),
                            "The undo cannot be done before its thing can be reached");
                    helper.assertValueEqual(scene.row().status(), Code.OFFLINE, "The row of an undo that waits");
                    scene.holder.login();
                })
                .thenWaitUntil(() -> helper.assertTrue(scene.record() == null, "The waiting undo did not end by itself"))
                .thenExecute(() -> helper.assertTrue(scene.holder().getEnderChestInventory().isEmpty()
                                && !PlayerVessels.isBound(victim.player()) && !victim.player().isSpectator()
                                && victim.player().isAlive(),
                        "The undo must take the thing out of the ender chest and free the player"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aThingInAMinecartTravelsWithIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.player(Items.STICK);
        var cart = helper.spawn(EntityType.CHEST_MINECART, START.offset(0, 0, 1));
        cart.setNoGravity(true);
        var stored = scene.carry();
        store(scene.holder(), cart, cart, stored);
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in a chest minecart");
                    cart.setPos(cart.position().add(0, 6, 0));
                })
                .thenIdle(45)
                .thenExecute(() -> {
                    victim.tick();
                    helper.assertTrue(victim.player().position().distanceTo(cart.position()) < 3,
                            "The being must go where its minecart goes: " + victim.player().position());
                    helper.assertTrue(scene.restore() && ((MinecartChest) cart).isEmpty()
                                    && !PlayerVessels.isBound(victim.player())
                                    && victim.player().position().distanceTo(cart.position()) < 3,
                            "The undo must take the thing out of the minecart, where it is now");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aHopperCarriesTheThingOn(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.storage(START, Blocks.HOPPER);
        ChestBlockEntity chest = scene.storage(START.below(), Blocks.CHEST);
        var zombie = scene.zombie(Items.STICK, START.above());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(holds(chest, scene.id), "The hopper did not carry the thing into the chest"))
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in a chest below a hopper");
                    helper.assertTrue(scene.restore() && chest.isEmpty() && scene.loaded(zombie) instanceof Zombie,
                            "The undo must find the thing where the hopper took it");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aThingWithoutATrailIsMadeAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.player(Items.STICK);
        var stored = scene.carry();
        var unknown = new SimpleContainer(27);
        store(scene.holder(), storage(unknown), unknown, stored);
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(1, "in a storage that cannot be read");
                    var thing = (ItemEntity) scene.loaded(scene.record().site().entity());
                    helper.assertTrue(thing != null && thing.getItem().is(Items.STICK)
                                    && thing.position().distanceTo(scene.holder().position()) < 4,
                            "The thing must stand again where it was last seen");
                    victim.tick();
                    helper.assertTrue(victim.player().position().distanceTo(thing.position().add(0, thing.getBbHeight(), 0)) < 0.01,
                            "The being must be with its new thing");
                    scene.holder().getInventory().add(unknown.removeItemNoUpdate(0));
                    scene.holder().openMenu(storage(new SimpleContainer(27)));
                    scene.holder().closeContainer();
                    int slot = scene.holder().getInventory().findSlotMatchingItem(new ItemStack(Items.STICK));
                    helper.assertTrue(slot >= 0 && VesselLocations.tokens(scene.holder().getInventory().getItem(slot)).isEmpty(),
                            "The old thing must be an ordinary stick once it turns up");
                    scene.assertSameThing(1, "after its old thing turned up");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void undoingALostThingBringsTheOriginalBackThere(GameTestHelper helper) {
        var scene = new Scene(helper);
        var zombie = scene.zombie(Items.STICK, START);
        var stored = scene.carry();
        var unknown = new SimpleContainer(27);
        store(scene.holder(), storage(unknown), unknown, stored);
        scene.undo();
        helper.assertTrue(scene.record() == null && scene.loaded(zombie) instanceof Zombie original
                        && original.isAlive() && original.getName().getString().equals("before")
                        && original.position().distanceTo(scene.holder().position()) < 4,
                "The original must come back where its thing was last seen");
        helper.assertTrue(helper.getLevel().noBlockCollision(null, scene.loaded(zombie).getBoundingBox()),
                "The original must not come back inside a block");
        scene.holder().getInventory().add(unknown.removeItemNoUpdate(0));
        scene.holder().openMenu(storage(new SimpleContainer(27)));
        scene.holder().closeContainer();
        helper.assertTrue(VesselLocations.tokens(scene.holder().getInventory().getItem(
                        scene.holder().getInventory().findSlotMatchingItem(new ItemStack(Items.STICK)))).isEmpty(),
                "What is left in the storage must be an ordinary stick");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aThingOnTheCursorOrInTheGridIsStillHeld(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.player(Items.STICK);
        var held = scene.carry();
        scene.holder().containerMenu.setCarried(held);
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "on the cursor");
                    scene.holder().inventoryMenu.setCarried(ItemStack.EMPTY);
                    scene.holder().inventoryMenu.getSlot(1).set(held);
                })
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in the crafting grid");
                    helper.assertTrue(scene.restore() && scene.holder().inventoryMenu.getSlot(1).getItem().isEmpty(),
                            "The undo must take the thing out of the crafting grid");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void aThingInAnOpenChestIsFollowed(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.player(Items.STICK);
        ChestBlockEntity chest = scene.storage(START.offset(0, 0, 2), Blocks.CHEST);
        var stored = scene.carry();
        scene.holder().openMenu(chest);
        chest.setItem(0, stored);
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(0, "in a chest that is still open");
                    chest.removeItemNoUpdate(0);
                    helper.setBlock(START.offset(0, 0, 2), Blocks.STONE);
                })
                .thenIdle(LOST)
                .thenExecute(() -> {
                    scene.assertSameThing(1, "after its chest gave way to stone");
                    var thing = scene.loaded(scene.record().site().entity());
                    helper.assertTrue(helper.getLevel().noBlockCollision(null, thing.getBoundingBox()),
                            "The thing must be made again in free space, not inside " + thing.position());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void usingTheThingUpKillsByTheUser(GameTestHelper helper) {
        var eaten = new Scene(helper);
        var victim = eaten.player(Items.BREAD);
        var holder = eaten.holder();
        holder.setItemInHand(InteractionHand.MAIN_HAND, eaten.carry());
        holder.getFoodData().setFoodLevel(4);
        helper.assertTrue(holder.gameMode.useItem(holder, helper.getLevel(), holder.getMainHandItem(),
                InteractionHand.MAIN_HAND).consumesAction(), "The bread was not eaten");
        for (int tick = 0; tick < 60 && holder.isUsingItem(); tick++) holder.doTick();
        helper.assertTrue(holder.getMainHandItem().isEmpty(), "The meal did not end");

        var crafted = new Scene(helper);
        var log = crafted.player(Items.OAK_LOG);
        var crafter = crafted.holder();
        crafter.inventoryMenu.getSlot(1).set(crafted.carry());
        crafter.inventoryMenu.clicked(0, 0, ClickType.PICKUP, crafter);
        helper.assertTrue(crafter.inventoryMenu.getCarried().is(Items.OAK_PLANKS), "The planks were not crafted");

        helper.runAfterDelay(3, () -> {
            helper.assertTrue(victim.player().isDeadOrDying() && victim.player().getKillCredit() == holder,
                    "Eating the thing must kill its being, by the eater");
            helper.assertTrue(log.player().isDeadOrDying() && log.player().getKillCredit() == crafter,
                    "Crafting the thing away must kill its being, by the crafter");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void burningTheThingInAFurnaceKills(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.player(Items.COAL);
        FurnaceBlockEntity furnace = scene.storage(START.offset(0, 0, 2), Blocks.FURNACE);
        var coal = scene.carry();
        scene.holder().openMenu(furnace);
        furnace.setItem(1, coal);
        scene.holder().closeContainer();
        helper.runAfterDelay(5, () -> {
            scene.assertSameThing(0, "in a furnace that has nothing to burn");
            furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        });
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(furnace.getItem(1).isEmpty() && victim.player().isDeadOrDying(),
                    "Burning the thing as fuel must kill its being");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 500)
    public static void onlyASeenEndKills(GameTestHelper helper) {
        var old = new Scene(helper);
        var aged = old.player(Items.STICK);
        old.thing().lifespan = old.thing().getAge() + 5;
        var gone = new Scene(helper);
        gone.player(Items.STICK);
        // A magnet, a storage arm, a vacuum: another mod takes an item off the ground this way.
        gone.thing().discard();
        helper.startSequence()
                .thenIdle(LOST)
                .thenExecute(() -> {
                    helper.assertTrue(aged.player().isDeadOrDying(), "An item that lay five minutes on the ground is gone");
                    gone.assertSameThing(1, "after it was taken without a trace");
                    aged.respawn();
                })
                .thenExecuteAfter(2, () -> helper.assertTrue(aged.player().isAlive() && !aged.player().isSpectator()
                        && !PlayerVessels.isBound(aged.player()) && old.record() == null, "He is the item again whose time was over"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void aCreatureFormWithoutABodyIsStillUndone(GameTestHelper helper) {
        var scene = new Scene(helper);
        var identity = scene.zombie(new ConversionResult(ConversionResult.Kind.CREATURE,
                EntityType.getKey(EntityType.COW)), START);
        var cow = (Mob) scene.loaded(scene.record().site().entity());
        helper.assertTrue(cow.isPersistenceRequired(), "A being's new body must not despawn");
        cow.discard();
        helper.runAfterDelay(LOST, () -> {
            helper.assertTrue(scene.record() != null && scene.restore() && scene.loaded(identity) instanceof Zombie,
                    "The original must come back though its new body is gone");
            helper.succeed();
        });
    }

    private static MenuProvider storage(Container container) {
        return new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, container), Component.empty());
    }

    private static void store(ServerPlayer holder, MenuProvider menu, Container container, ItemStack stack) {
        holder.openMenu(menu);
        container.setItem(0, stack);
        holder.closeContainer();
    }

    private static boolean holds(Container container, UUID record) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (VesselLocations.tokens(container.getItem(slot)).stream().anyMatch(token -> token.id().equals(record))) return true;
        }
        return false;
    }

    /** One author, one holder and one being that the author turned into a thing. */
    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final TwohOnlinePlayer author;
        private final TwohOnlinePlayer holder;
        private final List<BlockPos> storages = new ArrayList<>();
        private TwohOnlinePlayer victim;
        private UUID id;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            helper.testInfo.addListener(this);
            author = new TwohOnlinePlayer(helper, START.offset(2, 0, 0));
            holder = new TwohOnlinePlayer(helper, START.offset(1, 0, 0));
        }

        <T extends BlockEntity> T storage(BlockPos at, Block block) {
            storages.add(at);
            helper.setBlock(at, block);
            return helper.getBlockEntity(at);
        }

        /** The tests stand a few blocks apart and nobody clears the ground: a later one would build over the storage. */
        private void clear() {
            for (var at : storages) {
                helper.getLevel().removeBlockEntity(helper.absolutePos(at));
                helper.setBlock(at, Blocks.AIR);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clear(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clear(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}

        ServerPlayer holder() {
            return holder.player();
        }

        TwohOnlinePlayer player(Item item) {
            victim = new TwohOnlinePlayer(helper, START);
            convert(victim.player(), new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(item)));
            helper.assertTrue(PlayerVessels.isBound(victim.player()), "The player was not bound to the thing");
            return victim;
        }

        UUID zombie(Item item, BlockPos at) {
            return zombie(new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(item)), at);
        }

        UUID zombie(ConversionResult result, BlockPos at) {
            var zombie = helper.spawn(EntityType.ZOMBIE, at);
            zombie.setCustomName(Component.literal("before"));
            convert(zombie, result);
            return zombie.getUUID();
        }

        private void convert(LivingEntity target, ConversionResult result) {
            var outcome = ConversionService.convert(author.player(), target, result, 100, null, () -> true);
            helper.assertTrue(outcome.success(), "Could not turn the being into " + result + ": " + outcome.code());
            id = outcome.recordId();
        }

        @Nullable RecordView record() {
            return ConversionService.record(helper.getLevel().getServer(), id).orElse(null);
        }

        ItemEntity thing() {
            return (ItemEntity) loaded(record().site().entity());
        }

        /** The holder picks the thing up; it leaves his inventory again for where the test puts it. */
        ItemStack carry() {
            var thing = thing();
            var stack = thing.getItem().copy();
            thing.setNoPickUpDelay();
            thing.playerTouch(holder());
            var inventory = holder().getInventory();
            int slot = inventory.findSlotMatchingItem(stack);
            helper.assertTrue(slot >= 0 && thing.isRemoved(), "The holder could not pick the thing up");
            return inventory.removeItemNoUpdate(slot);
        }

        @Nullable Entity loaded(UUID entity) {
            return helper.getLevel().getEntity(entity);
        }

        void assertSameThing(long generation, String where) {
            var record = record();
            helper.assertTrue(record != null && record.active() && record.generation() == generation,
                    "The being must go on as thing number " + generation + " " + where + ": " + record);
            if (victim != null) {
                helper.assertTrue(victim.player().isAlive() && PlayerVessels.isBound(victim.player()),
                        "The being must live on " + where);
            }
        }

        boolean restore() {
            return ConversionService.restore(author.player(), id, () -> true).success();
        }

        RestorableRow row() {
            return page().restorable().getFirst();
        }

        private OverwritePagePayload page() {
            var player = author.player();
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            if (power.getPowerType() != type) power.setStand(type);
            if (!power.isSummoned()) helper.assertTrue(type.summon(player, power), "The author's Stand did not come");
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The page did not open");
            var state = TwohOverwriteRuntime.state(player);
            return state.session.open(player, state);
        }

        ResultCode undo() {
            var page = page();
            var operation = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("restore_truth")),
                    TargetMode.LATEST_DEAD, 0, -1, -1, false, null, -1);
            TwohOverwriteWrites.arm(author.player(), new OverwriteClientPayloads.Arm(page.nonce(),
                    new TargetRef(TargetKind.DEAD, page.restorable().getFirst().row()), operation, -1));
            var answers = author.drain(OverwriteChargeV2Payload.class);
            helper.assertFalse(answers.isEmpty(), "The undo was not answered");
            return answers.getLast().results().getFirst().code();
        }
    }
}
