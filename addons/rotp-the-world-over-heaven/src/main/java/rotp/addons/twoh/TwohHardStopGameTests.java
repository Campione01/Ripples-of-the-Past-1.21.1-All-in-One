package rotp.addons.twoh;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohErasedUndoGameTests.Scene;
import rotp.addons.twoh.TwohOwnWritesGameTests.Online;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.race.RaceArchives;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.UndoFixtures;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Reservation;

/** The game saves blocks, beings, players and records one after the other, and a server can die in between. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHardStopGameTests {
    /** Each test alone: the whole server goes on with the records its files have. */
    private static final String BATCH = "twoh_hard_stop";
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    private static final ConversionResult HAY = ConversionResult.block(Blocks.HAY_BLOCK.defaultBlockState());
    private static final ConversionResult SHEEP =
            new ConversionResult(ConversionResult.Kind.CREATURE, EntityType.getKey(EntityType.SHEEP));

    private TwohHardStopGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_undone", timeoutTicks = 400)
    public static void whatCameBackAndWasNotSavedCanBeUndoneAgain(GameTestHelper helper) {
        undoThenDie(helper, false);
    }

    @GameTest(template = "empty", batch = BATCH + "_undone_saved", timeoutTicks = 400)
    public static void whatCameBackAndWasSavedIsThereOnlyOnce(GameTestHelper helper) {
        undoThenDie(helper, true);
    }

    /** @param saved whether all that came back is on the disk, or only the first chest */
    private static void undoThenDie(GameTestHelper helper, boolean saved) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        TwohSoulEnergy.grantAscension(author);
        UndoFixtures.restart(level);
        var chest = scene.pos.above(4);
        var otherChest = chest.north(3);
        for (var cell : List.of(chest, otherChest)) {
            level.setBlockAndUpdate(cell, Blocks.CHEST.defaultBlockState());
            scene.fill(cell);
        }
        var cart = new MinecartChest(EntityType.CHEST_MINECART, level);
        cart.setItem(5, scene.sword.copy());
        cart.setNoGravity(true);
        cart.setPos(Vec3.atBottomCenterOf(chest.east(3)));
        helper.assertTrue(level.addFreshEntity(cart), "Could not spawn the fixture's minecart");
        var pig = scene.living(EntityType.PIG);
        pig.setPos(Vec3.atBottomCenterOf(scene.pos.west(3)));
        var cow = scene.living(EntityType.COW);
        giveStand(cow).getStandInstance().orElseThrow().removePart(StandPart.LEGS);

        var run = new WriteRun(author, ERASE, null);
        helper.assertTrue(run.erase(chest) && run.take(cart), "The fixture could not erase the chest and the minecart");
        run.finish();
        run = new WriteRun(author, ERASE, null);
        helper.assertTrue(run.erase(otherChest), "The fixture could not erase the other chest");
        run.finish();
        helper.assertTrue(DisplacedPlayers.erase(author, pig, 0), "The fixture could not erase the pig");
        eraseStand(helper, author, cow);
        UndoFixtures.restart(level);
        var disk = new Disk(scene);

        var rows = TwohOverwriteView.authored(author);
        var last = rows.stream().filter(row -> GlobalPos.of(level.dimension(), otherChest).equals(row.place())).findFirst().orElseThrow();
        rows.stream().filter(row -> row != last).forEach(scene::undo);
        if (saved) scene.undo(last);
        level.getChunkSource().save(true);
        disk.saveBlocks();
        if (saved) disk.saveBeings();
        else scene.undo(last);

        Runnable allIsBackOnce = () -> {
            scene.assertUndone();
            scene.assertFull(chest);
            scene.assertFull(otherChest);
            helper.assertValueEqual(scene.count(Blocks.CHEST), 2, "The chests");
            assertThere(scene, cart, pig, cow);
            helper.assertTrue(level.getEntity(cart.getUUID()) instanceof Container held && ItemStack.matches(held.getItem(5), scene.sword),
                    "The minecart came back without what it held");
            var stand = StandPower.get((LivingEntity) level.getEntity(cow.getUUID())).getStandInstance();
            helper.assertTrue(stand.isPresent() && stand.get().getStandId().equals(ModStands.STAR_PLATINUM.getId())
                    && !stand.get().hasPart(StandPart.LEGS), "The cow has not got its Stand back as it was");
        };
        allIsBackOnce.run();
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    disk.crash();
                    helper.assertValueEqual(listed(author), saved ? List.of("erase", "erase")
                            : List.of("erase", "erase", "erase", "stand_erase"), "His list after the server died");
                    TwohOverwriteView.authored(author).forEach(scene::undo);
                    allIsBackOnce.run();
                    level.getServer().saveEverything(true, true, true);
                })
                .thenIdle(240)
                .thenExecute(() -> {
                    UndoFixtures.crash(level);
                    allIsBackOnce.run();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_returned", timeoutTicks = 200)
    public static void whoCameBackAndWasNotSavedComesBackByHimself(GameTestHelper helper) {
        returnThenDie(helper, false);
    }

    @GameTest(template = "empty", batch = BATCH + "_returned_saved", timeoutTicks = 200)
    public static void whoCameBackAndWasSavedStaysWhereHeIs(GameTestHelper helper) {
        returnThenDie(helper, true);
    }

    /** @param saved whether the beings are on the disk as they were after the undo, or only the blocks */
    private static void returnThenDie(GameTestHelper helper, boolean saved) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        var erased = new Online(helper);
        var changed = new Online(helper);
        TwohSoulEnergy.grantAscension(author);
        UndoFixtures.restart(level);
        var home = Vec3.atBottomCenterOf(scene.pos.west(3));
        var later = Vec3.atBottomCenterOf(scene.pos.east(3));
        var cell = scene.pos.above(3);
        erased.player.moveTo(home);
        changed.player.moveTo(Vec3.atBottomCenterOf(cell));
        var pig = scene.living(EntityType.PIG);
        helper.assertTrue(DisplacedPlayers.erase(author, erased.player, 0), "The fixture could not erase the player");
        change(helper, author, changed.player, HAY);
        helper.assertTrue(level.getBlockState(cell).is(Blocks.HAY_BLOCK), "The fixture's player is not the block in his place");
        change(helper, author, pig, SHEEP);
        // Until its undo is done it stays in its place.
        scene.things().forEach(sheep -> sheep.setNoGravity(true));
        UndoFixtures.restart(level);
        var disk = new Disk(scene, erased, changed);

        TwohOverwriteView.authored(author).forEach(scene::undo);
        level.getChunkSource().save(true);
        disk.saveBlocks();
        if (saved) {
            erased.player.moveTo(later);
            changed.player.moveTo(later);
            disk.saveBeings();
            disk.savePlayers();
        }
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(disk::crash)
                .thenWaitUntil(scene::assertUndone)
                .thenExecute(() -> {
                    assertFree(helper, erased, changed);
                    helper.assertValueEqual(erased.player.position(), saved ? later : home, "The place of the player who was erased");
                    helper.assertTrue(!saved || changed.player.position().equals(later), "The player who had been hay was moved");
                    helper.assertTrue(level.isEmptyBlock(cell), "The hay is there again");
                    assertThere(scene, pig);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_taken")
    public static void whatHeTookFromThoseWhoLeftIsStillOnRecord(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        var erased = new Online(helper);
        var robbed = new Online(helper);
        var changed = new Online(helper);
        TwohSoulEnergy.grantAscension(author);
        giveStand(robbed.player);
        changed.player.moveTo(Vec3.atBottomCenterOf(scene.pos.above(3)));
        var pig = scene.living(EntityType.PIG);
        UndoFixtures.restart(level);
        helper.assertTrue(DisplacedPlayers.erase(author, erased.player, 0) && DisplacedPlayers.erase(author, pig, 0),
                "The fixture could not erase the player and the pig");
        eraseStand(helper, author, robbed.player);
        change(helper, author, changed.player, HAY);
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    // They leave, and that alone saves them.
                    new Disk(scene, erased, robbed, changed).crash();
                    helper.assertValueEqual(listed(author), List.of("erase", "erase", "form", "stand_erase"), "His list after the server died");
                    helper.assertTrue(erased.player.isSpectator() && PlayerVessels.isBound(changed.player)
                            && !StandPower.get(robbed.player).hasPower(), "What he wrote on the players ended with the server");
                    helper.assertValueEqual(reserved(robbed), List.of(ModStands.STAR_PLATINUM.getId()), "The Stands kept for their user");
                    TwohOverwriteView.authored(author).forEach(scene::undo);
                    scene.assertUndone();
                    assertFree(helper, erased, changed);
                    assertHasStand(helper, robbed);
                    assertThere(scene, pig);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_older", timeoutTicks = 200)
    public static void aWorldFromBeforeAWriteEndsItsRow(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        var robbed = new Online(helper);
        TwohSoulEnergy.grantAscension(author);
        giveStand(robbed.player);
        var pig = scene.living(EntityType.PIG);
        pig.setPos(Vec3.atBottomCenterOf(scene.pos.west(3)));
        var chicken = scene.living(EntityType.CHICKEN);
        chicken.setPos(Vec3.atBottomCenterOf(scene.pos.north(3)));
        var cow = scene.living(EntityType.COW);
        giveStand(cow);
        UndoFixtures.restart(level);
        var disk = new Disk(scene, robbed);
        helper.assertTrue(DisplacedPlayers.erase(author, pig, 0), "The fixture could not erase the pig");
        eraseStand(helper, author, cow);
        eraseStand(helper, author, robbed.player);
        change(helper, author, chicken, SHEEP);
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(disk::crash)
                .thenWaitUntil(scene::assertUndone)
                .thenExecute(() -> {
                    assertThere(scene, pig, chicken, cow);
                    helper.assertTrue(StandPower.get((LivingEntity) level.getEntity(cow.getUUID())).hasPower(), "The cow lost its Stand");
                    assertHasStand(helper, robbed);
                })
                .thenSucceed();
    }

    /** A race is saved with the one who has it, and what he was before only with its record. */
    @GameTest(template = "empty", batch = BATCH + "_race")
    public static void aRaceHeTookIsNotLostWithTheServer(GameTestHelper helper) {
        var holders = new Holders(helper, EntityType.PIG);
        var author = holders.scene.author.player;
        var pillar = ModPlayerPowers.PILLAR_MAN.get();
        for (var holder : holders.all()) {
            var power = PowerClass.PLAYER_POWER.attachGet(holder);
            power.setPowerType(pillar);
            power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow().setEvolutionStage(3, holder);
        }
        var restore = new RaceJobs.RestoreRace();
        holders.dieAround(new RaceJobs.Swap(new RaceChange.Order(pillar.getId(), RaceChange.HUMAN)), restore, human -> {
            for (var holder : holders.all()) {
                var page = RaceJobs.view(author, holder);
                helper.assertValueEqual(page.current(), human ? RaceChange.HUMAN : pillar.getId(), "The race of " + holder);
                helper.assertValueEqual(page.trainings().getOrDefault(pillar.getId(), Map.of()).getOrDefault(Field.STAGE, 0.0), human ? 0.0 : 3.0,
                        "The stage of " + holder);
                helper.assertValueEqual(page.restores(), human ? List.of(restore) : List.of(), "What can be undone on " + holder);
                helper.assertValueEqual(RaceArchives.get(author.server).view(holder.getUUID()).archived().keySet(),
                        human ? Set.of(pillar.getId()) : Set.of(), "The races kept for " + holder);
            }
        }).thenSucceed();
    }

    /** A weakness is gone with the being it was taken from, and only its record brings it back. */
    @GameTest(template = "empty", batch = BATCH + "_weakness")
    public static void aWeaknessHeTookIsNotLostWithTheServer(GameTestHelper helper) {
        var holders = new Holders(helper, EntityType.ZOMBIE);
        var author = holders.scene.author.player;
        PowerClass.PLAYER_POWER.attachGet(holders.player.player).setPowerType(ModPlayerPowers.VAMPIRISM.get());
        var half = new RaceJobs.Suppress(new RaceWeaknesses.Order(CoreWeaknesses.HAMON, CoreWeaknesses.HALF));
        var full = new RaceJobs.Suppress(new RaceWeaknesses.Order(CoreWeaknesses.HAMON, CoreWeaknesses.FULL));
        var restore = new RaceJobs.RestoreWeakness(CoreWeaknesses.HAMON);
        Consumer<Boolean> assertHalf = taken -> {
            for (var holder : holders.all()) {
                helper.assertValueEqual(EntityWeaknesses.recorded(holder), taken ? Map.of(CoreWeaknesses.HAMON, CoreWeaknesses.HALF)
                        : Map.of(), "The weaknesses taken from " + holder);
                helper.assertValueEqual(RaceJobs.view(author, holder).restores(), taken ? List.of(restore) : List.of(),
                        "What can be undone on " + holder);
            }
        };
        holders.dieAround(half, restore, assertHalf)
                .thenExecute(() -> holders.write(half))
                .thenIdle(1)
                .thenExecute(() -> {
                    holders.save();
                    holders.write(full);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // The disk has them from between the two writes.
                    holders.disk.crash();
                    assertHalf.accept(true);
                })
                .thenSucceed();
    }

    /** What another add-on changed is saved with its target, and the way back only with the record. */
    @GameTest(template = "empty", batch = BATCH + "_external")
    public static void anotherAddonsWriteIsNotLostWithTheServer(GameTestHelper helper) {
        var level = helper.getLevel();
        var author = new Online(helper).player;
        UndoFixtures.restart(level);
        TwohExternalHostGameTests.writtenOnHimself(helper, author);
        var write = OverwriteStates.authored(author).getFirst().id();
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    UndoFixtures.crash(level);
                    helper.assertValueEqual(ExternalLedger.restoreOwn(author, write), RestoreOutcome.RESTORED, "Its undo after the server died");
                    // The file is written with this one, and the world is not saved yet.
                    TwohExternalHostGameTests.writtenOnHimself(helper, author);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    UndoFixtures.crash(level);
                    helper.assertTrue(ExternalLedger.contains(level.getServer(), write), "An undo was final before the world was saved with it");
                    List.copyOf(OverwriteStates.authored(author)).forEach(row -> ExternalLedger.restoreOwn(author, row.id()));
                    helper.assertValueEqual(OverwriteStates.authored(author).size(), 0, "His rows after he undid all of them");
                })
                .thenSucceed();
    }

    /** Who dies leaves the world long before the records are saved, and dies only once. */
    @GameTest(template = "empty", batch = BATCH + "_revive")
    public static void aDeathThatCanBeUndoneIsNotLostWithTheServer(GameTestHelper helper) {
        var scene = new Scene(helper);
        var level = scene.level;
        var author = scene.author.player;
        var pig = scene.living(EntityType.PIG).getUUID();
        // Whoever comes back needs ground beside him.
        var under = author.blockPosition().below();
        BlockPos.betweenClosedStream(under.offset(-2, 0, -2), under.offset(2, 0, 2))
                .forEach(cell -> level.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState()));
        UndoFixtures.restart(level);
        var disk = new Disk(scene);
        helper.assertValueEqual(ReviveService.registerRevive(author, (LivingEntity) level.getEntity(pig)), ReviveService.Check.OK, "The registration");
        Consumer<List<Integer>> assertPigs = expected -> {
            var records = ReviveRecords.get(level.getServer());
            helper.assertValueEqual(List.of(level.getEntity(pig) == null ? 0 : 1, records.liveFor(author.getUUID()).size(),
                    records.deadFor(author.getUUID()).size()), expected, "Pigs in the world, registered ones and dead ones");
        };
        Runnable die = () -> {
            var body = (LivingEntity) level.getEntity(pig);
            body.kill();
            body.discard();
            assertPigs.accept(List.of(0, 0, 1));
        };
        Runnable revive = () -> {
            var row = ReviveRecords.get(level.getServer()).deadFor(author.getUUID()).getFirst();
            helper.assertValueEqual(ReviveService.restore(author, row), ReviveService.Check.OK, "The revival");
            assertPigs.accept(List.of(1, 0, 0));
        };
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    disk.crash();
                    assertPigs.accept(List.of(1, 1, 0));
                    die.run();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // The disk has it from before its death.
                    disk.crash();
                    assertPigs.accept(List.of(1, 1, 0));
                    die.run();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    disk.saveBeings();
                    disk.crash();
                    revive.run();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // The disk has nothing of the one that came back.
                    disk.crash();
                    assertPigs.accept(List.of(0, 0, 1));
                    revive.run();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    disk.saveBeings();
                    disk.crash();
                    assertPigs.accept(List.of(1, 0, 0));
                })
                .thenSucceed();
    }

    /** The binding of the core outlasts a record that cannot be read. */
    @GameTest(template = "empty", batch = BATCH + "_no_record")
    public static void aPlayerInAThingWithoutARecordIsHimselfAtHisLogin(GameTestHelper helper) {
        var player = new Online(helper);
        helper.assertTrue(PlayerVessels.bind(player.player, UUID.randomUUID(), TheWorldOverHeavenAddon.id("conversion"), null,
                PlayerVessels.Anchor.block(helper.getLevel(), helper.absolutePos(new BlockPos(2, 5, 2))), PlayerVessels.Options.PINNED)
                && player.player.isSpectator(), "The fixture could not put the player into a block");
        player.logout();
        player.login();
        assertFree(helper, player);
        helper.succeed();
    }

    private static StandPower giveStand(LivingEntity user) {
        var power = PowerClass.STAND.attachGet(user);
        if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
        power.setStand(ModStands.STAR_PLATINUM.get());
        return power;
    }

    private static void eraseStand(GameTestHelper helper, ServerPlayer author, LivingEntity user) {
        helper.assertTrue(StandOverwrites.apply(author, StandOverwrites.target(user, ModStands.STAR_PLATINUM.getId()),
                StandOverwrites.Operation.STAND_ERASE, 0, 0, 0, Optional.empty()), "The fixture could not erase the Stand of " + user);
    }

    private static void change(GameTestHelper helper, ServerPlayer author, LivingEntity being, ConversionResult form) {
        helper.assertTrue(ConversionService.convert(author, being, form, 0, null, () -> true).success(),
                "The fixture could not reshape " + being);
    }

    private static List<String> listed(ServerPlayer author) {
        return TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author)).stream().sorted().toList();
    }

    private static List<ResourceLocation> reserved(Online user) {
        var holding = PlayerStandRegistry.get(user.player.server).holding(user.player.getUUID());
        return holding == null ? List.of() : holding.reservations().stream().map(Reservation::standId).toList();
    }

    /** These and no others, each of them once. */
    private static void assertThere(Scene scene, Entity... beings) {
        scene.helper.assertValueEqual(scene.things().stream().map(Entity::getUUID).sorted().toList(),
                Stream.of(beings).map(Entity::getUUID).sorted().toList(), "The beings and things around, " + scene.things());
    }

    private static void assertFree(GameTestHelper helper, Online... players) {
        for (var player : players) {
            helper.assertTrue(player.player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !PlayerVessels.isBound(player.player),
                    "Not himself again: " + player.player);
        }
    }

    private static void assertHasStand(GameTestHelper helper, Online user) {
        helper.assertTrue(StandPower.get(user.player).getPowerType() == ModStands.STAR_PLATINUM.get(), "The player lost his Stand");
        helper.assertValueEqual(reserved(user), List.of(), "The Stands kept for a player who has his");
    }

    /** A player and a creature on whom he writes from the page of races. */
    private static final class Holders {
        private final Scene scene;
        private final Online player;
        private final UUID creature;
        private Disk disk;

        Holders(GameTestHelper helper, EntityType<? extends Mob> type) {
            scene = new Scene(helper);
            player = new Online(helper);
            var server = scene.level.getServer();
            boolean pvp = server.isPvpAllowed();
            scene.author.onClose(() -> server.setPvpAllowed(pvp));
            server.setPvpAllowed(true);
            giveStand(player.player);
            player.player.moveTo(Vec3.atBottomCenterOf(scene.pos.west(3)));
            creature = scene.living(type).getUUID();
        }

        /** Read from the disk again, each of them is another object. */
        List<LivingEntity> all() {
            return List.of(player.player, (LivingEntity) scene.level.getEntity(creature));
        }

        void write(RaceJobs.Edit edit) {
            var author = scene.author.player;
            for (var holder : all()) {
                scene.helper.assertTrue(OverwriteMarks.contact(author, holder), "The fixture could not mark " + holder);
                scene.helper.assertValueEqual(RaceJobs.release(author, holder, edit, RaceJobs.preview(author, holder, edit)), Code.OK,
                        "What came of " + edit + " on " + holder);
            }
        }

        /** They leave, and that alone saves them. */
        void save() {
            disk.saveBeings();
            disk.savePlayers();
        }

        /** The server dies after the write and after its undo, with a disk from before each of them and from after it. */
        GameTestSequence dieAround(RaceJobs.Edit write, RaceJobs.Edit undo, Consumer<Boolean> assertWritten) {
            UndoFixtures.restart(scene.level);
            disk = new Disk(scene, player);
            write(write);
            assertWritten.accept(true);
            return scene.helper.startSequence()
                    .thenIdle(1)
                    .thenExecute(() -> {
                        disk.crash();
                        assertWritten.accept(false);
                        write(write);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        save();
                        disk.crash();
                        assertWritten.accept(true);
                        write(undo);
                        assertWritten.accept(false);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        disk.crash();
                        assertWritten.accept(true);
                        write(undo);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        save();
                        disk.crash();
                        assertWritten.accept(false);
                    });
        }
    }

    /** What the disk has of a scene and of the players in it but its author. */
    private static final class Disk {
        private final Scene scene;
        private final Map<Online, Path> players = new HashMap<>();
        private final Map<Online, byte[]> files = new HashMap<>();
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final Map<BlockPos, CompoundTag> contents = new HashMap<>();
        private List<CompoundTag> beings;

        /** All of it is saved as it is now. */
        Disk(Scene scene, Online... players) {
            this.scene = scene;
            var folder = scene.level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR);
            for (var player : players) this.players.put(player, folder.resolve(player.player.getUUID() + ".dat"));
            saveBlocks();
            saveBeings();
            savePlayers();
        }

        void saveBlocks() {
            contents.clear();
            BlockPos.betweenClosedStream(scene.area).map(BlockPos::immutable).forEach(cell -> {
                blocks.put(cell, scene.level.getBlockState(cell));
                var data = scene.level.getChunkAt(cell).getBlockEntityNbtForSaving(cell, scene.level.registryAccess());
                if (data != null) contents.put(cell, data);
            });
        }

        void saveBeings() {
            beings = scene.things().stream().map(being -> {
                var tag = new CompoundTag();
                scene.helper.assertTrue(being.save(tag), "Cannot be saved: " + being);
                return tag;
            }).toList();
        }

        void savePlayers() {
            scene.level.getServer().getPlayerList().saveAll();
            try {
                for (var player : players.entrySet()) files.put(player.getKey(), Files.readAllBytes(player.getValue()));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        /** The server dies, and the next one has only what was saved. */
        void crash() {
            blocks.forEach((cell, state) -> SilentBlocks.set(scene.level, cell, state));
            contents.forEach((cell, data) -> SilentBlocks.loadBlockEntity(scene.level, cell, data));
            // A minecart that is unloaded does not spill.
            scene.things().forEach(being -> being.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
            // Leaving would save them once more.
            players.keySet().forEach(Online::logout);
            try {
                for (var player : players.entrySet()) Files.write(player.getValue(), files.get(player.getKey()));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            UndoFixtures.crash(scene.level);
            scene.level.addLegacyChunkEntities(beings.stream().map(tag -> EntityType.loadEntityRecursive(tag, scene.level, being -> being)));
            players.keySet().forEach(Online::login);
        }
    }
}
