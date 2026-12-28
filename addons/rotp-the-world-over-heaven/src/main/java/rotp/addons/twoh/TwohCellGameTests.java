package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.saveddata.maps.MapFrame;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohErasedUndoGameTests.Scene;
import rotp.addons.twoh.net.ItemPicture;
import rotp.addons.twoh.net.OverwriteCellPayloads;
import rotp.addons.twoh.net.OverwriteCellPayloads.CellRow;
import rotp.addons.twoh.net.OverwriteCellPayloads.Held;
import rotp.addons.twoh.net.OverwriteCellPayloads.Watch;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.EndProcess;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.ItemLook;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.slots.CellRef.Part;
import rotp.addons.twoh.overwrite.undo.UndoFixtures;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** What lies in chests, on bodies and in his bag: nothing of it is ever lost or doubled, by the write or by its undo. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohCellGameTests {
    private static final String BATCH = "twoh_cells";
    private static final TargetRef FRONT = new TargetRef(TargetKind.CROSSHAIR, -1);
    private static final int HALF = 27;
    private static final int SPOKEN_TICKS = SelfOverwriteAct.LONG.chargeTicks() + 1;
    private static final List<Item> THINGS = List.of(Items.COAL, Items.GOLD_INGOT, Items.DIAMOND, Items.COBBLESTONE, Items.EMERALD,
            Items.IRON_INGOT, Items.BRICK, Items.STICK);
    private static final Map<BlockPos, IItemHandler> STORES = new HashMap<>();
    /** Blocks that stand against this one power that rewinds, and against no other. */
    private static final Set<BlockPos> STANDING = new HashSet<>();
    private static final ResourceLocation HELD_OFF = TheWorldOverHeavenAddon.id("gametest_held_off");

    private TwohCellGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterCapabilitiesEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) -> STORES.get(pos),
                    Blocks.ENCHANTING_TABLE);
            TimeImmunities.registerRewindBlocks(TheWorldOverHeavenAddon.id("cells_gametest"), (level, pos, point, rewinder) ->
                    STANDING.contains(pos) && rewinder.source().equals(HELD_OFF));
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatHeMovesBetweenALargeChestAndHisBagIsThereOnce(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        var other = scene.pos.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
        scene.place(chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        SilentBlocks.set(scene.level, other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        scene.fill(scene.pos);
        look.container(other).setItem(5, new ItemStack(Items.DIAMOND, 3));
        look.count(scene.pos, other, 8, 0);

        var held = look.at(FRONT);
        helper.assertTrue(held.state() == Code.OK && held.cells().size() == 2 * HALF
                        && held.cells().stream().map(CellRow::place).toList().equals(IntStream.range(0, 2 * HALF).boxed().toList())
                        && look.shows(5, Items.DIAMOND, 3) && look.shows(HALF, Items.COAL, 8) && look.shows(HALF + 13, Items.DIAMOND_SWORD, 1),
                "The page does not show both halves as one chest: " + held);
        int coal = look.row(HALF);
        look.write(coal, operation("cell_take"), 1);
        look.count(scene.pos, other, 0, 8);
        helper.assertTrue(look.shows(HALF, Items.AIR, 0) && look.row(HALF) != coal, "The page still shows the coal he has taken");
        look.refused(coal, operation("cell_take"), ResultCode.TARGET_LOST);
        look.count(scene.pos, other, 0, 8);

        var taken = scene.row("cell_take");
        scene.undo(taken);
        look.count(scene.pos, other, 8, 0);
        scene.send(taken);
        look.count(scene.pos, other, 8, 0);
        scene.assertUndone();

        look.at(FRONT);
        look.write(look.held().whole(), operation("cell_take"), 3);
        look.count(scene.pos, other, 0, 8);
        var bag = scene.author.player.getInventory();
        helper.assertTrue(bag.contains(scene.sword) && bag.countItem(Items.DIAMOND) == 3
                && look.held().cells().stream().allMatch(cell -> cell.item() == null), "He did not get all that was in the chest");
        bag.selected = bag.findSlotMatchingItem(new ItemStack(Items.COAL));
        look.write(look.row(40), operation("cell_put"), 1);
        look.count(scene.pos, other, 8, 0);
        look.undoThere(FRONT, "cell_put");
        look.count(scene.pos, other, 0, 8);
        scene.undo(scene.row("cell_take"));
        look.count(scene.pos, other, 8, 0);
        helper.assertTrue(ItemStack.matches(look.container(scene.pos).getItem(13), scene.sword) && !bag.contains(scene.sword)
                && look.container(other).getItem(5).getCount() == 3 && bag.countItem(Items.DIAMOND) == 0,
                "Not everything is back in its own half");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aReturnToZeroTakesNothingOutOfHisBag(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var bag = scene.author.player.getInventory();
        scene.place(Blocks.BARREL.defaultBlockState());
        var barrel = look.container(scene.pos);
        barrel.setItem(13, scene.sword.copy());
        bag.selected = 0;
        bag.setItem(0, new ItemStack(Items.COAL, 8));
        look.at(FRONT);
        look.write(look.row(13), operation("cell_take"), 1);
        look.write(look.row(2), operation("cell_put"), 1);
        helper.assertTrue(bag.contains(scene.sword) && barrel.countItem(Items.COAL) == 8, "Fixture");

        long now = scene.level.getGameTime();
        for (var ended : List.of(Map.of(scene.author.player.getUUID(), 1), Map.of())) {
            helper.assertValueEqual(TwohOperatorOverwrites.takeBackSince(scene.level, new AABB(scene.pos).inflate(1), now - 1,
                    author -> true), ended, "What was taken back");
            helper.assertTrue(bag.contains(scene.sword) && barrel.isEmpty() && bag.countItem(Items.COAL) == 8,
                    "He lost what he took, or did not get back what he gave");
        }
        helper.succeed();
    }

    /** The coal is in the chest again, but by somebody's hand: only a rewind that reached the chest has ended the write. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteOnAChestStandsWhileTheChestStood(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        scene.place(Blocks.BARREL.defaultBlockState());
        scene.fill(scene.pos);
        look.at(FRONT);
        look.write(look.row(0), operation("cell_take"), 1);
        look.container(scene.pos).setItem(0, new ItemStack(Items.COAL, 8));
        long point = scene.level.getGameTime() - 1;
        var region = new AABB(scene.pos).inflate(1);
        STANDING.add(scene.pos);
        try {
            RewindAppliedEvent.post(null, scene.level, point, region, HELD_OFF);
            scene.row("cell_take");
            RewindAppliedEvent.post(null, scene.level, point, region, TheWorldOverHeavenAddon.id("gametest_other"));
            scene.assertUndone();
        } finally {
            STANDING.remove(scene.pos);
        }
        helper.succeed();
    }

    /**
     * The chest goes back with the world, and what was written on it and into it is written once more, on what it held then.
     * What nobody had there yet does not come back beside it, and what lies in the way stays.
     */
    @GameTest(template = "empty", batch = BATCH + "_rewound", timeoutTicks = 100)
    public static void whatWasWrittenIntoAChestStandsOnceTheWorldWentBack(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var author = scene.author.player;
        var marks = new ArrayList<WholeWorldSession>();
        scene.author.onClose(() -> marks.forEach(WholeWorldSession::close));
        scene.place(Blocks.CHEST.defaultBlockState());
        scene.fill(scene.pos);
        look.container(scene.pos).setItem(1, new ItemStack(Items.GOLD_INGOT, 3));
        look.container(scene.pos).setItem(2, new ItemStack(Items.DIAMOND, 3));
        look.container(scene.pos).setItem(3, new ItemStack(Items.COBBLESTONE, 5));
        author.getInventory().selected = 0;
        author.getInventory().setItem(0, new ItemStack(Items.EMERALD, 5));
        TwohOwnedItems.add(author, Items.IRON_INGOT);
        TwohOwnedItems.add(author, Items.BRICK);
        helper.startSequence()
                .thenExecute(() -> {
                    look.assertThings("At the mark", List.of(8, 3, 3, 5, 0, 0, 0, 0), List.of(0, 0, 0, 0, 5, 0, 0, 0));
                    marks.add(mark(helper));
                })
                .thenExecuteAfter(2, () -> {
                    look.container(scene.pos).setItem(0, new ItemStack(Items.COAL, 10));
                    look.container(scene.pos).setItem(3, new ItemStack(Items.STICK, 4));
                    look.write(0, form(Items.IRON_INGOT, 4));
                    look.write(1, operation("erase"));
                    look.write(2, operation("cell_take"));
                    look.write(3, form(Items.BRICK, 2));
                    look.write(13, operation("item_unbreakable", 1));
                    look.write(20, operation("cell_put"));
                    scene.write(TwohBlockStateGameTests.order("block_facing", "", "east"));
                    look.assertThings("Once it is written", List.of(0, 0, 0, 0, 5, 4, 2, 0), List.of(0, 0, 3, 0, 0, 0, 0, 0));
                })
                .thenExecuteAfter(2, () -> goBack(helper, marks))
                .thenExecuteAfter(1, () -> {
                    look.assertThings("After the world went back", List.of(0, 0, 0, 5, 5, 4, 2, 0), List.of(0, 0, 3, 0, 0, 0, 0, 0));
                    var chest = look.container(scene.pos);
                    helper.assertTrue(chest.getItem(0).is(Items.IRON_INGOT) && chest.getItem(3).is(Items.COBBLESTONE)
                            && chest.getItem(13).has(DataComponents.UNBREAKABLE), "Not in their own places: " + chest.getItem(0) + ", "
                            + chest.getItem(3) + ", " + chest.getItem(13).getComponentsPatch());
                    helper.assertValueEqual(scene.level.getBlockState(scene.pos).getValue(ChestBlock.FACING), Direction.EAST,
                            "Where the chest was written to face");

                    TwohOverwriteRuntime.state(author).acceptedRequests.clear();
                    TwohOverwriteView.authored(author).forEach(scene::send);
                    scene.assertUndone();
                    look.assertThings("After all is undone", List.of(8, 3, 3, 5, 0, 0, 0, 4), List.of(0, 0, 0, 0, 5, 0, 0, 0));
                    helper.assertTrue(ItemStack.matches(chest.getItem(0), new ItemStack(Items.COAL, 8))
                            && ItemStack.matches(chest.getItem(13), scene.sword), "The coal and the sword are not as they were at the mark");
                    helper.assertValueEqual(scene.level.getBlockState(scene.pos).getValue(ChestBlock.FACING), Direction.NORTH,
                            "Where the chest faced");
                })
                .thenSucceed();
    }

    /**
     * The coal was in their bag at the mark and the gold in the record alone. Both were taken back since: the coal lies in the chest
     * again after every rewind, for nobody puts it into a bag that was left alone, and the gold is erased again.
     */
    @GameTest(template = "empty", batch = BATCH + "_put_back", timeoutTicks = 100)
    public static void whatWasPutBackSinceTheMarkLiesThereOnceHoweverOftenTheWorldGoesBack(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var marks = new ArrayList<WholeWorldSession>();
        scene.author.onClose(() -> marks.forEach(WholeWorldSession::close));
        scene.place(Blocks.CHEST.defaultBlockState());
        scene.fill(scene.pos);
        look.container(scene.pos).setItem(1, new ItemStack(Items.GOLD_INGOT, 3));
        var nothing = List.of(0, 0, 0, 0, 0, 0, 0, 0);
        helper.startSequence()
                .thenExecute(() -> {
                    look.write(0, operation("cell_take"));
                    look.write(1, operation("erase"));
                })
                .thenExecuteAfter(2, () -> {
                    look.assertThings("At the mark", nothing, List.of(8, 0, 0, 0, 0, 0, 0, 0));
                    marks.add(mark(helper));
                })
                .thenExecuteAfter(2, () -> {
                    scene.undo(scene.row("cell_take"));
                    scene.undo(scene.row("erase"));
                    look.assertThings("Once both are taken back", List.of(8, 3, 0, 0, 0, 0, 0, 0), nothing);
                })
                .thenExecuteAfter(2, () -> goBack(helper, marks))
                .thenExecuteAfter(1, () -> {
                    look.assertThings("After the world went back", List.of(8, 0, 0, 0, 0, 0, 0, 0), nothing);
                    scene.undo(scene.row("erase"));
                    scene.assertUndone();
                })
                .thenExecuteAfter(2, () -> goBack(helper, marks))
                .thenExecuteAfter(1, () -> {
                    look.assertThings("After it went back once more", List.of(8, 0, 0, 0, 0, 0, 0, 0), nothing);
                    scene.undo(scene.row("erase"));
                    look.assertThings("After all is undone", List.of(8, 3, 0, 0, 0, 0, 0, 0), nothing);
                    scene.assertUndone();
                })
                .thenSucceed();
    }

    /** Beside a chest stands what he wrote in it, once for each time. Beside what stands there instead, nothing of it. */
    @GameTest(template = "empty", batch = BATCH + "_told", timeoutTicks = 100)
    public static void whatHeTookOutOfAChestIsToldOfThatChestAlone(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var marks = new ArrayList<WholeWorldSession>();
        scene.author.onClose(() -> marks.forEach(WholeWorldSession::close));
        scene.place(Blocks.CHEST.defaultBlockState());
        scene.fill(scene.pos);
        helper.startSequence()
                .thenExecute(() -> marks.add(mark(helper)))
                .thenExecuteAfter(2, () -> {
                    look.write(0, operation("cell_take"));
                    look.write(13, operation("cell_take"));
                    look.assertTold("the chest he took something out of twice", 2);
                })
                .thenExecuteAfter(2, () -> goBack(helper, marks))
                .thenExecuteAfter(1, () -> {
                    look.assertTold("the chest after the world went back to before it", 2);
                    var chest = saved(scene);
                    scene.place(Blocks.STONE.defaultBlockState());
                    look.assertTold("a stone in its place", 0);
                    scene.place(Blocks.CHEST.defaultBlockState());
                    look.assertTold("another chest in its place", 0);
                    look.container(scene.pos).setItem(1, new ItemStack(Items.GOLD_INGOT, 3));
                    look.write(1, operation("cell_take"));
                    look.assertTold("the other chest once he took something out of it too", 1);
                    helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(scene.author.player)),
                            Collections.nCopies(3, "cell_take"), "The writes on his list");
                    load(scene, chest);
                    look.assertTold("the first chest, read from the disk", 2);
                })
                .thenSucceed();
    }

    private static WholeWorldSession mark(GameTestHelper helper) {
        var opened = WorldHistory.openWholeWorld(helper.getLevel().getServer(),
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_rewound_cells"), null));
        helper.assertTrue(opened.opened(), "The mark was refused: " + opened.refusal());
        return opened.session();
    }

    private static void goBack(GameTestHelper helper, List<WholeWorldSession> marks) {
        helper.assertTrue(WorldHistory.runAtSafePoint(helper.getLevel().getServer(), () -> helper.assertTrue(
                marks.getFirst().prepareRewind(RewindRequest.EVERYTHING.respectingTimeImmunities()).run(),
                "The world did not go back")), "The rewind was not taken");
    }

    /** All that is in his backpack goes in but what no Stand can touch, and nobody gets more out of a chest than he can carry. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWholeChestTakesALeftArmAndNeverAPartOfTheCorpse(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var author = scene.author.player;
        var bag = author.getInventory();
        scene.place(Blocks.CHEST.defaultBlockState());
        scene.fill(scene.pos);
        look.at(FRONT);
        int parts = IntStream.range(Inventory.getSelectionSize(), Inventory.INVENTORY_SIZE).map(slot -> bag.getItem(slot).getCount()).sum();
        bag.setItem(30, new ItemStack(Items.COBBLESTONE, 64));
        look.write(look.held().whole(), operation("cell_put"), 1);
        helper.assertTrue(look.container(scene.pos).countItem(Items.COBBLESTONE) == 64
                        && IntStream.range(Inventory.getSelectionSize(), Inventory.INVENTORY_SIZE).map(slot -> bag.getItem(slot).getCount()).sum() == parts,
                "The chest holds something else than his cobblestone and what was in it");

        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (bag.getItem(slot).isEmpty()) bag.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        look.refused(look.row(0), operation("cell_take"), ResultCode.NO_ROOM);
        helper.assertTrue(look.container(scene.pos).getItem(0).getCount() == 8, "The coal left the chest for a full bag");
        if (TwohCorpseLimits.restrictionsEnabled()) {
            bag.clearContent();
            TwohOwnWritesGameTests.hold(author, Set.of());
            look.refused(look.held().whole(), operation("cell_take"), ResultCode.CORPSE_PART_REQUIRED);
            look.write(look.row(0), operation("cell_take"), 1);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatFindsNoRoomInTheBarrelStaysInHisBagUntilThereIsSome(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var bag = scene.author.player.getInventory();
        scene.place(Blocks.BARREL.defaultBlockState());
        var barrel = look.container(scene.pos);
        barrel.setItem(0, new ItemStack(Items.COAL, 8));
        look.write(0, operation("cell_take"));
        for (int cell = 0; cell < HALF; cell++) barrel.setItem(cell, new ItemStack(Items.DIRT, 64));
        helper.assertValueEqual(look.pressUndo(FRONT, "cell_take"), ResultCode.POSITION_UNSAFE, "The answer of a full barrel");
        // the answer says it already
        scene.author.assertLines(0);
        helper.assertTrue(bag.countItem(Items.COAL) == 8 && barrel.countItem(Items.DIRT) == HALF * 64
                && !scene.row("cell_take").waiting(), "The full barrel holds " + barrel.countItem(Items.DIRT) + " dirt, his bag "
                + bag.countItem(Items.COAL) + " coal, and his list says " + scene.row("cell_take"));

        barrel.setItem(5, ItemStack.EMPTY);
        look.undoThere(FRONT, "cell_take");
        helper.assertTrue(bag.countItem(Items.COAL) == 0 && barrel.getItem(5).is(Items.COAL) && barrel.countItem(Items.COAL) == 8,
                "The coal did not go to the free cell: " + barrel.getItem(5));
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatAnUndoCannotPutBackIntoItsCellIsNotLost(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        scene.place(Blocks.BARREL.defaultBlockState());
        var barrel = look.container(scene.pos);
        barrel.setItem(13, scene.sword.copy());
        look.at(FRONT);
        look.write(look.row(13), operation("erase"), look.quote(look.row(13), operation("erase")).souls());
        helper.assertTrue(barrel.isEmpty() && scene.drops().isEmpty(), "The erased sword is still somewhere");
        barrel.setItem(13, new ItemStack(Items.COBBLESTONE, 5));
        scene.undo(scene.row("erase"));
        helper.assertTrue(barrel.getItem(13).getCount() == 5 && ItemStack.matches(barrel.getItem(0), scene.sword),
                "The sword did not go to a free cell beside what lies in its own");

        look.at(FRONT);
        look.write(look.row(0), operation("erase"), look.quote(look.row(0), operation("erase")).souls());
        for (int cell = 0; cell < barrel.getContainerSize(); cell++) barrel.setItem(cell, new ItemStack(Items.DIRT, 64));
        scene.undo(scene.row("erase"));
        helper.assertTrue(barrel.countItem(Items.DIRT) == HALF * 64 && scene.drops().size() == 1
                && ItemStack.matches(scene.drops().getFirst().getItem(), scene.sword)
                && scene.author.told("gui.rotp_twoh.external.moved"), "The sword does not lie before the full barrel: " + scene.drops());
        scene.drops().forEach(net.minecraft.world.entity.Entity::discard);

        TwohOwnedItems.add(scene.author.player, Items.IRON_INGOT);
        barrel.clearContent();
        barrel.setItem(0, new ItemStack(Items.COAL, 8));
        look.at(FRONT);
        var iron = form(Items.IRON_INGOT, 4);
        look.write(look.row(0), iron, look.quote(look.row(0), iron).souls());
        helper.assertTrue(look.shows(0, Items.IRON_INGOT, 4) && barrel.getItem(0).is(Items.IRON_INGOT), "The coal did not become iron");
        barrel.removeItem(0, 1);
        scene.undo(scene.row("form"));
        helper.assertTrue(barrel.getItem(0).is(Items.COAL) && barrel.getItem(0).getCount() == 8 && barrel.countItem(Items.IRON_INGOT) == 0,
                "The iron is not coal again");
        scene.assertUndone();

        look.at(FRONT);
        int row = look.row(0);
        scene.place(Blocks.AIR.defaultBlockState());
        look.refused(row, operation("cell_take"), ResultCode.TARGET_LOST);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_timed")
    public static void whatIsMadeInACellForASecondEndsByItself(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var bag = scene.author.player.getInventory();
        scene.place(Blocks.BARREL.defaultBlockState());
        var barrel = look.container(scene.pos);
        barrel.setItem(0, new ItemStack(Items.COAL, 8));
        TwohOwnedItems.add(scene.author.player, Items.IRON_INGOT);
        look.at(FRONT);
        var iron = TwohTimedFormsGameTests.seconds(form(Items.IRON_INGOT, 4), 1);
        look.write(look.row(0), iron, look.quote(look.row(0), iron).souls());
        bag.setItem(0, barrel.removeItem(0, 1));
        helper.assertTrue(barrel.countItem(Items.IRON_INGOT) == 3 && bag.countItem(Items.IRON_INGOT) == 1, "The coal did not become iron");
        helper.startSequence()
                .thenIdle(TwohTimedFormsGameTests.A_SECOND)
                .thenExecuteFor(TwohTimedFormsGameTests.LOOKED_THROUGH, scene.author::tick)
                .thenExecute(() -> {
                    helper.assertTrue(barrel.getItem(0).is(Items.COAL) && barrel.countItem(Items.COAL) == 8
                            && barrel.countItem(Items.IRON_INGOT) == 0, "The coal is not back by itself: " + barrel.getItem(0));
                    helper.assertValueEqual(bag.countItem(Items.IRON_INGOT), 0, "Iron that he took along, after its time");
                    scene.assertUndone();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatOnlyLooksLikeSomethingElseIsStillInItsCell(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        scene.place(Blocks.BARREL.defaultBlockState());
        var barrel = look.container(scene.pos);
        barrel.setItem(13, scene.sword.copy());
        look.at(FRONT);
        var star = BuiltInRegistries.ITEM.getId(Items.NETHER_STAR);
        look.write(look.row(13), new Operation(operation("form").operationIndex(), TargetMode.CROSSHAIR, 0, -1, -1, false,
                new ResultRef(FormKind.ITEM, star, 1, new FormAnswers(0, false, true, false)), -1), 4);
        var seen = barrel.getItem(13).copy();
        helper.assertTrue(ItemLook.shown(seen, scene.level.getGameTime()).equals(Optional.of(Items.NETHER_STAR))
                && seen.is(Items.DIAMOND_SWORD) && !ItemStack.matches(seen, scene.sword), "The sword is not seen as a star: " + seen);
        look.undoThere(FRONT, "form");
        helper.assertTrue(ItemStack.matches(barrel.getItem(13), scene.sword), "The sword still looks like a star: " + barrel.getItem(13));
        scene.assertUndone();
        helper.succeed();
    }

    /** Another mod's store can refuse a write that its own rules had allowed, or break off in it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aStoreThatRefusesKeepsWhatItHas(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        scene.place(Blocks.ENCHANTING_TABLE.defaultBlockState());
        var store = new ItemStackHandler(3) {
            private boolean breaks;
            private boolean obeys;

            @Override
            public void setStackInSlot(int slot, ItemStack stack) {
                if (breaks && stack.isEmpty()) {
                    super.setStackInSlot(slot, stack);
                    throw new IllegalStateException("The fixture's store broke off");
                }
                if (obeys || breaks) super.setStackInSlot(slot, stack);
            }
        };
        STORES.put(scene.pos, store);
        scene.author.onClose(() -> STORES.remove(scene.pos));
        store.insertItem(1, scene.sword.copy(), false);
        var player = scene.author.player;
        for (boolean breaks : new boolean[] {false, true}) {
            store.breaks = breaks;
            look.at(FRONT);
            helper.assertTrue(look.held().cells().size() == 3 && look.shows(1, Items.DIAMOND_SWORD, 1), "The store is not shown: " + look.held());
            look.refused(look.row(1), operation("cell_take"), ResultCode.REFUSED);
            helper.assertTrue(ItemStack.matches(store.getStackInSlot(1), scene.sword) && !player.getInventory().contains(scene.sword)
                    && scene.drops().isEmpty(), "The sword is not where it was after a refusal");
        }
        scene.assertUndone();
        store.breaks = false;
        store.obeys = true;
        look.at(FRONT);
        look.write(look.row(1), operation("cell_take"), 1);
        helper.assertTrue(store.getStackInSlot(1).isEmpty() && player.getInventory().contains(scene.sword), "He did not get the sword");
        scene.undo(scene.row("cell_take"));
        helper.assertTrue(ItemStack.matches(store.getStackInSlot(1), scene.sword) && !player.getInventory().contains(scene.sword),
                "The sword is not back in the store");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatABodyWearsIsTakenForItsPriceAndGoesBackOn(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var player = scene.author.player;
        var zombie = scene.living(EntityType.ZOMBIE);
        var helmet = new ItemStack(Items.IRON_HELMET);
        zombie.setItemSlot(EquipmentSlot.HEAD, helmet.copy());
        helper.assertTrue(OverwriteMarks.contact(player, zombie), "The fixture could not mark the zombie");
        int head = EquipmentSlot.HEAD.ordinal();

        look.at(look.mark());
        helper.assertTrue(look.held().whole() == -1 && look.held().cells().stream().allMatch(cell -> cell.part() == Part.WORN)
                && look.shows(head, Items.IRON_HELMET, 1), "The page does not show what the zombie wears: " + look.held());
        look.write(look.row(head), operation("cell_take"), 23);
        helper.assertTrue(zombie.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && player.getInventory().contains(helmet),
                "He did not get the helmet");
        look.undoThere(look.mark(), "cell_take");
        helper.assertTrue(ItemStack.matches(zombie.getItemBySlot(EquipmentSlot.HEAD), helmet) && !player.getInventory().contains(helmet),
                "The zombie does not wear its helmet again");
        helper.assertValueEqual(scene.author.undoneOn(zombie), List.of(TargetKind.CELL), "What the undoing on the zombie shows on");
        helper.assertValueEqual(scene.author.shownIn(zombie), List.of(EquipmentSlot.HEAD, EquipmentSlot.HEAD),
                "Where on the zombie the helmet shows as it goes and as it comes back");

        player.getInventory().selected = 0;
        player.getInventory().setItem(0, scene.sword.copy());
        look.at(look.mark());
        helper.assertTrue(look.held().free() == look.row(EquipmentSlot.MAINHAND.ordinal()), "The sword would go elsewhere: " + look.held());
        look.write(look.held().free(), operation("cell_put"), 23);
        helper.assertValueEqual(scene.author.shownIn(zombie).getLast(), EquipmentSlot.MAINHAND, "Where the sword in its hand shows");
        look.write(look.row(head), operation("erase"), look.quote(look.row(head), operation("erase")).souls());
        helper.assertValueEqual(scene.author.shownIn(zombie).getLast(), EquipmentSlot.HEAD, "Where the erased helmet shows");
        zombie.hurt(zombie.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(scene.drops().stream().anyMatch(drop -> ItemStack.matches(drop.getItem(), scene.sword)),
                "The sword he had put into its hand did not drop: " + scene.drops());
        zombie.discard();
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.drops().stream().filter(drop -> drop.getItem().is(Items.IRON_HELMET)).count() == 1,
                "The erased helmet of a dead zombie does not lie where it fell: " + scene.drops());

        player.setItemSlot(EquipmentSlot.HEAD, helmet.copy());
        look.at(new TargetRef(TargetKind.SELF, -1));
        int own = EquipmentSlot.HEAD.getIndex(Inventory.INVENTORY_SIZE);
        look.refused(look.row(own), operation("cell_take"), ResultCode.WRONG_TARGET);
        look.unbreakableOnceSpoken(look.row(own), () -> player.getItemBySlot(EquipmentSlot.HEAD), () -> {
            scene.author.send(new EndProcess(TwohOverwriteView.authored(player).getFirst().id()));
            helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).has(DataComponents.UNBREAKABLE),
                    "What he wears changed back before he had spoken");
            helper.runAfterDelay(SPOKEN_TICKS, () -> {
                helper.assertTrue(ItemStack.matches(player.getItemBySlot(EquipmentSlot.HEAD), helmet),
                        "The helmet on his own head did not change back");
                helper.assertValueEqual(scene.author.undoneOn(player), List.of(TargetKind.CELL),
                        "What the undoing on his own helmet shows on");
                helper.assertValueEqual(scene.author.shownIn(player), List.of(EquipmentSlot.HEAD, EquipmentSlot.HEAD),
                        "Where on himself his helmet shows as it is written on and as that is taken back");
                helper.succeed();
            });
        });
    }

    /** The fixture's slot takes a brush; its bodies are the player and the illusioner. */
    @GameTest(template = "empty", batch = BATCH)
    public static void whatABodyWearsInACuriosSlotGoesTheWayOfItsArmour(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var player = scene.author.player;
        var bag = player.getInventory();
        var wearer = scene.living(EntityType.ILLUSIONER);
        var slot = curios(wearer);
        var charm = new ItemStack(Items.BRUSH);
        slot.setStackInSlot(0, charm.copy());
        helper.assertTrue(OverwriteMarks.contact(player, wearer), "The fixture could not mark the illusioner");

        look.at(look.mark());
        int worn = look.worn(Items.BRUSH);
        look.write(worn, operation("cell_take"), look.quote(worn, operation("cell_take")).souls());
        helper.assertTrue(slot.getStackInSlot(0).isEmpty() && bag.contains(charm), "He did not get the charm");
        curios(player).setStackInSlot(0, bag.removeItem(bag.findSlotMatchingItem(charm), 1));
        look.undoThere(look.mark(), "cell_take");
        helper.assertTrue(ItemStack.matches(slot.getStackInSlot(0), charm) && curios(player).getStackInSlot(0).isEmpty()
                && !bag.contains(charm), "The charm that he wore himself by then is not back on the illusioner");

        look.at(look.mark());
        worn = look.worn(Items.BRUSH);
        look.write(worn, operation("erase"), look.quote(worn, operation("erase")).souls());
        var gift = charm.copy();
        gift.setDamageValue(1);
        bag.selected = 0;
        bag.setItem(0, gift.copy());
        look.at(look.mark());
        helper.assertTrue(look.held().free() == look.worn(Items.AIR), "The charm would go elsewhere: " + look.held());
        look.write(look.held().free(), operation("cell_put"), look.quote(look.held().free(), operation("cell_put")).souls());
        helper.assertTrue(ItemStack.matches(slot.getStackInSlot(0), gift) && bag.getItem(0).isEmpty(), "It does not wear the gift");
        wearer.hurt(wearer.damageSources().genericKill(), Float.MAX_VALUE);
        wearer.discard();
        scene.undo(scene.row("erase"));
        for (var stack : List.of(charm, gift)) {
            helper.assertTrue(scene.drops().stream().filter(drop -> ItemStack.matches(drop.getItem(), stack)).count() == 1,
                    "Not once where the illusioner fell, " + stack + " with damage " + stack.getDamageValue() + ": " + scene.drops());
        }

        curios(player).setStackInSlot(0, charm.copy());
        look.at(new TargetRef(TargetKind.SELF, -1));
        look.refused(look.worn(Items.BRUSH), operation("cell_take"), ResultCode.WRONG_TARGET);
        look.unbreakableOnceSpoken(look.worn(Items.BRUSH), () -> curios(player).getStackInSlot(0), helper::succeed);
    }

    /** One thing at a time, no map with too many marks, and nothing out of a frame that the game holds fixed. */
    @GameTest(template = "empty", batch = BATCH)
    public static void anItemFrameIsAChestWithTheRulesOfAFrame(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var player = scene.author.player;
        var bag = player.getInventory();
        SilentBlocks.set(scene.level, scene.pos.east(), Blocks.STONE.defaultBlockState());
        var frame = new ItemFrame(scene.level, scene.pos, Direction.WEST);
        helper.assertTrue(scene.level.addFreshEntity(frame), "Could not hang the frame");
        frame.setItem(scene.sword.copy());

        look.at(FRONT);
        helper.assertTrue(look.held().whole() == -1 && look.held().cells().size() == 1 && look.shows(0, Items.DIAMOND_SWORD, 1),
                "The page does not show what hangs in the frame: " + look.held());
        look.write(look.row(0), operation("cell_take"), 1);
        helper.assertTrue(frame.getItem().isEmpty() && bag.contains(scene.sword), "He did not get the sword");
        look.undoThere(FRONT, "cell_take");
        helper.assertTrue(ItemStack.matches(frame.getItem(), scene.sword) && !bag.contains(scene.sword),
                "The sword does not hang there again");
        TwohOwnedItems.add(player, Items.IRON_INGOT);
        look.at(FRONT);
        look.refused(look.row(0), form(Items.IRON_INGOT, 2), ResultCode.NO_ROOM);
        var iron = form(Items.IRON_INGOT, 1);
        look.write(look.row(0), iron, look.quote(look.row(0), iron).souls());
        helper.assertTrue(frame.getItem().is(Items.IRON_INGOT), "The sword did not become iron");
        look.write(look.row(0), operation("erase"), look.quote(look.row(0), operation("erase")).souls());

        var map = map(scene, 255);
        bag.selected = 0;
        bag.setItem(0, map.copy());
        look.at(FRONT);
        look.write(look.held().free(), operation("cell_put"), 1);
        helper.assertTrue(ItemStack.matches(frame.getItem(), map.copyWithCount(1)) && bag.getItem(0).getCount() == 1,
                "Not one of the two maps hangs there");
        var marks = MapItem.getSavedData(map, scene.level);
        marks.tickCarriedBy(player, frame.getItem());
        helper.assertTrue(marks.isTrackedCountOverLimit(256), "The map has no mark of its frame");
        look.write(look.row(0), operation("cell_take"), 1);
        helper.assertTrue(!marks.isTrackedCountOverLimit(256) && ItemStack.matches(bag.getItem(0), map),
                "The map still has the mark of the frame it has left");
        bag.setItem(0, map(scene, 256));
        look.at(FRONT);
        helper.assertTrue(look.held().free() == -1, "A map that no hand could hang there is offered");
        look.refused(look.row(0), operation("cell_put"), ResultCode.NO_ROOM);
        scene.undo(scene.row("erase"));
        scene.undo(scene.row("form"));
        helper.assertTrue(ItemStack.matches(frame.getItem(), scene.sword), "The sword is not back: " + frame.getItem());

        look.at(FRONT);
        int row = look.row(0);
        var fixed = frame.saveWithoutId(new CompoundTag());
        fixed.putBoolean("Fixed", true);
        frame.load(fixed);
        look.refused(row, operation("cell_take"), ResultCode.PROTECTED);
        helper.assertTrue(look.at(FRONT).state() == Code.PROTECTED && ItemStack.matches(frame.getItem(), scene.sword),
                "A fixed frame gave its sword away: " + look.held());
        helper.succeed();
    }

    private static IDynamicStackHandler curios(LivingEntity body) {
        return CuriosApi.getCuriosInventory(body).orElseThrow().getStacksHandler("twoh_fixture").orElseThrow().getStacks();
    }

    /** Two maps with the marks of this many frames on them. */
    private static ItemStack map(Scene scene, int frames) {
        var level = scene.level;
        var tag = new CompoundTag();
        tag.putString("dimension", level.dimension().location().toString());
        tag.putInt("xCenter", scene.pos.getX());
        tag.putInt("zCenter", scene.pos.getZ());
        tag.put("banners", new ListTag());
        var marks = new ListTag();
        for (int mark = 1; mark <= frames; mark++) marks.add(new MapFrame(scene.pos.above(mark), 0, -mark).save());
        tag.put("frames", marks);
        var id = level.getFreeMapId();
        level.setMapData(id, MapItemSavedData.load(tag, level.registryAccess()));
        var map = new ItemStack(Items.FILLED_MAP, 2);
        map.set(DataComponents.MAP_ID, id);
        return map;
    }

    /** The record is on the disk before the chest. A chest from before the write has never lost the sword. */
    @GameTest(template = "empty", batch = BATCH + "_hard_stop")
    public static void aServerThatDiesGivesBackOnlyWhatIsGone(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        var level = scene.level;
        scene.place(Blocks.BARREL.defaultBlockState());
        look.container(scene.pos).setItem(13, scene.sword.copy());
        UndoFixtures.restart(level);
        var before = saved(scene);
        look.at(FRONT);
        look.write(look.row(13), operation("erase"), look.quote(look.row(13), operation("erase")).souls());
        var after = saved(scene);
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    for (var world : List.of(after, before)) {
                        load(scene, world);
                        UndoFixtures.crash(level);
                        scene.undo(scene.row("erase"));
                        scene.assertUndone();
                        helper.assertTrue(look.container(scene.pos).countItem(Items.DIAMOND_SWORD) == 1 && scene.drops().isEmpty(),
                                "The sword is not in the barrel once, with the world from " + (world == after ? "after" : "before") + " the write");
                    }
                })
                .thenSucceed();
    }

    private static CompoundTag saved(Scene scene) {
        return scene.level.getChunkAt(scene.pos).getBlockEntityNbtForSaving(scene.pos, scene.level.registryAccess());
    }

    private static void load(Scene scene, CompoundTag barrel) {
        SilentBlocks.loadBlockEntity(scene.level, scene.pos, barrel);
    }

    private static Operation operation(String name) {
        return operation(name, 0);
    }

    private static Operation operation(String name, double magnitude) {
        var plain = TwohBlockUndoGameTests.operation(name, -1);
        return new Operation(plain.operationIndex(), TargetMode.CROSSHAIR, magnitude, -1, -1, false, null, -1);
    }

    private static Operation form(Item item, int count) {
        return new Operation(operation("form").operationIndex(), TargetMode.CROSSHAIR, 0, -1, -1, false,
                new ResultRef(FormKind.ITEM, BuiltInRegistries.ITEM.getId(item), count), -1);
    }

    /** The potion red, the boots blue, the head with its face; and one look never takes more than its bounds. */
    @GameTest(template = "empty", batch = BATCH)
    public static void whatLiesInAChestIsToldAsItLooks(GameTestHelper helper) {
        var look = new Look(helper);
        var scene = look.scene;
        scene.place(Blocks.CHEST.defaultBlockState());
        var chest = look.container(scene.pos);
        var potion = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
        var boots = new ItemStack(Items.LEATHER_BOOTS);
        boots.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3366CC, true));
        var box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CUSTOM_NAME, Component.literal("Library"));
        var pictures = List.of(potion, boots, head(500), box);
        for (int slot = 0; slot < pictures.size(); slot++) chest.setItem(slot, pictures.get(slot).copy());
        var book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Fixture"), "Fixture", 0,
                Collections.nCopies(20, Filterable.passThrough(Component.literal("p".repeat(1000)))), true));
        chest.getItem(3).set(DataComponents.CONTAINER, ItemContainerContents.fromItems(Collections.nCopies(HALF, book)));

        var held = look.at(FRONT);
        for (int slot = 0; slot < pictures.size(); slot++) {
            helper.assertTrue(ItemStack.matches(look.drawn(slot), pictures.get(slot)), "Drawn instead of " + pictures.get(slot) + " "
                    + pictures.get(slot).getComponentsPatch() + ": " + look.drawn(slot) + " " + look.drawn(slot).getComponentsPatch());
        }
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        Held.STREAM_CODEC.encode(wire, held);
        helper.assertTrue(wire.readableBytes() < OverwriteCellPayloads.PICTURES_BYTES, "The books go along: " + wire.readableBytes() + " bytes");

        chest.setItem(0, carrying(boots, ItemPicture.STACK_BYTES));
        for (int slot = 1; slot < HALF - 1; slot++) chest.setItem(slot, carrying(boots, ItemPicture.STACK_BYTES - 100));
        chest.setItem(HALF - 1, head(ItemPicture.STACK_BYTES));
        int bytes = look.at(FRONT).cells().stream().mapToInt(CellRow::pictureBytes).sum();
        helper.assertTrue(bytes <= OverwriteCellPayloads.PICTURES_BYTES, "One look takes " + bytes + " bytes of pictures");
        helper.assertTrue(look.drawn(1).has(DataComponents.CUSTOM_DATA) && !look.drawn(0).has(DataComponents.CUSTOM_DATA)
                        && IntStream.range(0, HALF - 1).allMatch(slot -> boots.get(DataComponents.DYED_COLOR)
                                .equals(look.drawn(slot).get(DataComponents.DYED_COLOR))), "Boots that carry too much are not blue any more");
        helper.assertTrue(ItemStack.matches(look.drawn(HALF - 1), new ItemStack(Items.PLAYER_HEAD)), "A head too large for its bound is not a plain one");
        helper.succeed();
    }

    /** With a skin as the game's own servers sign it, but for its length. */
    private static ItemStack head(int skinLength) {
        var profile = new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "Fixture");
        profile.getProperties().put("textures", new Property("textures", "t".repeat(skinLength), "s".repeat(684)));
        var head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.PROFILE, new ResolvableProfile(profile));
        return head;
    }

    private static ItemStack carrying(ItemStack thing, int bytes) {
        var tag = new CompoundTag();
        tag.putByteArray("fixture", new byte[bytes]);
        var carrying = thing.copy();
        carrying.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return carrying;
    }

    /** The open page, and what the server has told the client of the cells he looks into. */
    static final class Look {
        final Scene scene;
        private SessionNonce nonce;
        private int request;

        Look(GameTestHelper helper) {
            scene = new Scene(helper);
            NetworkRegistry.onMinecraftRegister(scene.author.player.connection.getConnection(),
                    Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
        }

        private Held at(TargetRef holder) {
            // All of his looks fall into one tick here, and the server hears only so many questions and presses a second.
            var state = TwohOverwriteRuntime.state(scene.author.player);
            state.acceptedQuestions.clear();
            state.acceptedRequests.clear();
            nonce = scene.author.openBook(scene.helper).nonce();
            scene.author.send(new Watch(nonce, holder));
            var held = held();
            scene.helper.assertTrue(held != null && held.nonce().equals(nonce) && held.holder().equals(holder), "No answer: " + held);
            return held;
        }

        /** The row of the place in a Curios slot with this in it, or of a free one. */
        private int worn(Item item) {
            return held().cells().stream().filter(cell -> cell.part() == Part.CURIO && (cell.item() == null ? item == Items.AIR
                            : cell.item().type().equals(BuiltInRegistries.ITEM.getKey(item)))).findFirst()
                    .orElseThrow(() -> new AssertionError("No Curios slot with " + item + ": " + held())).row();
        }

        private TargetRef mark() {
            var page = scene.author.openBook(scene.helper);
            scene.helper.assertTrue(page.marks().size() == 1, "Marks: " + page.marks());
            return new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        }

        /** By a press on the chest or body itself, where the page tells of the write. */
        private void undoThere(TargetRef holder, String operation) {
            scene.helper.assertValueEqual(pressUndo(holder, operation), ResultCode.SUCCESS, "The answer to the undo");
        }

        private ResultCode pressUndo(TargetRef holder, String operation) {
            var page = scene.author.openBook(scene.helper);
            nonce = page.nonce();
            var states = holder.kind() == TargetKind.MARK ? page.marks().getFirst().snapshot().states()
                    : page.crosshair().snapshot().states();
            var write = states.stream().filter(state -> state.operation().equals(TheWorldOverHeavenAddon.id(operation))).toList();
            scene.helper.assertTrue(write.size() == 1 && write.getFirst().thing() != null, "The page tells of " + states);
            return press(holder, TwohBlockUndoGameTests.operation("restore_truth", write.getFirst().index()));
        }

        private void assertTold(String what, int takings) {
            var states = scene.author.openBook(scene.helper).crosshair().snapshot().states();
            scene.helper.assertValueEqual(states.stream().map(state -> state.operation().getPath()).toList(),
                    Collections.nCopies(takings, "cell_take"), "What the page tells of " + what);
        }

        private Held held() {
            return scene.author.last(Held.class);
        }

        private int row(int place) {
            return cell(place).row();
        }

        private CellRow cell(int place) {
            return held().cells().stream().filter(cell -> cell.place() == place).findFirst()
                    .orElseThrow(() -> new AssertionError("No cell " + place + ": " + held()));
        }

        private boolean shows(int place, Item item, int count) {
            var shown = cell(place).item();
            return shown == null ? count == 0 : shown.type().equals(BuiltInRegistries.ITEM.getKey(item)) && shown.count() == count;
        }

        /** What his client draws in this place. */
        private ItemStack drawn(int place) {
            return ItemPicture.stack(cell(place).item(), scene.level.registryAccess());
        }

        Container container(BlockPos pos) {
            return (Container) scene.level.getBlockEntity(pos);
        }

        /** The coal in both halves of the chest and in his bag. */
        private void count(BlockPos half, BlockPos other, int inside, int carried) {
            scene.helper.assertValueEqual(container(half).countItem(Items.COAL) + container(other).countItem(Items.COAL), inside, "Coal in the chest");
            scene.helper.assertValueEqual(scene.author.player.getInventory().countItem(Items.COAL), carried, "Coal in his bag");
        }

        private OverwriteQuotes.Quote quote(int row, Operation operation) {
            int id = ++request;
            scene.author.send(new OverwriteQuotes.Request(nonce, id,
                    List.of(new OverwriteQuotes.Selection(new TargetRef(TargetKind.CELL, row), operation))));
            var reply = scene.author.last(OverwriteQuotes.Reply.class);
            scene.helper.assertTrue(reply != null && reply.requestId() == id && reply.quotes().getFirst().status() == Code.OK,
                    "No price: " + reply);
            return reply.quotes().getFirst();
        }

        private void write(int row, Operation operation, long souls) {
            long before = TwohSoulEnergy.get(scene.author.player);
            scene.helper.assertValueEqual(quote(row, operation).souls(), souls, "The price shown for " + operation);
            scene.helper.assertValueEqual(press(row, operation), ResultCode.SUCCESS, "The answer to " + operation);
            scene.helper.assertValueEqual(before - TwohSoulEnergy.get(scene.author.player), souls, "The souls paid for " + operation);
        }

        /** Into this place, for whatever it costs. */
        void write(int place, Operation operation) {
            at(FRONT);
            write(row(place), operation, quote(row(place), operation).souls());
        }

        /** How many of each lie in the chest, and how many of each they have: {@link #THINGS}. */
        void assertThings(String when, List<Integer> inside, List<Integer> carried) {
            scene.helper.assertValueEqual(THINGS.stream().map(container(scene.pos)::countItem).toList(), inside,
                    when + ", in the chest of " + THINGS);
            scene.helper.assertValueEqual(THINGS.stream().map(scene.author.player.getInventory()::countItem).toList(), carried,
                    when + ", in their bag of " + THINGS);
        }

        private void refused(int row, Operation operation, ResultCode reason) {
            long before = TwohSoulEnergy.get(scene.author.player);
            scene.helper.assertValueEqual(press(row, operation), reason, "The answer to " + operation);
            scene.helper.assertValueEqual(TwohSoulEnergy.get(scene.author.player), before, "Souls after a refusal");
        }

        /** What he wears himself is part of him: it is written on, and paid, only when he has said his line. */
        private void unbreakableOnceSpoken(int row, Supplier<ItemStack> worn, Runnable then) {
            var helper = scene.helper;
            var player = scene.author.player;
            var lasting = operation("item_unbreakable", 1);
            long price = quote(row, lasting).souls();
            long before = TwohSoulEnergy.get(player);
            scene.author.send(new Arm(nonce, new TargetRef(TargetKind.CELL, row), lasting, -1));
            helper.runAfterDelay(SPOKEN_TICKS - 1, () -> helper.assertTrue(!worn.get().has(DataComponents.UNBREAKABLE)
                    && TwohSoulEnergy.get(player) == before, "Written or paid before he had spoken: " + worn.get()));
            helper.runAfterDelay(SPOKEN_TICKS, () -> {
                scene.helper.assertValueEqual(scene.author.last(OverwriteChargeV2Payload.class).results().getFirst().code(),
                        ResultCode.SUCCESS, "The answer when he had spoken");
                helper.assertTrue(worn.get().has(DataComponents.UNBREAKABLE) && TwohSoulEnergy.get(player) == before - price,
                        "What he wears did not change, or he did not pay " + price + ": " + worn.get());
                then.run();
            });
        }

        private ResultCode press(int row, Operation operation) {
            return press(new TargetRef(TargetKind.CELL, row), operation);
        }

        private ResultCode press(TargetRef target, Operation operation) {
            int answers = scene.author.all(OverwriteChargeV2Payload.class).size();
            scene.author.send(new Arm(nonce, target, operation, -1));
            var all = scene.author.all(OverwriteChargeV2Payload.class);
            scene.helper.assertTrue(all.size() == answers + 1 && all.getLast().results().size() == 1, "Not one answer: " + all);
            return all.getLast().results().getFirst().code();
        }
    }
}
