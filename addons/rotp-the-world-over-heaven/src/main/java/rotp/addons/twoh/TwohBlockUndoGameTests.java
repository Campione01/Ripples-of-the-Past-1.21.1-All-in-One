package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteOrder.ResultSelection;
import rotp.addons.twoh.TwohOwnWritesGameTests.Online;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.StateRow;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Shape;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Undoing one of several overwrites on a block from the page that shows them. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockUndoGameTests {
    private static final String BATCH = "twoh_block_undo";

    private TwohBlockUndoGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void undoOnABlockTakesTheRowHePressed(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.write("block_stasis");
        var page = scene.author.openBook(helper);
        var states = page.crosshair().snapshot().states();
        helper.assertTrue(states.size() == 1 && named(states.getFirst(), "block_stasis"),
                "The book does not show the block's one overwrite: " + states);
        // The later write stands before the shown one in the store's own order.
        scene.arm(page, "block_fireproof", -1);
        helper.assertValueEqual(scene.written(), List.of("block_fireproof", "block_stasis"), "Overwrites on the block");
        scene.arm(page, "restore_truth", states.getFirst().index());
        helper.assertValueEqual(scene.written(), List.of("block_fireproof"), "Undoing the row shown for the stasis left");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void thePageShowsWhatHeJustWroteOnTheBlock(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.author.openBook(helper);
        scene.arm(page, "block_stasis", -1);
        var states = scene.author.last(OverwritePageUpdatePayload.class).crosshair().states();
        helper.assertTrue(states.size() == 1 && named(states.getFirst(), "block_stasis"),
                "The open page did not learn of the new overwrite: " + states);
        scene.arm(page, "restore_truth", states.getFirst().index());
        helper.assertTrue(scene.written().isEmpty() && scene.author.last(OverwritePageUpdatePayload.class).crosshair()
                .states().isEmpty(), "The row the open page learned of did not undo its overwrite: " + scene.written());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHardenedBlockLetsItsAuthorUndo(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.write("block_fireproof");
        scene.write("block_harden");
        helper.assertValueEqual(scene.written(), List.of("block_harden", "block_fireproof"), "Overwrites on the block");
        var page = scene.author.openBook(helper);
        var hardened = page.crosshair().snapshot().states().stream().filter(row -> named(row, "block_harden"))
                .findFirst().orElseThrow();
        scene.arm(page, "restore_truth", hardened.index());
        helper.assertValueEqual(scene.written(), List.of("block_fireproof"), "Undoing the hardening left");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHardenedBlockTakesItsAuthorsNextWrite(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        scene.write("block_harden");
        scene.write("block_fireproof");
        helper.assertValueEqual(scene.written(), List.of("block_harden", "block_fireproof"), "Overwrites on the block he hardened");
        long souls = TwohSoulEnergy.get(player);
        var row = TwohOverwriteView.authored(player).stream().filter(shown -> shown.operation().getPath().equals("block_harden"))
                .findFirst().orElseThrow();
        scene.author.send(new OverwriteClientPayloads.EndProcess(row.id()));
        helper.assertValueEqual(scene.written(), List.of("block_fireproof"), "Undoing the hardening from his list left");
        helper.assertValueEqual(TwohSoulEnergy.get(player), souls, "Souls after the undo");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHardenedBlockIsReshapedAndErasedByItsAuthor(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        scene.equip(scene.author);
        scene.write("block_harden");
        helper.assertFalse(player.gameMode.destroyBlock(scene.pos), "His own hand broke the block he hardened");
        scene.arm(scene.author.openBook(helper), stone());
        helper.assertTrue(helper.getLevel().getBlockState(scene.pos).is(Blocks.STONE), "He could not reshape the block he hardened: "
                + scene.author.last(OverwriteChargeV2Payload.class));
        scene.write("block_harden");
        scene.write("erase");
        helper.assertTrue(helper.getLevel().isEmptyBlock(scene.pos), "He could not erase the block he hardened: "
                + scene.author.last(OverwriteChargeV2Payload.class));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hisFistsEraseWhatHeHardened(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.equip(scene.author);
        scene.write("block_harden");
        helper.assertValueEqual(TwohFistErasure.start(scene.author.player), TwohFistErasure.Start.STARTED, "Starting the fists");
        helper.assertTrue(TwohFistErasure.blockHit(PowerClass.STAND.attachGet(scene.author.player).getSummonedStandEntity(), scene.pos)
                && helper.getLevel().isEmptyBlock(scene.pos), "His erasing fists stopped at the block he hardened");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void nobodyElseWritesOnAHardenedBlock(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.write("block_harden");
        helper.assertValueEqual(scene.written(), List.of("block_harden"), "Overwrites on the block");
        scene.author.logout();
        var other = new Online(helper);
        scene.equip(other);
        faceBlock(helper, other.player, scene.pos);
        for (var write : List.of(operation("block_fireproof", -1), stone(), operation("erase", -1))) {
            var page = other.openBook(helper);
            helper.assertTrue(page.crosshair().present(), "The other one's book does not show the block");
            other.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.CROSSHAIR, -1), write, -1));
            var answer = other.last(OverwriteChargeV2Payload.class);
            helper.assertTrue(answer != null && answer.results().stream().noneMatch(result -> result.code() == ResultCode.SUCCESS),
                    "Another one wrote on the hardened block: " + answer);
        }
        TwohFistErasure.start(other.player);
        TwohFistErasure.blockHit(PowerClass.STAND.attachGet(other.player).getSummonedStandEntity(), scene.pos);
        helper.assertTrue(helper.getLevel().getBlockState(scene.pos).is(Blocks.WHITE_WOOL), "Another one's fists took the hardened block");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anUnbreakableChestCostsNoLessThanALockedOne(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        helper.getLevel().setBlockAndUpdate(scene.pos, Blocks.CHEST.defaultBlockState());
        long full = TwohSoulEnergy.get(player);
        scene.write("block_lock");
        long locked = TwohSoulEnergy.get(player);
        scene.write("block_harden");
        long lock = full - locked;
        long unbreakable = locked - TwohSoulEnergy.get(player);
        helper.assertValueEqual(scene.written(), List.of("block_harden", "block_lock"), "Overwrites on the chest");
        helper.assertTrue(lock > 0 && unbreakable >= lock, "Locking the chest cost " + lock + ", making it unbreakable " + unbreakable);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aChestInAPatchIsPaidInFullWhicheverBlockHePointsAt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        var level = helper.getLevel();
        // Every block of so small a cube touches every other one, so the patch is the same around each.
        var patch = BlockPos.betweenClosedStream(scene.pos, scene.pos.offset(1, 1, 1)).map(BlockPos::immutable).toList();
        scene.author.onClose(() -> patch.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())));
        patch.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
        level.setBlockAndUpdate(scene.pos, Blocks.CHEST.defaultBlockState());
        var one = operation("block_harden", -1);
        int cube = OverwriteDefinitions.current().operation(one.operationIndex()).shapes().indexOf(Shape.CUBE1);
        var area = new Operation(one.operationIndex(), one.targetMode(), 0, cube, -1, false, null, -1);
        for (var pointed : List.of(scene.pos, scene.pos.south())) {
            faceBlock(helper, player, pointed);
            long souls = TwohSoulEnergy.get(player);
            scene.arm(scene.author.openBook(helper), area);
            helper.assertTrue(patch.stream().allMatch(pos -> BlockOverwrites.unbreakable(level, pos)),
                    "The patch around " + pointed + " is not all unbreakable");
            // The chest 80 x 1.125 = 90, each of the seven stones 3 x 0.875.
            helper.assertValueEqual(souls - TwohSoulEnergy.get(player), 109L, "Souls for the patch around " + pointed);
            var write = BlockOverwrites.restorable(player, pointed).getFirst();
            helper.assertTrue(BlockOverwrites.restore(player, pointed, write.id()), "The patch could not be undone");
        }
        helper.succeed();
    }

    private static boolean named(StateRow row, String name) {
        return row.operation().equals(TheWorldOverHeavenAddon.id(name));
    }

    static Operation operation(String name, int record) {
        int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(name));
        if (index < 0) throw new AssertionError(name + " is missing from the catalogue");
        return new Operation(index, TargetMode.CROSSHAIR, 0, -1, -1, false, null, record);
    }

    private static Operation stone() {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "", "", false, null,
                new ResultSelection(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("stone"), 1)).wire(-1);
    }

    static StandEntity faceBlock(GameTestHelper helper, ServerPlayer player, BlockPos target) {
        var stand = PowerClass.STAND.attachGet(player).getSummonedStandEntity();
        helper.assertTrue(stand != null, "The fixture has no Stand entity");
        stand.setManuallyControlled(true);
        Vec3 eye = Vec3.atCenterOf(target).add(-0.5 - 1 - stand.getBbWidth() / 2, -0.3, 0);
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
        return stand;
    }

    /** A wool block within the Stand's reach, written on through the book. */
    static final class Scene {
        final GameTestHelper helper;
        final BlockPos pos;
        final Online author;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            pos = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            author = new Online(helper);
            var level = helper.getLevel();
            author.onClose(() -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            level.setBlockAndUpdate(pos, Blocks.WHITE_WOOL.defaultBlockState());
            faceBlock(helper, author.player, pos);
        }

        /** All a writer needs to erase and to reshape into stone. */
        void equip(Online writer) {
            TwohOwnWritesGameTests.hold(writer.player, CorpsePower.allPartIds());
            TwohSoulEnergy.set(writer.player, 100_000);
            TwohOwnedItems.add(writer.player, Items.STONE);
        }

        void write(String name) {
            arm(author.openBook(helper), name, -1);
        }

        void arm(OverwritePagePayload page, String name, int record) {
            arm(page, operation(name, record));
        }

        void arm(OverwritePagePayload page, Operation operation) {
            author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.CROSSHAIR, -1), operation, -1));
        }

        List<String> written() {
            return BlockOverwrites.restorable(author.player, pos).stream().map(write -> write.operation().getPath()).toList();
        }
    }
}
