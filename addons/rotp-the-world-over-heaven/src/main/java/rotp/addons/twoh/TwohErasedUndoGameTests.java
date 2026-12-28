package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOwnWritesGameTests.Online;
import rotp.addons.twoh.TwohOverwriteOrder.ResultSelection;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteQuotes.Selection;
import rotp.addons.twoh.net.OverwriteWire.AuthoredState;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.undo.UndoFixtures;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.image.Sampler;

/** What he erased or reshaped comes back from his list: all it held included, free, at once, wherever he stands. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohErasedUndoGameTests {
    /** Each test alone: they look around further than the places of two tests lie apart. */
    private static final String BATCH = "twoh_erased_undo";
    private static final String MOVED = "gui.rotp_twoh.external.moved";
    private static final String OCCUPIED = "gui.rotp_twoh.external.occupied";
    private static final String RUNNING = "gui.rotp_twoh.external.running";
    private static final int SILENT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private TwohErasedUndoGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_page")
    public static void thePageTellsHowMuchGoesWithAWrite(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        var other = scene.pos.above();
        for (var cell : List.of(scene.pos, other)) {
            scene.level.setBlockAndUpdate(cell, chest(ChestType.SINGLE));
            scene.fill(cell);
        }
        var target = new TargetRef(TargetKind.CROSSHAIR, -1);
        var page = scene.author.openBook(helper);
        scene.author.send(new OverwriteQuotes.Request(page.nonce(), 1, List.of(new Selection(target, erase()),
                new Selection(target, form(FormKind.BLOCK, "stone")), new Selection(target, cube()))));
        var quotes = scene.author.last(OverwriteQuotes.Reply.class).quotes();
        helper.assertTrue(quotes.stream().allMatch(quote -> quote.status() == Code.OK), "Not priced: " + quotes);
        helper.assertValueEqual(quotes.stream().map(quote -> quote.detail() == null ? null : quote.detail().label()).toList(),
                Stream.of(9, 9, 18).map(items -> new Label("gui.rotp_twoh.page.contents", List.of("" + items))).toList(),
                "What the page says about the contents of one chest, and of both in a cube");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_chest")
    public static void anErasedChestDropsNothingAndComesBackFull(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos), "The chest was not erased");
        var row = scene.row("erase");
        helper.assertValueEqual(row.place(), GlobalPos.of(scene.level.dimension(), scene.pos), "The place on his list");
        scene.author.player.moveTo(scene.pos.getCenter().add(0, 90, 0));
        scene.undo(row);
        scene.assertFull(scene.pos);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_forms")
    public static void aReshapedChestComesBackAndWhatItBecameGoes(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        TwohOwnedItems.add(scene.author.player, Items.DIAMOND);
        var forms = List.of(form(FormKind.BLOCK, "stone"), form(FormKind.ITEM, "diamond"),
                form(FormKind.ENTITY, "armor_stand"), form(FormKind.ENTITY, "cow"));
        for (var form : forms) {
            scene.place(chest(ChestType.SINGLE));
            scene.fill(scene.pos);
            scene.write(form);
            helper.assertTrue(!scene.level.getBlockState(scene.pos).is(Blocks.CHEST), "The chest was not reshaped: " + form);
            helper.assertTrue(form.result().kind() != FormKind.ENTITY || !scene.things().isEmpty(), "Nothing was made: " + form);
            UndoFixtures.restart(scene.level);
            scene.undo(scene.row("form"));
            scene.assertFull(scene.pos);
            helper.assertTrue(scene.things().isEmpty(), "What the chest became is still there: " + scene.things());
            scene.assertUndone();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_things")
    public static void erasedThingsComeBackWithAllTheyHeld(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cart = new MinecartChest(EntityType.CHEST_MINECART, scene.level);
        cart.setItem(3, scene.sword.copy());
        cart.setItem(5, new ItemStack(Items.COAL, 8));
        var arrow = new Arrow(EntityType.ARROW, scene.level);
        for (var thing : List.of(new ItemEntity(scene.level, 0, 0, 0, scene.sword.copy(), 0, 0, 0), cart, arrow)) {
            scene.bring(thing);
            var place = thing.position();
            scene.write(erase());
            helper.assertTrue(thing.isRemoved() && scene.things().isEmpty(), "Left of the erased thing: " + scene.things());
            UndoFixtures.restart(scene.level);
            scene.undo(scene.row("erase"));
            var back = scene.level.getEntity(thing.getUUID());
            helper.assertTrue(back != null && back != thing && back.getType() == thing.getType() && back.position().equals(place),
                    "The erased thing did not come back to its place: " + back);
            helper.assertTrue(!(back instanceof ItemEntity drop) || ItemStack.matches(drop.getItem(), scene.sword),
                    "The erased drop came back as something else");
            helper.assertTrue(!(back instanceof Container held) || ItemStack.matches(held.getItem(3), scene.sword)
                    && held.getItem(5).getCount() == 8, "The erased minecart came back without what it held");
            scene.assertUndone();
            remove(back);
        }
        helper.succeed();
    }

    /** The boat and the cow stand for those of another mod with a fault of its own. */
    @GameTest(template = "empty", batch = BATCH + "_unsaved")
    public static void whatCannotBeSavedComesBackAsItWas(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        TwohSoulEnergy.grantAscension(author);
        for (boolean restarted : List.of(false, true)) {
            var boat = new ChestBoat(EntityType.CHEST_BOAT, level) {
                @Override
                protected void addAdditionalSaveData(CompoundTag tag) {
                    throw new IllegalStateException("This boat cannot be saved");
                }
            };
            boat.setItem(3, scene.sword.copy());
            scene.bring(boat);
            scene.write(erase());
            helper.assertTrue(boat.isRemoved() && scene.things().isEmpty(), "Left of the erased boat: " + scene.things());
            if (restarted) UndoFixtures.restart(level);
            scene.undo(scene.row("erase"));
            var boatAgain = level.getEntity(boat.getUUID());
            helper.assertTrue(boatAgain instanceof Container held && (boatAgain == boat) != restarted
                    && ItemStack.matches(held.getItem(3), scene.sword) && scene.drops().isEmpty(),
                    "The boat did not come back with all it held, restarted=" + restarted + ": " + boatAgain + ", " + scene.drops());
            remove(boatAgain);

            level.setBlockAndUpdate(scene.pos.below(), Blocks.STONE.defaultBlockState());
            for (boolean asBlock : List.of(false, true)) {
                var cow = new Cow(EntityType.COW, level) {
                    @Override
                    public void addAdditionalSaveData(CompoundTag tag) {
                        throw new IllegalStateException("This cow cannot be saved");
                    }
                };
                cow.moveTo(Vec3.atBottomCenterOf(scene.pos));
                cow.setNoGravity(true);
                TwohTestIsolation.of(helper).guard(cow);
                helper.assertTrue(level.addFreshEntity(cow), "Could not spawn the fixture's cow");
                cow.setHealth(7);
                cow.addEffect(new MobEffectInstance(MobEffects.GLOWING, 2_000));
                var form = asBlock ? ConversionService.convert(author, cow, ConversionResult.block(Blocks.OAK_LOG.defaultBlockState()),
                        100, null, () -> true) : null;
                helper.assertTrue((asBlock ? form.success() : DisplacedPlayers.erase(author, cow, 600)) && cow.isRemoved(),
                        "The cow was not written away, asBlock=" + asBlock + ": " + form);
                if (restarted) UndoFixtures.restart(level);
                boolean undone = asBlock ? ConversionService.restore(author, form.recordId(), () -> true).success()
                        : DisplacedPlayers.restore(author, DisplacedPlayers.rows(author).getFirst().id());
                var cowAgain = level.getEntity(cow.getUUID());
                helper.assertTrue(undone && cowAgain instanceof Cow back && (back == cow) != restarted && back.isAlive()
                        && back.getHealth() == 7 && back.hasEffect(MobEffects.GLOWING) && level.isEmptyBlock(scene.pos),
                        "The cow did not come back as it was, asBlock=" + asBlock + ", restarted=" + restarted + ": " + cowAgain);
                cowAgain.discard();
            }
            level.setBlockAndUpdate(scene.pos.below(), Blocks.AIR.defaultBlockState());
            scene.assertUndone();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_area")
    public static void theThingsAnAreaTookAreOneRowAndComeBackTogether(GameTestHelper helper) {
        var scene = new Scene(helper);
        var arrow = new Arrow(EntityType.ARROW, scene.level);
        var drop = new ItemEntity(scene.level, 0, 0, 0, scene.sword.copy(), 0, 0, 0);
        scene.bring(arrow);
        scene.bring(drop);
        drop.setPos(arrow.position().add(0, 0, 2));
        var places = Stream.of(arrow, drop).map(Entity::position).toList();
        scene.write(TargetKind.CROSSHAIR, new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("erase"), TargetMode.CROSSHAIR, 0,
                "sphere4", "", false, null).wire(-1), 2);
        helper.assertTrue(scene.things().isEmpty(), "Left of what the area took: " + scene.things());
        scene.undo(scene.row("erase"));
        var back = Stream.of(arrow, drop).map(thing -> scene.level.getEntity(thing.getUUID())).toList();
        helper.assertTrue(back.stream().allMatch(Objects::nonNull) && back.stream().map(Entity::position).toList().equals(places)
                && back.getLast() instanceof ItemEntity item && ItemStack.matches(item.getItem(), scene.sword),
                "The arrow and the drop did not come back to their places: " + back);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_drop")
    public static void aDropMadeIntoABlockGoesBackToOneItem(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        var drop = new ItemEntity(scene.level, 0, 0, 0, new ItemStack(Items.COAL, 3), 0, 0, 0);
        scene.bring(drop);
        var cell = drop.blockPosition();
        scene.write(form(FormKind.BLOCK, "stone"));
        helper.assertTrue(scene.level.getBlockState(cell).is(Blocks.STONE) && drop.getItem().getCount() == 2,
                "The fixture's drop did not become a block");
        scene.undo(scene.row("form"));
        int coal = scene.drops().stream().filter(item -> item.getItem().is(Items.COAL)).mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(scene.level.isEmptyBlock(cell) && coal == 3, "The coal is not back, or the block stayed: " + scene.things());
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_made")
    public static void whatHeMadeOutOfNothingIsHisToTakeBackUntilSomebodyHasIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.DIAMOND);
        scene.level.setBlockAndUpdate(scene.pos.east(), Blocks.OAK_LOG.defaultBlockState());
        var diamond = form(TargetMode.CROSSHAIR_FRONT, "", FormKind.ITEM, "diamond");
        scene.write(TargetKind.CROSSHAIR_FRONT, diamond);
        var row = scene.row("form");
        helper.assertValueEqual(row.target(), new ItemStack(Items.DIAMOND).getHoverName(), "The name of a thing made out of nothing");
        scene.undo(row);
        helper.assertTrue(scene.things().isEmpty(), "Left of what he made: " + scene.things());
        scene.assertUndone();

        scene.write(TargetKind.CROSSHAIR_FRONT, diamond);
        scene.row("form");
        var made = scene.drops().getFirst();
        made.setNoPickUpDelay();
        made.playerTouch(scene.author.player);
        helper.assertTrue(made.isRemoved(), "The fixture could not pick up the diamond");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_taken")
    public static void whatWasBuiltSinceStaysAndAContainerGoesBesideIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE.defaultBlockState());
        scene.write(erase());
        scene.place(Blocks.GOLD_BLOCK.defaultBlockState());
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.GOLD_BLOCK), "The undo replaced what was built since");
        helper.assertTrue(scene.author.told("gui.rotp_twoh.external.kept"), "He was not told that the block stays away");
        scene.assertUndone();

        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        scene.place(Blocks.GOLD_BLOCK.defaultBlockState());
        helper.assertFalse(scene.author.told(MOVED), "Told of a move before there was one");
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.GOLD_BLOCK), "The chest replaced what was built since");
        scene.assertFull(scene.only(Blocks.CHEST));
        helper.assertTrue(scene.author.told(MOVED), "He was not told where the chest went");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_aged")
    public static void whatHisBlocksTurnIntoByThemselvesIsStillHis(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        for (var item : List.of(Items.GRASS_BLOCK, Items.TUBE_CORAL_BLOCK, Items.COPPER_BLOCK, Items.DIRT)) {
            TwohOwnedItems.add(scene.author.player, item);
        }
        scene.place(Blocks.IRON_BLOCK.defaultBlockState());
        helper.startSequence()
                .thenExecute(() -> {
                    scene.write(form(FormKind.BLOCK, "grass_block"));
                    level.setBlockAndUpdate(scene.pos.above(), Blocks.STONE.defaultBlockState());
                    level.getBlockState(scene.pos).randomTick(level, scene.pos, level.random);
                    scene.assertHolds(Blocks.DIRT, "after the fixture's grass died");
                    scene.undo(scene.row("form"));
                    scene.assertHolds(Blocks.IRON_BLOCK, "after the undo of grass that died");
                    scene.assertUndone();

                    scene.write(form(FormKind.BLOCK, "tube_coral_block"));
                    level.getBlockState(scene.pos).tick(level, scene.pos, level.random);
                    scene.assertHolds(Blocks.DEAD_TUBE_CORAL_BLOCK, "after the fixture's coral died");
                    scene.undo(scene.row("form"));
                    scene.assertHolds(Blocks.IRON_BLOCK, "after the undo of coral that died");
                    scene.assertUndone();
                })
                .thenExecuteAfter(21, () -> {
                    scene.write(form(FormKind.BLOCK, "copper_block"));
                    level.setBlockAndUpdate(scene.pos, Blocks.WEATHERED_COPPER.defaultBlockState());
                    scene.write(erase());
                    scene.send(scene.row("form"));
                    scene.undo(scene.row("erase"));
                    scene.assertHolds(Blocks.IRON_BLOCK, "after the undo of copper that weathered beneath a later write");
                    scene.assertUndone();

                    scene.write(form(FormKind.BLOCK, "dirt"));
                    level.setBlockAndUpdate(scene.pos, Blocks.FARMLAND.defaultBlockState());
                    scene.undo(scene.row("form"));
                    scene.assertHolds(Blocks.FARMLAND, "after the undo of dirt that somebody made a field");
                    scene.assertUndone();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_noroom")
    public static void aContainerWithoutAPlaceStaysOnHisList(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        var walls = BlockPos.betweenClosedStream(scene.pos.offset(-8, -8, -8), scene.pos.offset(8, 8, 8)).map(BlockPos::immutable).toList();
        scene.author.onClose(() -> walls.forEach(cell -> scene.level.setBlock(cell, Blocks.AIR.defaultBlockState(), SILENT)));
        walls.forEach(cell -> scene.level.setBlock(cell, Blocks.STONE.defaultBlockState(), SILENT));
        scene.undo(scene.row("erase"));
        var row = scene.row("erase");
        helper.assertTrue(scene.author.told("gui.rotp_twoh.external.no_room") && !row.waiting(),
                "He was not told that the chest has no place, or the undo tries by itself");

        var hole = scene.pos.offset(5, 2, -3);
        scene.level.setBlock(hole, Blocks.AIR.defaultBlockState(), SILENT);
        scene.undo(row);
        scene.assertFull(hole);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_piston", timeoutTicks = 200)
    public static void aBlockWaitsForAPistonThatIsMoving(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE.defaultBlockState());
        scene.write(erase());
        scene.place(Blocks.MOVING_PISTON.defaultBlockState());
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.MOVING_PISTON) && scene.author.told(OCCUPIED),
                "The stone took the place of a moving block, or he was not told that it waits");
        scene.place(Blocks.AIR.defaultBlockState());
        helper.succeedWhen(() -> {
            helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.STONE), "The stone did not come back behind the piston");
            scene.assertUndone();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_occupied", timeoutTicks = 200)
    public static void aBlockWaitsForWhoStandsInItsPlace(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE.defaultBlockState());
        scene.write(erase());
        var pig = scene.living(EntityType.PIG);
        var row = scene.row("erase");
        scene.undo(row);
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.author.told(OCCUPIED),
                "The stone came back around the pig, or he was not told that it waits");
        helper.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.row("erase").waiting(), "The undo does not wait");
                    pig.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.STONE),
                        "The stone did not come back when its place was free"))
                .thenExecute(scene::assertUndone)
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_far", timeoutTicks = 400)
    public static void whatLiesInAnUnloadedPlaceComesBackByItself(GameTestHelper helper) {
        var scene = new Scene(helper);
        UndoFixtures.restart(scene.level);
        var far = new ChunkPos(scene.pos.east(400));
        var chest = far.getMiddleBlockPosition(scene.pos.getY());
        scene.level.setChunkForced(far.x, far.z, true);
        scene.author.onClose(() -> {
            SilentBlocks.set(scene.level, chest, Blocks.AIR.defaultBlockState());
            scene.level.setChunkForced(far.x, far.z, false);
        });
        scene.level.setBlock(chest, chest(ChestType.SINGLE), SILENT);
        scene.fill(chest);
        var run = new WriteRun(scene.author.player, TheWorldOverHeavenAddon.id("erase"), null);
        helper.assertTrue(run.erase(chest), "The fixture could not erase the chest far away");
        run.finish();
        scene.level.setChunkForced(far.x, far.z, false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(scene.level.getChunkSource().getChunkNow(far.x, far.z) == null
                        && UndoFixtures.onDisk(scene.level, far), "The place far away stays loaded, or its records are not saved with it"))
                .thenExecute(() -> {
                    UndoFixtures.crash(scene.level);
                    scene.undo(scene.row("erase"));
                    helper.assertTrue(scene.author.told(RUNNING) && scene.row("erase").waiting(),
                            "He was not told that the undo of an unloaded place goes on");
                })
                .thenWaitUntil(scene::assertUndone)
                .thenExecute(() -> {
                    scene.level.getChunk(far.x, far.z);
                    scene.assertFull(chest);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_large", timeoutTicks = 200)
    public static void aLargeUndoGoesOnWithoutHimAndAfterARestart(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cells = BlockPos.betweenClosedStream(scene.pos.offset(-5, 1, -5), scene.pos.offset(5, 5, 5)).map(BlockPos::immutable).toList();
        var chest = cells.getLast();
        cells.forEach(cell -> scene.level.setBlock(cell, Blocks.DIRT.defaultBlockState(), SILENT));
        scene.level.setBlock(chest, chest(ChestType.SINGLE), SILENT);
        scene.fill(chest);
        var run = new WriteRun(scene.author.player, TheWorldOverHeavenAddon.id("erase"), null);
        cells.forEach(run::erase);
        run.finish();
        helper.assertValueEqual(scene.count(Blocks.DIRT), 0, "The dirt left by the fixture's erasure");
        scene.undo(scene.row("erase"));
        int first = scene.count(Blocks.DIRT);
        helper.assertTrue(first > 0 && first < cells.size() - 1 && scene.author.told(RUNNING),
                "The first tick put back " + first + " of " + cells.size() + ", or he was not told that it goes on");
        scene.author.logout();
        UndoFixtures.restart(scene.level);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(scene.count(Blocks.DIRT), cells.size() - 1, "The dirt back without him"))
                .thenExecute(() -> {
                    scene.assertFull(chest);
                    scene.author.login();
                    scene.assertUndone();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_rewind", timeoutTicks = 100)
    public static void aRewindLeavesWhatHeErasedAndWhatHeTookBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        var cart = new MinecartChest(EntityType.CHEST_MINECART, scene.level);
        cart.setItem(5, scene.sword.copy());
        scene.bring(cart);
        rewind(scene, () -> {
            scene.undo(scene.row("erase"));
            scene.assertFull(scene.pos);
            scene.write(erase());
            helper.assertTrue(cart.isRemoved(), "The fixture did not erase the minecart before the chest");
        }, () -> {
            scene.assertFull(scene.pos);
            helper.assertTrue(scene.level.getEntity(cart.getUUID()) == null, "The rewind brought the erased minecart back");
            scene.undo(scene.row("erase"));
            helper.assertTrue(scene.level.getEntity(cart.getUUID()) instanceof Container back
                    && ItemStack.matches(back.getItem(5), scene.sword), "The minecart erased before the rewind did not come back");
            scene.assertUndone();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_rewind_made", timeoutTicks = 100)
    public static void whatHeMadeGoesWithItsUndoAfterARewindToo(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        TwohOwnedItems.add(player, Items.DIAMOND);
        var cells = List.of(scene.pos, scene.pos.east());
        var made = new ArrayList<ItemEntity>();
        Runnable putAside = () -> {
            var drop = scene.drops().stream().filter(item -> !made.contains(item)).findFirst().orElseThrow();
            drop.setNoGravity(true);
            drop.setPos(Vec3.atCenterOf(scene.pos.north(3).above(2 * made.size())));
            made.add(drop);
        };
        scene.level.setBlockAndUpdate(scene.pos.east(), Blocks.OAK_LOG.defaultBlockState());
        scene.write(TargetKind.CROSSHAIR_FRONT, form(TargetMode.CROSSHAIR_FRONT, "", FormKind.ITEM, "diamond"));
        putAside.run();
        for (var cell : cells) {
            scene.level.setBlockAndUpdate(cell, Blocks.OAK_LOG.defaultBlockState());
            scene.write(form(FormKind.ITEM, "diamond"));
            putAside.run();
        }
        rewind(scene, () -> {
            made.getLast().setNoPickUpDelay();
            made.getLast().playerTouch(player);
            helper.assertTrue(made.getLast().isRemoved(), "The fixture could not pick up the diamond");
        }, () -> {
            // A drop is older than at the mark, so the rewind takes each of them out and adds it again.
            helper.assertTrue(made.stream().allMatch(drop -> drop.isRemoved() && scene.level.getEntity(drop.getUUID()) != null),
                    "The fixture's rewind did not bring the diamonds back: " + scene.things());
            TwohOverwriteView.authored(player).forEach(scene::undo);
            helper.assertTrue(cells.stream().allMatch(cell -> scene.level.getBlockState(cell).is(Blocks.OAK_LOG)),
                    "The logs did not come back");
            helper.assertTrue(scene.things().isEmpty(), "Left of what he made: " + scene.things());
            scene.assertUndone();
        });
    }

    /** Rewinds the whole world to a mark that is set now. {@code since} happens between the two. */
    private static void rewind(Scene scene, Runnable since, Runnable then) {
        var helper = scene.helper;
        var server = scene.level.getServer();
        var opened = WorldHistory.openWholeWorld(server,
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_erased_undo"), null));
        helper.assertTrue(opened.opened(), "The fixture could not open the world's history: " + opened.refusal());
        var history = opened.session();
        scene.author.onClose(history::close);
        var control = scene.pos.above(3);
        var rewind = new RewindTransaction[1];
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(history.state() == HistorySession.State.OPEN
                            && scene.level.getGameTime() > history.markGameTime(), "The fixture's mark is not set yet");
                    since.run();
                    scene.level.setBlockAndUpdate(control, Blocks.GOLD_BLOCK.defaultBlockState());
                    helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
                        rewind[0] = history.prepareRewind(RewindRequest.EVERYTHING.respectingTimeImmunities()
                                .leaving(scene.author.player.getUUID(), scene.stand().getUUID()));
                        rewind[0].run();
                    }), "The fixture could not queue the rewind");
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertTrue(rewind[0] != null && rewind[0].committed() && scene.level.isEmptyBlock(control),
                            "The fixture's rewind did not happen");
                    then.run();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_realm")
    public static void whatHeErasedInARealmEndsWithIt(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var scene = new Scene(helper);
        var player = scene.author.player;
        scene.place(Blocks.DIRT.defaultBlockState());
        scene.write(erase());
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45), "The fixture could not open a realm");
        var cell = player.blockPosition().above(3);
        helper.assertTrue(player.serverLevel() != scene.level && player.level().setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState()),
                "The fixture could not build in the realm");
        var run = new WriteRun(player, TheWorldOverHeavenAddon.id("erase"), null);
        helper.assertTrue(run.erase(cell), "The fixture could not erase in the realm");
        run.finish();
        helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(player)), List.of("erase", "erase"),
                "His list while the realm is open");
        helper.assertTrue(RealmService.back(player), "The fixture could not end the realm");
        helper.assertValueEqual(scene.row("erase").place(), GlobalPos.of(scene.level.dimension(), scene.pos),
                "The one erasure left when the realm is gone");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_cube")
    public static void aCubeIsOneRowAndComesBackWhole(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        var chest = scene.pos.offset(1, 1, 1);
        var hole = scene.pos.west();
        for (var cell : BlockPos.betweenClosed(scene.pos.offset(-1, -1, -1), scene.pos.offset(1, 1, 1))) {
            scene.level.setBlockAndUpdate(cell, cell.equals(hole) ? Blocks.AIR.defaultBlockState() : Blocks.DIRT.defaultBlockState());
        }
        scene.level.setBlockAndUpdate(chest, chest(ChestType.SINGLE));
        scene.fill(chest);
        scene.write(cube());
        helper.assertValueEqual(scene.count(Blocks.STONE), 26, "The blocks reshaped");
        var row = scene.row("form");
        helper.assertValueEqual(row.target(), Component.translatable("gui.rotp_twoh.page.ledger.formed",
                Component.translatable("gui.rotp_twoh.page.ledger.more", Blocks.DIRT.getName(), 25, 26), Blocks.STONE.getName()),
                "The cube's name on his list");
        scene.undo(row);
        helper.assertTrue(scene.count(Blocks.DIRT) == 25 && scene.count(Blocks.STONE) == 0 && scene.level.isEmptyBlock(hole),
                "The cube did not come back whole");
        scene.assertFull(chest);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_fists")
    public static void oneRunOfTheFistsIsOneRow(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        var cells = List.of(scene.pos, scene.pos.above(), scene.pos.above(2));
        cells.forEach(cell -> scene.level.setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState()));
        var drop = new ItemEntity(scene.level, 0, 0, 0, scene.sword.copy(), 0, 0, 0);
        scene.bring(drop);
        helper.assertValueEqual(TwohFistErasure.start(player), TwohFistErasure.Start.STARTED, "Starting the fists");
        for (var cell : cells) helper.assertTrue(TwohFistErasure.blockHit(scene.stand(), cell), "A fist passed the block by");
        helper.assertTrue(TwohFistErasure.entityHit(scene.stand(), drop), "A fist passed the drop by");
        helper.assertTrue(scene.count(Blocks.DIRT) == 0 && scene.things().isEmpty(), "The fists left " + scene.count(Blocks.DIRT)
                + " blocks and " + scene.things());
        TwohFistErasure.end(player, TwohFistErasure.processId(player));
        scene.undo(scene.row("fist_erase"));
        helper.assertTrue(scene.count(Blocks.DIRT) == 3 && scene.level.getEntity(drop.getUUID()) instanceof ItemEntity back
                && ItemStack.matches(back.getItem(), scene.sword), "What the fists erased did not all come back");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_halves")
    public static void aBedAndADoubleChestComeBackWhole(GameTestHelper helper) {
        var scene = new Scene(helper);
        var foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        var head = foot.setValue(BedBlock.PART, BedPart.HEAD);
        scene.level.setBlock(scene.pos.east(), head, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        scene.level.setBlock(scene.pos, foot, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        scene.write(erase());
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.level.isEmptyBlock(scene.pos.east())
                && scene.things().isEmpty(), "Half a bed stayed, or it dropped");
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos) == foot && scene.level.getBlockState(scene.pos.east()) == head,
                "The bed did not come back whole");
        scene.assertUndone();
        scene.level.setBlock(scene.pos.east(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);

        var left = chest(ChestType.LEFT);
        var beside = scene.pos.relative(ChestBlock.getConnectedDirection(left));
        scene.level.setBlock(beside, chest(ChestType.RIGHT), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        scene.level.setBlock(scene.pos, left, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        scene.fill(scene.pos);
        scene.write(erase());
        helper.assertTrue(scene.level.getBlockState(beside) == chest(ChestType.SINGLE), "The other half did not become a chest of its own");
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos) == left && scene.level.getBlockState(beside) == chest(ChestType.RIGHT),
                "The halves did not join again");
        scene.assertFull(scene.pos);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_half_refused")
    public static void aBlockOfTwoHalvesNeverComesBackAsOne(GameTestHelper helper) {
        var scene = new Scene(helper);
        var foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        scene.level.setBlock(scene.pos.east(), foot.setValue(BedBlock.PART, BedPart.HEAD), SILENT);
        scene.place(foot);
        scene.write(erase());
        scene.level.setBlock(scene.pos.east(), Blocks.SHORT_GRASS.defaultBlockState(), SILENT);
        // Of all replaceable blocks only one that is left out of every history refuses what is put in its place.
        TwohProjectileErasureGameTests.withTag(BuiltInRegistries.BLOCK, Sampler.EXEMPT_BLOCKS, Blocks.SHORT_GRASS,
                () -> scene.undo(scene.row("erase")));
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.count(Blocks.RED_BED) == 2 && scene.author.told(MOVED),
                "The bed did not come back whole beside its place; halves of it: " + scene.count(Blocks.RED_BED));
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_failing")
    public static void anUndoThatFailsTellsHimAndLosesNothing(GameTestHelper helper) {
        var scene = new Scene(helper);
        var thing = new ArmorStand(EntityType.ARMOR_STAND, scene.level);
        scene.bring(thing);
        scene.write(erase());
        Consumer<EntityJoinLevelEvent> broken = event -> {
            if (event.getEntity().getUUID().equals(thing.getUUID())) throw new IllegalStateException("Another mod fails, as this test wants");
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, broken);
        try {
            scene.undo(scene.row("erase"));
        } finally {
            NeoForge.EVENT_BUS.unregister(broken);
        }
        helper.assertTrue(scene.author.told("gui.rotp_twoh.external.unavailable") && !scene.row("erase").waiting(),
                "He was not told that the undo failed, or it goes on failing by itself");
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getEntity(thing.getUUID()) != null, "What did not come back at first is lost");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_names", timeoutTicks = 100)
    public static void aNameThatCannotBeSavedStopsNeitherTheSaveNorTheUndo(GameTestHelper helper) {
        var scene = new Scene(helper);
        var server = scene.level.getServer();
        var author = scene.author.player.getUUID();
        scene.author.onClose(() -> {
            // With such a name on record no later test could save.
            for (var undo : NotedUndos.get(server).waiting()) if (undo.author().equals(author)) NotedUndos.get(server).forget(undo.id());
            WriteLog.forget(server, write -> write.author().equals(author));
        });
        // A name can show a stack to whoever points at it, but one of more than 99 items can be neither saved nor sent.
        var name = Component.literal("Relic").withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM,
                new HoverEvent.ItemStackInfo(new ItemStack(Items.STONE, 100)))));
        helper.assertFalse(ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, name).isSuccess(), "The fixture's name can be saved");
        var relic = new ArmorStand(EntityType.ARMOR_STAND, scene.level) {
            @Override
            public Component getName() {
                return name;
            }
        };
        var pet = new Pig(EntityType.PIG, scene.level) {
            @Override
            public Component getName() {
                return name;
            }
        };
        scene.bring(relic);
        scene.write(erase());
        scene.bring(pet);
        TwohSoulEnergy.grantAscension(scene.author.player);
        helper.assertTrue(DisplacedPlayers.erase(scene.author.player, pet, 0), "The fixture could not erase the pig");
        UndoFixtures.restart(scene.level);
        TwohOverwriteView.authored(scene.author.player).forEach(scene::undo);
        for (var named : List.of(relic, pet)) {
            var back = scene.level.getEntity(named.getUUID());
            helper.assertTrue(back != null, "It did not come back with such a name: " + named.getType());
            back.discard();
        }

        scene.place(Blocks.DIRT.defaultBlockState());
        var run = new WriteRun(scene.author.player, TheWorldOverHeavenAddon.id("form"), name);
        helper.assertTrue(run.set(scene.pos, Blocks.STONE.defaultBlockState()), "The fixture could not reshape the dirt");
        run.finish();
        var pig = scene.living(EntityType.PIG);
        scene.undo(scene.row("form"));
        helper.assertTrue(scene.row("form").waiting(), "The undo does not wait for the pig");
        UndoFixtures.restart(scene.level);
        pig.discard();
        helper.succeedWhen(() -> {
            scene.assertHolds(Blocks.DIRT, "after the undo of what has such a name");
            scene.assertUndone();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_marks")
    public static void whatWasWrittenOnABlockComesBackWithIt(GameTestHelper helper) {
        eraseWrittenChest(helper, false);
    }

    @GameTest(template = "empty", batch = BATCH + "_marks_moved")
    public static void whatWasWrittenOnAChestGoesWithItToAnotherPlace(GameTestHelper helper) {
        eraseWrittenChest(helper, true);
    }

    private static void eraseWrittenChest(GameTestHelper helper, boolean built) {
        var scene = new Scene(helper);
        var player = scene.author.player;
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(TwohBlockUndoGameTests.operation("block_harden", -1));
        scene.write(TwohBlockUndoGameTests.operation("block_lock", -1));
        var marks = BlockOverwrites.restorable(player, scene.pos);
        helper.assertValueEqual(marks.size(), 2, "Properties written on the chest");
        scene.write(erase());
        helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(player)), List.of("erase"),
                "His list without the chest");
        if (built) scene.place(Blocks.GOLD_BLOCK.defaultBlockState());
        UndoFixtures.restart(scene.level);
        scene.undo(scene.row("erase"));
        var back = scene.only(Blocks.CHEST);
        scene.assertFull(back);
        helper.assertValueEqual(BlockOverwrites.restorable(player, back), marks, "The properties of the chest that came back");
        scene.undo(scene.row("block_harden"));
        scene.undo(scene.row("block_lock"));
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_layers")
    public static void aLaterWriteOnTheSamePlaceTakesOverWhatLayBeneath(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        scene.place(Blocks.DIRT.defaultBlockState());
        scene.write(form(FormKind.BLOCK, "stone"));
        var form = scene.row("form");
        scene.write(erase());
        scene.send(form);
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.author.told("gui.rotp_twoh.external.superseded"),
                "Undoing the earlier write showed through the later one, or he was not told");
        scene.undo(scene.row("erase"));
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.DIRT), "The dirt beneath both writes did not come back");
        scene.assertUndone();

        // A container does not wait for the later write: it comes back beside it, and only once.
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        var erased = scene.row("erase");
        scene.level.setBlockAndUpdate(scene.pos.east(), Blocks.OAK_LOG.defaultBlockState());
        scene.write(TargetKind.CROSSHAIR_FRONT, form(TargetMode.CROSSHAIR_FRONT, "", FormKind.BLOCK, "stone"));
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.STONE), "The fixture did not make a block in the empty place");
        scene.send(erased);
        scene.assertFull(scene.only(Blocks.CHEST));
        scene.undo(scene.row("form"));
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && scene.count(Blocks.CHEST) == 1,
                "The chest came back a second time");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_being")
    public static void aBeingInItsPlaceIsNotOverwritten(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(chest(ChestType.SINGLE));
        scene.fill(scene.pos);
        scene.write(erase());
        var row = scene.row("erase");
        var pig = scene.living(EntityType.PIG);
        helper.assertTrue(ConversionService.convert(scene.author.player, pig, new ConversionResult(ConversionResult.Kind.BLOCK,
                BuiltInRegistries.BLOCK.getKey(Blocks.HAY_BLOCK)), 120, null, () -> true).success()
                && scene.level.getBlockState(scene.pos).is(Blocks.HAY_BLOCK), "The fixture could not make the pig a block");
        scene.send(row);
        helper.assertTrue(scene.level.getBlockState(scene.pos).is(Blocks.HAY_BLOCK), "The undo replaced a being");
        scene.assertFull(scene.only(Blocks.CHEST));
        helper.succeed();
    }

    private static BlockState chest(ChestType type) {
        return Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST).setValue(ChestBlock.TYPE, type);
    }

    private static Operation erase() {
        return TwohBlockUndoGameTests.operation("erase", -1);
    }

    private static Operation form(FormKind kind, String id) {
        return form(TargetMode.CROSSHAIR, "", kind, id);
    }

    /** All that stands within one block of the middle one becomes stone. */
    static Operation cube() {
        return form(TargetMode.CROSSHAIR, "cube1", FormKind.BLOCK, "stone");
    }

    private static Operation form(TargetMode mode, String shape, FormKind kind, String id) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), mode, 0, shape, "", false, null,
                new ResultSelection(kind, ResourceLocation.withDefaultNamespace(id), 1)).wire(-1);
    }

    /** A cart that is discarded with its contents spills them. */
    private static void remove(Entity thing) {
        if (thing instanceof Container held) held.clearContent();
        thing.discard();
    }

    /** A place before the eyes of his Stand, and what lies around it. */
    static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos pos;
        final Online author;
        final ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        final AABB area;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            pos = helper.absolutePos(BlockPos.ZERO).offset(4, 12, 4);
            area = new AABB(pos).inflate(6);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Heirloom"));
            author = new Online(helper);
            author.onClose(() -> {
                BlockPos.betweenClosedStream(area).forEach(cell -> SilentBlocks.set(level, cell, Blocks.AIR.defaultBlockState()));
                things().forEach(TwohErasedUndoGameTests::remove);
            });
            TwohOwnWritesGameTests.hold(author.player, CorpsePower.allPartIds());
            TwohSoulEnergy.set(author.player, 100_000);
            TwohBlockUndoGameTests.faceBlock(helper, author.player, pos);
        }

        StandEntity stand() {
            return PowerClass.STAND.attachGet(author.player).getSummonedStandEntity();
        }

        void place(BlockState state) {
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        void fill(BlockPos chest) {
            var held = (Container) level.getBlockEntity(chest);
            held.setItem(0, new ItemStack(Items.COAL, 8));
            held.setItem(13, sword.copy());
        }

        void assertFull(BlockPos chest) {
            helper.assertTrue(level.getBlockState(chest).is(Blocks.CHEST), "No chest at " + chest + ": " + level.getBlockState(chest));
            var held = (Container) level.getBlockEntity(chest);
            helper.assertTrue(held.getItem(0).is(Items.COAL) && held.getItem(0).getCount() == 8
                    && ItemStack.matches(held.getItem(13), sword), "The chest came back without all it held");
        }

        /** Puts a thing before the Stand's eyes. */
        void bring(Entity thing) {
            var eye = stand().getEyePosition();
            thing.setPos(eye.x + stand().getBbWidth() / 2 + 1, eye.y - thing.getBbHeight() / 2, eye.z);
            thing.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(thing), "Could not spawn the fixture's " + thing.getType());
        }

        <T extends Mob> T living(EntityType<T> type) {
            var mob = TwohCreatureTestFixtures.withoutChanceStand(type.create(level));
            mob.moveTo(Vec3.atBottomCenterOf(pos));
            mob.setNoGravity(true);
            TwohTestIsolation.of(helper).guard(mob);
            helper.assertTrue(level.addFreshEntity(mob), "Could not spawn the fixture's " + type);
            return mob;
        }

        void write(Operation operation) {
            write(TargetKind.CROSSHAIR, operation);
        }

        void write(TargetKind kind, Operation operation) {
            write(kind, operation, 1);
        }

        /** From the book, on what the Stand looks at; nothing may drop. */
        void write(TargetKind kind, Operation operation, int targets) {
            var page = author.openBook(helper);
            author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(kind, -1), operation, -1));
            var answer = author.last(OverwriteChargeV2Payload.class);
            helper.assertTrue(answer != null && answer.results().size() == targets
                    && answer.results().stream().allMatch(result -> result.code() == ResultCode.SUCCESS),
                    "Not written: " + operation + ": " + answer);
            helper.assertTrue(drops().stream().noneMatch(drop -> drop.getItem().is(Items.COAL) && drop.getItem().getCount() == 8),
                    "What the chest held was dropped");
        }

        void assertHolds(Block block, String when) {
            helper.assertValueEqual(level.getBlockState(pos).getBlock(), block, "The block " + when);
        }

        AuthoredState row(String operation) {
            var rows = TwohOverwriteView.authored(author.player);
            var found = rows.stream().filter(row -> row.operation().getPath().equals(operation)).toList();
            helper.assertTrue(found.size() == 1, "Rows of " + operation + " on his list: "
                    + TwohOwnWritesGameTests.operations(rows));
            return found.getFirst();
        }

        void send(AuthoredState row) {
            author.send(new OverwriteClientPayloads.EndProcess(row.id()));
        }

        void undo(AuthoredState row) {
            long souls = TwohSoulEnergy.get(author.player);
            send(row);
            helper.assertValueEqual(TwohSoulEnergy.get(author.player), souls, "Souls after an undo");
        }

        void assertUndone() {
            helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author.player)), List.of(),
                    "The writes left on his list");
        }

        List<ItemEntity> drops() {
            return level.getEntitiesOfClass(ItemEntity.class, area);
        }

        /** Everything around but players and Stands. */
        List<Entity> things() {
            return level.getEntitiesOfClass(Entity.class, area, thing -> !(thing instanceof Player || thing instanceof StandEntity));
        }

        int count(Block block) {
            return (int) BlockPos.betweenClosedStream(area).filter(cell -> level.getBlockState(cell).is(block)).count();
        }

        BlockPos only(Block block) {
            var found = BlockPos.betweenClosedStream(area).filter(cell -> level.getBlockState(cell).is(block))
                    .map(BlockPos::immutable).toList();
            helper.assertTrue(found.size() == 1, "Places with " + block + ": " + found);
            return found.getFirst();
        }
    }
}
