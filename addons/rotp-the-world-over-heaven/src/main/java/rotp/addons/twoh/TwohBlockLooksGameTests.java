package rotp.addons.twoh;

import static rotp.addons.twoh.TwohPageAnswersGameTests.CROSSHAIR;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentSync;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteOrder.ResultSelection;
import rotp.addons.twoh.TwohOwnWritesGameTests.Online;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.EndProcess;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.block.ChunkLooks;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.mixin.DataStorageAccessor;

/** Another block's picture where a block stands, from the page's own order to what every client is told: all else stays what it was. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockLooksGameTests {
    /** What changes now is told in the next tick at the latest. */
    static final int TOLD = 2;
    private static final String BATCH = "twoh_block_looks";
    private static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    /** The souls in the answer to what is refused. */
    private static final long NO_PRICE = -1;

    private TwohBlockLooksGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aChestThatLooksLikeBedrockIsStillTheChest(GameTestHelper helper) {
        var scene = new Scene(helper);
        var chest = Blocks.CHEST.defaultBlockState();
        scene.put(scene.pos, chest);
        ((Container) scene.level.getBlockEntity(scene.pos)).setItem(4, new ItemStack(Items.DIAMOND, 3));
        long souls = TwohSoulEnergy.get(scene.author.player);
        Runnable isTheChest = () -> helper.assertTrue(scene.level.getBlockState(scene.pos) == chest
                        && ItemStack.matches(((Container) scene.level.getBlockEntity(scene.pos)).getItem(4), new ItemStack(Items.DIAMOND, 3))
                        && TwohSoulEnergy.get(scene.author.player) == souls - 4,
                "It is " + scene.level.getBlockState(scene.pos) + ", paid were " + (souls - TwohSoulEnergy.get(scene.author.player)));
        scene.onceHeHasTheChunk()
                .thenExecute(() -> scene.look(Blocks.BEDROCK, "", 0))
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.seen(scene.pos) == Blocks.BEDROCK.defaultBlockState(), "It is seen as " + scene.seen(scene.pos));
                    isTheChest.run();
                    var page = scene.author.openBook(helper);
                    var rows = page.crosshair().snapshot().states();
                    helper.assertTrue(rows.size() == 1 && rows.getFirst().restorePrice() == 0
                            && rows.getFirst().parameters().result().registryIndex() == BuiltInRegistries.BLOCK.getId(Blocks.BEDROCK),
                            "The page shows " + rows);
                    scene.book.arm(page, "restore_truth", rows.getFirst().index());
                })
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.seen(scene.pos) == null, "Taken back it is seen as " + scene.seen(scene.pos));
                    isTheChest.run();
                })
                .thenSucceed();
    }

    /** The last one hides the ones before. Who comes back is told with the chunk. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aDoorIsOneThingWhateverItLooksLike(GameTestHelper helper) {
        var scene = new Scene(helper);
        BlockPos top = scene.door(scene.pos);
        long souls = TwohSoulEnergy.get(scene.author.player);
        Runnable isTheOtherDoor = () -> {
            for (BlockPos half : List.of(scene.pos, top)) {
                var seen = scene.seen(half);
                helper.assertTrue(seen != null && seen.is(Blocks.BIRCH_DOOR) && seen.getValue(DoorBlock.FACING) == Direction.EAST
                        && (seen.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) == half.equals(top), "The door is seen as " + seen);
            }
        };
        scene.onceHeHasTheChunk()
                .thenExecute(() -> scene.look(Blocks.GLASS, "", 0))
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.seen(scene.pos) == GLASS && scene.seen(top) == GLASS,
                            "The door is seen as " + scene.seen(scene.pos) + " and " + scene.seen(top));
                    scene.look(Blocks.RED_BED, "", 0);
                })
                .thenExecuteAfter(TOLD, () -> {
                    var foot = scene.seen(scene.pos);
                    var over = scene.seen(top);
                    helper.assertTrue(foot != null && foot.is(Blocks.RED_BED) && foot.getValue(BedBlock.PART) == BedPart.FOOT
                            && over != null && over.isAir(), "The door is seen as " + foot + " and " + over);
                    scene.look(Blocks.BIRCH_DOOR, "", 0);
                })
                .thenExecuteAfter(TOLD, () -> {
                    isTheOtherDoor.run();
                    helper.assertValueEqual(souls - TwohSoulEnergy.get(scene.author.player), 12L, "Souls paid for three looks");
                    helper.assertValueEqual(TwohOverwriteView.authored(scene.author.player).size(), 1, "Looks on his list");
                    scene.author.logout();
                    scene.author.login();
                    helper.assertTrue(scene.toldHim(scene.pos) == null, "He knows of it before he has the chunk");
                })
                .thenWaitUntil(scene::hasTheChunk)
                .thenExecute(isTheOtherDoor)
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anAreaCostsOneSoulForEveryFurtherThing(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cells = scene.area();
        var water = scene.pos.north();
        long souls = TwohSoulEnergy.get(scene.author.player);
        scene.onceHeHasTheChunk()
                .thenExecute(() -> scene.look(Blocks.GLASS, "cube1", 0))
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(cells.stream().allMatch(cell -> scene.seen(cell) == GLASS) && scene.seen(water) == null,
                            "The area is seen as " + cells.stream().map(scene::seen).toList() + ", its water as " + scene.seen(water));
                    helper.assertValueEqual(souls - TwohSoulEnergy.get(scene.author.player), 27L, "Souls paid");
                    var rows = TwohOverwriteView.authored(scene.author.player);
                    helper.assertValueEqual(rows.size(), 1, "Looks on his list");
                    scene.author.send(new EndProcess(rows.getFirst().id()));
                })
                .thenExecuteAfter(TOLD, () -> helper.assertTrue(cells.stream().allMatch(cell -> scene.seen(cell) == null),
                        "Taken back the area is seen as " + cells.stream().map(scene::seen).toList()))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aLookStaysWithItsPlaceUntilThatIsEmptied(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.put(scene.pos, Blocks.GRASS_BLOCK.defaultBlockState());
        scene.onceHeHasTheChunk()
                .thenExecute(() -> scene.look(Blocks.GLASS, "", 0))
                .thenExecuteAfter(TOLD, () -> scene.put(scene.pos, Blocks.DIRT.defaultBlockState()))
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.seen(scene.pos) == GLASS, "The grass that is earth now is seen as " + scene.seen(scene.pos));
                    scene.write(form(Blocks.STONE, "", FormAnswers.NONE));
                })
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.STONE) && scene.seen(scene.pos) == null,
                            "The stone he made of it is seen as " + scene.seen(scene.pos));
                    scene.author.send(new EndProcess(TwohOverwriteView.authored(scene.author.player).getFirst().id()));
                })
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.DIRT) && scene.seen(scene.pos) == GLASS,
                            "The earth that is back is seen as " + scene.seen(scene.pos));
                    helper.assertTrue(scene.author.player.gameMode.destroyBlock(scene.pos), "He could not dig it up");
                    scene.put(scene.pos, Blocks.DIRT.defaultBlockState());
                })
                .thenExecuteAfter(TOLD, () -> helper.assertTrue(scene.seen(scene.pos) == null
                                && TwohOverwriteView.authored(scene.author.player).isEmpty(), "New earth is seen as " + scene.seen(scene.pos)))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aPistonKeepsItsLookWhileItWorks(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.put(scene.pos, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP));
        scene.onceHeHasTheChunk()
                .thenExecute(() -> {
                    scene.look(Blocks.GLASS, "", 0);
                    scene.put(scene.pos.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(scene.level.getBlockState(scene.pos.above()).is(Blocks.PISTON_HEAD), "It is not out"))
                .thenExecute(() -> scene.put(scene.pos.north(), Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(1, () -> helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.MOVING_PISTON), "It does not draw in"))
                .thenWaitUntil(() -> helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.PISTON), "It is not in"))
                .thenExecuteAfter(TOLD, () -> helper.assertTrue(scene.seen(scene.pos) == GLASS, "It is seen as " + scene.seen(scene.pos)))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aLookEndsWithItsTime(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.onceHeHasTheChunk()
                .thenExecute(() -> scene.look(Blocks.GLASS, "", 1))
                .thenExecuteAfter(TOLD, () -> helper.assertTrue(scene.seen(scene.pos) == GLASS, "It is seen as " + scene.seen(scene.pos)))
                .thenExecuteAfter(TwohTimedFormsGameTests.A_SECOND, () -> helper.assertTrue(scene.seen(scene.pos) == null
                        && TwohOverwriteView.authored(scene.author.player).isEmpty(), "After its time it is seen as " + scene.seen(scene.pos)))
                .thenSucceed();
    }

    /** What is seen is kept with the world and not by the chunk. Whether it is seen at all hangs on the add-on's switch. */
    @GameTest(template = "empty", batch = BATCH + "_restart", timeoutTicks = 400)
    public static void aLookIsThereAgainAfterARestart(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        var far = new ChunkPos(scene.pos.east(400));
        var door = far.getMiddleBlockPosition(scene.pos.getY());
        Vec3 home = author.position();
        level.setChunkForced(far.x, far.z, true);
        scene.author.onClose(() -> level.setChunkForced(far.x, far.z, false));
        BlockPos top = scene.door(door);
        author.moveTo(Vec3.atBottomCenterOf(door.west(4)));
        TwohBlockUndoGameTests.faceBlock(helper, author, door);
        scene.look(Blocks.BIRCH_DOOR, "", 3600);
        long end = BlockOverwrites.restorable(author, door).getFirst().end();
        author.moveTo(home);
        TwohBlockUndoGameTests.faceBlock(helper, author, scene.pos);
        level.setChunkForced(far.x, far.z, false);
        boolean enforcing = TwohConfig.disabledKeepsEnforcing();
        scene.author.onClose(() -> {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            TwohConfig.DISABLED_KEEPS_ENFORCING.set(enforcing);
        });
        Runnable isTheOtherDoor = () -> {
            var lower = shown(level.getChunk(far.x, far.z), door);
            var upper = shown(level.getChunk(far.x, far.z), top);
            helper.assertTrue(lower != null && lower.is(Blocks.BIRCH_DOOR) && lower.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                            && upper != null && upper.is(Blocks.BIRCH_DOOR) && upper.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER,
                    "The door is seen as " + lower + " and " + upper);
        };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.getChunkSource().getChunkNow(far.x, far.z) == null, "The place stays loaded"))
                .thenExecute(() -> {
                    level.getDataStorage().save();
                    IOUtilities.waitUntilIOWorkerComplete();
                    helper.assertTrue(((DataStorageAccessor) level.getDataStorage()).rotpTwoh$cache().remove("rotp_twoh_block_overwrites") != null,
                            "What is written on blocks was not in memory");
                    isTheOtherDoor.run();
                    var written = BlockOverwrites.list(level, author.getUUID(), null);
                    helper.assertTrue(written.size() == 1 && written.getFirst().count() == 1 && written.getFirst().look() == Blocks.BIRCH_DOOR,
                            "On his list are " + written);
                    level.setChunkForced(far.x, far.z, true);
                    TwohConfig.DISABLED_KEEPS_ENFORCING.set(false);
                    TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
                    TwohSwitch.refresh(level.getServer());
                })
                .thenExecuteAfter(TOLD, () -> {
                    helper.assertTrue(ChunkLooks.in(level.getChunk(far.x, far.z)).isEmpty(), "It is seen while the add-on is switched off");
                    TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
                    TwohSwitch.refresh(level.getServer());
                })
                .thenExecuteAfter(TOLD, () -> {
                    isTheOtherDoor.run();
                    author.moveTo(Vec3.atBottomCenterOf(door.west(4)));
                    helper.assertValueEqual(BlockOverwrites.restorable(author, door).getFirst().end(), end, "The end of its time");
                    author.moveTo(home);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_prices")
    public static void itCostsTheSameWhateverTheBlockIsAndWhateverItShows(GameTestHelper helper) {
        var scene = new TwohPageAnswersGameTests.Scene(helper);
        scene.place(Blocks.OBSIDIAN);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            carries(scene);
            answered(scene, look(Blocks.GLASS, "", 0), Code.CORPSE_PART_REQUIRED, NO_PRICE);
            carries(scene, "spine");
            answered(scene, look(Blocks.GLASS, "cube1", 0), Code.CORPSE_SPINE_AND_THREE_REQUIRED, NO_PRICE);
        }
        carries(scene, "spine");
        answered(scene, look(Blocks.BEDROCK, "", 0), Code.OK, 4);
        answered(scene, look(Blocks.GLASS, "", 60), Code.OK, 1);
        answered(scene, look(Blocks.OBSIDIAN, "", 0), Code.ALREADY_EXISTS, NO_PRICE);
        answered(scene, look(Blocks.BARRIER, "", 0), Code.FORM_FORBIDDEN, NO_PRICE);
        scene.place(Blocks.WATER);
        answered(scene, look(Blocks.GLASS, "", 0), Code.WRONG_TARGET, NO_PRICE);
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------- orders
    /** @param seconds 0 = until it is undone */
    static TwohOverwriteOrder look(Block shown, String shape, int seconds) {
        return form(shown, shape, new FormAnswers(seconds, false, true, false));
    }

    private static TwohOverwriteOrder form(Block block, String shape, FormAnswers answers) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, shape, "", false, null,
                new ResultSelection(FormKind.BLOCK, BuiltInRegistries.BLOCK.getKey(block), 1, answers));
    }

    private static void carries(TwohPageAnswersGameTests.Scene scene, String... parts) {
        TwohBodyScaleGameTests.hold(scene.player, Arrays.stream(parts).map(TwohCorpseLimits::part).collect(Collectors.toSet()));
    }

    /** What the page is told before he presses. */
    private static void answered(TwohPageAnswersGameTests.Scene scene, TwohOverwriteOrder look, Code code, long souls) {
        var quote = scene.quotes(scene.open(), List.of(new OverwriteQuotes.Selection(CROSSHAIR, look.wire(-1)))).getFirst();
        scene.helper.assertTrue(quote.status() == code && quote.souls() == souls,
                look.result() + " as " + look.shape() + " is quoted at " + quote + ", not " + code + " " + souls);
    }

    // ---------------------------------------------------------------------------------------------- what is seen
    /** What is drawn in this cell instead of its block; null when that is seen itself. */
    static @Nullable BlockState shown(LevelChunk chunk, BlockPos cell) {
        var look = ChunkLooks.in(chunk).at(cell);
        return look == null || !look.isOn(chunk.getBlockState(cell)) ? null : look.shown();
    }

    /** A block in front of his Stand, and what his client is told of it. */
    static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final TwohBlockUndoGameTests.Scene book;
        final Online author;
        final BlockPos pos;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            book = new TwohBlockUndoGameTests.Scene(helper);
            author = book.author;
            pos = book.pos;
            book.equip(author);
        }

        /** An ordinary change of a block; it goes with the test. */
        void put(BlockPos cell, BlockState state) {
            author.onClose(() -> level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState()));
            level.setBlockAndUpdate(cell, state);
        }

        /** A door that looks east, on a stone. Gives the cell of its upper half. */
        BlockPos door(BlockPos foot) {
            var lower = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
                    .setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT);
            put(foot.below(), Blocks.STONE.defaultBlockState());
            put(foot, lower);
            put(foot.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            return foot.above();
        }

        /** Twenty-seven cells: the western one is air, the northern one water, two are a door. Gives those that can look different. */
        List<BlockPos> area() {
            var water = pos.north();
            var cells = BlockPos.betweenClosedStream(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).map(BlockPos::immutable)
                    .filter(cell -> !cell.equals(pos.west()) && !cell.equals(water)).toList();
            for (BlockPos cell : cells) put(cell, Blocks.STONE.defaultBlockState());
            put(water.north(), Blocks.STONE.defaultBlockState());
            put(water, Blocks.WATER.defaultBlockState());
            door(pos.south());
            return cells;
        }

        GameTestSequence onceHeHasTheChunk() {
            return helper.startSequence().thenWaitUntil(this::hasTheChunk);
        }

        void hasTheChunk() {
            // As a client does. Without it he is sent no more than what lies around the place of his login.
            author.player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
            helper.assertTrue(level.getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false).contains(author.player),
                    "He does not have the chunk yet");
        }

        void look(Block shown, String shape, int seconds) {
            write(TwohBlockLooksGameTests.look(shown, shape, seconds));
        }

        void write(TwohOverwriteOrder order) {
            Operation pressed = order.wire(-1);
            book.arm(author.openBook(helper), pressed);
            var end = author.last(OverwriteChargeV2Payload.class);
            helper.assertTrue(end != null && end.results().size() == 1 && end.results().getFirst().code() == ResultCode.SUCCESS,
                    order.result() + " was answered with " + end);
        }

        /** What everybody sees in this cell. */
        @Nullable BlockState seen(BlockPos cell) {
            var seen = shown(level.getChunkAt(cell), cell);
            helper.assertTrue(seen == toldHim(cell), "At " + cell + " he sees " + toldHim(cell) + ", not " + seen);
            return seen;
        }

        /** What his client makes of all that it was sent of this chunk. */
        @Nullable BlockState toldHim(BlockPos cell) {
            var chunk = new LevelChunk(level, new ChunkPos(cell));
            for (var told : author.all(SyncAttachmentsPayload.class)) {
                if (told.target() instanceof SyncAttachmentsPayload.ChunkTarget target && target.pos().equals(chunk.getPos())) {
                    AttachmentSync.receiveSyncedDataAttachments(chunk.getAttachmentHolder(), level.registryAccess(), told.types(),
                            told.syncPayload());
                }
            }
            var look = ChunkLooks.in(chunk).at(cell);
            return look == null ? null : look.shown();
        }
    }
}
