package rotp.addons.twoh.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.time.TimeImmunities;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class TwohRewindJournalGameTests {
    private static final int LIMIT = TwohRewindJournal.DEFAULT_MAX_ENTRIES;
    private static boolean registered;

    private TwohRewindJournalGameTests() {}

    @GameTest(template = "empty", batch = "twoh_rewind_journal_blocks", timeoutTicks = 40)
    public static void rewindJournalLeavesOnlyLaterBlocksAlone(GameTestHelper test) {
        registerTestRules();
        ServerLevel level = test.getLevel();
        BlockPos early = new BlockPos(1, 1, 1);
        BlockPos late = new BlockPos(2, 1, 1);
        BlockPos ordinary = new BlockPos(3, 1, 1);
        BlockPos earlyAbs = test.absolutePos(early);
        BlockPos lateAbs = test.absolutePos(late);
        test.setBlock(early, Blocks.GOLD_BLOCK);
        TwohRewindJournal.recordBlock(level, earlyAbs, LIMIT);
        long point = level.getGameTime() + 1;

        test.runAfterDelay(3, () -> {
            test.setBlock(late, Blocks.GOLD_BLOCK);
            test.setBlock(ordinary, Blocks.GOLD_BLOCK);
            TwohRewindJournal.recordBlock(level, lateAbs, LIMIT);
            for (BlockPos relative : new BlockPos[] {early, late, ordinary}) {
                if (!TimeImmunities.exemptFromRewind(level, test.absolutePos(relative), point)) {
                    test.setBlock(relative, Blocks.STONE);
                }
            }
            test.assertTrue(test.getBlockState(late).is(Blocks.GOLD_BLOCK)
                            && test.getBlockState(early).is(Blocks.STONE)
                            && test.getBlockState(ordinary).is(Blocks.STONE),
                    "A48: rewind must keep the later block and restore the earlier and unrecorded blocks");
            test.assertTrue(!TimeImmunities.exemptFromRewind(level, lateAbs, level.getGameTime()),
                    "A48: a block overwritten at the exact rewind point is not exempt");
            test.assertTrue(!TimeImmunities.exemptFromRewind(otherDimension(test), lateAbs, point),
                    "A48: a block journal entry must not exempt the same coordinates in another dimension");
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_rewind_journal_entities", timeoutTicks = 40)
    public static void rewindJournalLeavesOnlyLaterEntitiesAlone(GameTestHelper test) {
        registerTestRules();
        ServerLevel level = test.getLevel();
        FakePlayer early = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "JournalEarly"));
        FakePlayer late = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "JournalLate"));
        FakePlayer ordinary = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "JournalOrdinary"));
        early.setHealth(7);
        TwohRewindJournal.recordEntity(level, early.getUUID(), LIMIT);
        long point = level.getGameTime() + 1;

        test.runAfterDelay(3, () -> {
            try {
                late.setHealth(7);
                ordinary.setHealth(7);
                TwohRewindJournal.recordEntity(level, late.getUUID(), LIMIT);
                for (FakePlayer player : new FakePlayer[] {early, late, ordinary}) {
                    if (!TimeImmunities.exemptFromRewind(player, point)) {
                        player.setHealth(20);
                    }
                }
                test.assertTrue(late.getHealth() == 7 && early.getHealth() == 20 && ordinary.getHealth() == 20,
                        "A48: rewind must keep the later entity and restore the earlier and unrecorded entities");
                UUID id = late.getUUID();
                late.discard();
                test.assertTrue(level.getEntity(id) == null && TimeImmunities.exemptFromRewind(level, id, point),
                        "A48: the UUID query must exclude reconstruction of a later overwritten entity");
                test.assertTrue(!TimeImmunities.exemptFromRewind(level, id, level.getGameTime()),
                        "A48: an entity overwritten at the exact rewind point is not exempt");
                test.assertTrue(!TimeImmunities.exemptFromRewind(otherDimension(test), id, point),
                        "A48: an entity journal entry must not exempt its UUID in another dimension");
            } finally {
                early.discard();
                ordinary.discard();
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_rewind_journal_capacity", timeoutTicks = 40)
    public static void rewindJournalEvictsOnlyTheOldestTargets(GameTestHelper test) {
        registerTestRules();
        ServerLevel level = test.getLevel();
        ServerLevel other = otherDimension(test);
        BlockPos oldest = test.absolutePos(new BlockPos(1, 1, 1));
        BlockPos recent = test.absolutePos(new BlockPos(2, 1, 1));
        UUID updated = UUID.randomUUID();
        UUID middle = UUID.randomUUID();
        UUID newest = UUID.randomUUID();
        DimensionDataStorage storage = level.getServer().overworld().getDataStorage();
        var previous = storage.computeIfAbsent(TwohRewindJournal.FACTORY, TwohRewindJournal.DATA_NAME);
        storage.set(TwohRewindJournal.DATA_NAME, TwohRewindJournal.FACTORY.constructor().get());
        var clock = level.getServer().getWorldData().overworldData();
        long firstWrite = clock.getGameTime();
        try {
            TwohRewindJournal.recordBlock(other, oldest, LIMIT);
            TwohRewindJournal.recordEntity(level, updated, LIMIT);
            clock.setGameTime(firstWrite + 2);
            TwohRewindJournal.recordEntity(level, middle, LIMIT);
            clock.setGameTime(firstWrite + 4);
            TwohRewindJournal.recordEntity(level, updated, LIMIT);
            TwohRewindJournal.recordBlock(level, recent, LIMIT);
            clock.setGameTime(firstWrite + 6);
            TwohRewindJournal.recordEntity(level, newest, 3);

            test.assertTrue(!TimeImmunities.exemptFromRewind(other, oldest, Long.MIN_VALUE)
                            && !TimeImmunities.exemptFromRewind(level, middle, Long.MIN_VALUE),
                    "A48: the combined limit must evict both oldest targets across types and dimensions");
            test.assertTrue(TimeImmunities.exemptFromRewind(level, updated, firstWrite)
                            && TimeImmunities.exemptFromRewind(level, recent, firstWrite)
                            && TimeImmunities.exemptFromRewind(level, newest, firstWrite),
                    "A48: the cap must keep the three later records, including the refreshed UUID");
        } finally {
            clock.setGameTime(firstWrite);
            storage.set(TwohRewindJournal.DATA_NAME, previous);
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_rewind_journal_persistence", timeoutTicks = 40)
    public static void rewindJournalReloadsFromTheSavedDataFile(GameTestHelper test) {
        registerTestRules();
        ServerLevel level = test.getLevel();
        ServerLevel other = otherDimension(test);
        BlockPos block = test.absolutePos(new BlockPos(1, 1, 1));
        UUID entity = UUID.randomUUID();
        long completedAt = level.getGameTime();
        TwohRewindJournal.recordBlock(level, block, LIMIT);
        TwohRewindJournal.recordEntity(other, entity, LIMIT);

        DimensionDataStorage storage = level.getServer().overworld().getDataStorage();
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        var directory = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data").toFile();
        var freshStorage = new DimensionDataStorage(directory, DataFixers.getDataFixer(), level.registryAccess());
        TwohRewindJournal loaded = freshStorage.get(TwohRewindJournal.FACTORY, TwohRewindJournal.DATA_NAME);
        test.assertTrue(loaded != null && loaded != storage.get(TwohRewindJournal.FACTORY, TwohRewindJournal.DATA_NAME),
                "A48: a fresh SavedData storage must read a separate journal instance from disk");
        storage.set(TwohRewindJournal.DATA_NAME, loaded);
        test.assertTrue(TimeImmunities.exemptFromRewind(level, block, completedAt - 1)
                        && TimeImmunities.exemptFromRewind(other, entity, other.getGameTime() - 1)
                        && !TimeImmunities.exemptFromRewind(level, block, completedAt)
                        && !TimeImmunities.exemptFromRewind(level, entity, Long.MIN_VALUE),
                "A48: reload must preserve both later exemptions, their exact times and their dimensions");
        test.succeed();
    }

    private static ServerLevel otherDimension(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerLevel other = level.getServer().getLevel(level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER);
        test.assertTrue(other != null && other != level, "A48 fixture requires a second dimension");
        return other;
    }

    private static synchronized void registerTestRules() {
        if (registered) {
            return;
        }
        var owner = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "gametest_rewind_journal");
        TimeImmunities.registerRewindEntities(owner, TwohRewindJournal::exemptsEntity);
        TimeImmunities.registerRewindBlocks(owner, TwohRewindJournal::exemptsBlock);
        registered = true;
    }
}
