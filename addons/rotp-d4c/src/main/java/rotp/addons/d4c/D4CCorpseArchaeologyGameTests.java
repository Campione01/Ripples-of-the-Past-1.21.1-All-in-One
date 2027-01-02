package rotp.addons.d4c;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.core.JojoModLivingVariables;
import rotp.core.ServerSavedData;
import rotp.core.init.ModItems;
import rotp.core.util.OOPMoment;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseArchaeologyGameTests {
    private static final String BATCH = "d4c_corpse_archaeology";
    private static final long ARROW_WIN = arrowSeed();

    private D4CCorpseArchaeologyGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void generatedPalmRollsAtThirtyFivePercentBeforeArrow(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
            var chunk = level.getChunkAt(pos);
            var palm = D4CDevilPalmGameTests.palm(level);
            var piece = new DevilPalmPiece(level.getStructureManager(), pos.below());
            var start = new StructureStart(palm, chunk.getPos(), 0, new PiecesContainer(List.of(piece)));
            var previousStarts = Map.copyOf(chunk.getAllStarts());
            boolean hadReference = chunk.getReferencesForStructure(palm).contains(chunk.getPos().toLong());
            boolean pity = D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.get();
            D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.set(false);
            chunk.setStartForStructure(palm, start);
            chunk.addReferenceForStructure(palm, chunk.getPos().toLong());
            try {
                var brushable = place(level, pos);
                seedArm(player, 0.34D, 0.35D);
                seedArrow(player);
                brushable.unpackLootTable(player);
                assertGenuine(helper, registry, brushable);
                helper.assertTrue(!JojoModLivingVariables.get(player).foundAnArrow,
                        "PALM_ARM_FIRST: the core arrow roll ran before the successful Palm roll");
                var later = placePalmSite(level, pos.east());
                seedArm(player, 0.0D, 0.01D);
                later.unpackLootTable(player);
                helper.assertTrue(!D4CCorpseUniquenessGameTests.isD4cLoot(later.getItem())
                                && registry.unassigned(level.getGameTime()).size() == D4CSaintCorpse.parts().size() - 1,
                        "PALM_ARM_SPENT: a second brush gave another part or a replica");
            }
            finally {
                chunk.setAllStarts(previousStarts);
                if (!hadReference) {
                    chunk.getReferencesForStructure(palm).remove(chunk.getPos().toLong());
                }
                D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.set(pity);
            }
        });
    }

    // The scan of every player passes over unfinished land (D4CDevilPalms.palmAt); a block is brushed once and must not.
    @GameTest(template = "empty", batch = BATCH)
    public static void aPalmThatBeginsInUnfinishedLandStillGivesItsArm(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
            var chunk = level.getChunkAt(pos);
            var palm = D4CDevilPalmGameTests.palm(level);
            var begin = new ChunkPos(210_000, 210_000);
            boolean pity = D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.get();
            D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.set(false);
            try (var unfinished = new D4CDevilPalmGameTests.UnfinishedChunk(level, begin)) {
                unfinished.chunk.setStartForStructure(palm, new StructureStart(palm, begin, 0, new PiecesContainer(
                        List.of(new DevilPalmPiece(level.getStructureManager(), pos.below())))));
                chunk.addReferenceForStructure(palm, begin.toLong());
                var brushable = place(level, pos);
                // Above the chance of ordinary sand and below that of a Palm's.
                seedArm(player, 0.34D, 0.35D);
                brushable.unpackLootTable(player);
                assertGenuine(helper, registry, brushable);
                helper.assertTrue(!unfinished.isUntouched(), "Setup: the Palm's first chunk was not needed");
            }
            finally {
                chunk.getReferencesForStructure(palm).remove(begin.toLong());
                D4CConfig.DEVIL_PALM_LEFT_ARM_PITY.set(pity);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void generalArchaeologyKeepsArrowPriority(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            var brushable = place(helper, 1);
            seedArm(player, 0.18D, 0.20D);
            seedArrow(player);
            brushable.unpackLootTable(player);
            helper.assertTrue(brushable.getItem().is(ModItems.STAND_ARROW.get())
                            && registry.ordinaryUsed(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()) == 0,
                    "GENERAL_ARROW_FIRST: the available Left Arm displaced a successful arrow roll");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void generalFallbackIssuesExactlyOneGenuineArm(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            helper.assertTrue(registry.setLimit(arm, 2), "Setup: could not test an additional configured slot");
            var miss = place(helper, 1);
            seedArm(player, 0.20D, 0.22D);
            miss.unpackLootTable(player);
            helper.assertTrue(miss.getItem().isEmpty(), "GENERAL_CHANCE: an above-20% roll awarded loot");
            var held = place(helper, 2);
            D4CSaintCorpse.setAbsorbed(player, Set.of(D4CSaintCorpse.id(arm)), false);
            seedArm(player, 0.0D, 0.01D);
            held.unpackLootTable(player);
            helper.assertTrue(held.getItem().isEmpty() && registry.ordinaryUsed(arm) == 0,
                    "GENERAL_ELIGIBILITY: a brusher with a legacy absorbed Left Arm was issued a second one");
            D4CSaintCorpse.setAbsorbed(player, Set.of(), false);
            var success = place(helper, 3);
            seedArm(player, 0.18D, 0.20D);
            success.unpackLootTable(player);
            assertGenuine(helper, registry, success);
            var later = place(helper, 4);
            seedArm(player, 0.0D, 0.01D);
            later.unpackLootTable(player);
            helper.assertTrue(later.getItem().isEmpty() && registry.ordinaryUsed(arm) == 1,
                    "GENERAL_SINGLE_GENUINE: a second roll produced another part or a replica");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aMissDoesNotRerollAfterSavingTheBlock(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            var first = place(helper, 1);
            seedArm(player, 0.90D, 1.0D);
            first.unpackLootTable(player);
            helper.assertTrue(first.getItem().isEmpty(), "Setup: the first roll was not empty");
            var level = helper.getLevel();
            var saved = first.saveWithoutMetadata(level.registryAccess());
            var reloaded = new BrushableBlockEntity(first.getBlockPos(), first.getBlockState());
            reloaded.setLevel(level);
            reloaded.loadWithComponents(saved, level.registryAccess());
            seedArm(player, 0.0D, 0.01D);
            seedArrow(player);
            reloaded.unpackLootTable(player);
            helper.assertTrue(reloaded.getItem().isEmpty() && !JojoModLivingVariables.get(player).foundAnArrow
                            && registry.ordinaryUsed(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()) == 0,
                    "BLOCK_ROLLED_TWICE: the saved miss rolled again");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void finderPalmPityUsesTheLastUnbrushedBlockOfThatPalm(GameTestHelper helper) {
        withBrusher(helper, (player, registry) -> {
            var level = helper.getLevel();
            BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(8_000, 0, 8_000);
            BlockPos otherPalmOrigin = origin.offset(48, 0, 0);
            var template = level.getStructureManager().getOrCreate(DevilPalmPiece.TEMPLATE);
            var sites = template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.SUSPICIOUS_SAND);
            helper.assertTrue(sites.size() == 4 && sites.stream().allMatch(site -> site.nbt() != null
                            && site.nbt().getString("LootTable").equals(D4CDevilPalms.ARCHAEOLOGY.location().toString())),
                    "PALM_TEMPLATE: natural and Finder Palms must share four seeded brushable blocks");
            registry.recordFinderPalm(level, origin);
            registry.recordFinderPalm(level, otherPalmOrigin);
            var local = sites.stream().map(site -> placePalmSite(level, origin.offset(site.pos()))).toList();
            var last = local.getLast();
            var other = placePalmSite(level, otherPalmOrigin.offset(sites.getFirst().pos()));
            var extra = place(level, origin.offset(3, 3, 3));
            for (int i = 0; i < local.size() - 1; i++) {
                var brushable = local.get(i);
                seedArm(player, 0.36D, 0.38D);
                brushable.unpackLootTable(player);
                helper.assertTrue(!brushable.getItem().isEmpty() && !D4CSaintCorpse.isCorpse(brushable.getItem()),
                        "PALM_NONFINAL: a nonfinal miss must fall through to normal archaeology");
            }
            var saved = D4CPalmArchaeologyData.get(level).save(new CompoundTag(), level.registryAccess());
            level.getDataStorage().set(D4CPalmArchaeologyData.NAME,
                    D4CPalmArchaeologyData.load(saved, level.registryAccess()));
            BlockPos firstPos = local.getFirst().getBlockPos();
            level.setBlockAndUpdate(firstPos, Blocks.AIR.defaultBlockState());
            placePalmSite(level, firstPos);
            seedArm(player, 0.90D, 1.0D);
            last.unpackLootTable(player);
            assertGenuine(helper, registry, last);
            helper.assertTrue(other.getItem().isEmpty() && extra.getItem().isEmpty(),
                    "PALM_LOCAL_PITY: another Palm or a non-authored block took part in the pity roll");
        });
    }

    @GameTest(template = "empty", batch = "d4c_plain_palm")
    public static void plainPalmArmDoesNotUseTheRegistry(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = D4CCorpseTestPlayers.silent(helper, "PlainArm", new Vec3(1.5, 2, 1.5));
        var registry = D4CCorpseRegistry.get(level.getServer());
        long revision = registry.revision();
        boolean unique = D4CConfig.CORPSE_UNIQUENESS.get();
        double chance = D4CConfig.DEVIL_PALM_LEFT_ARM_CHANCE.get();
        try (var ignored = D4CCorpseRegistry.enforceForGameTest()) {
            D4CConfig.CORPSE_UNIQUENESS.set(false);
            D4CConfig.DEVIL_PALM_LEFT_ARM_CHANCE.set(1.0D);
            var brush = placePalmSite(level, helper.absolutePos(new BlockPos(1, 2, 1)));
            brush.unpackLootTable(player);
            helper.assertTrue(brush.getItem().is(D4CAddon.SAINT_CORPSE_LEFT_ARM.get())
                            && !brush.getItem().has(D4CSaintCorpse.TOKEN.get()) && registry.revision() == revision,
                    "The Palm did not give an ordinary Left Arm with uniqueness disabled");
        }
        finally {
            D4CConfig.DEVIL_PALM_LEFT_ARM_CHANCE.set(chance);
            D4CConfig.CORPSE_UNIQUENESS.set(unique);
            player.discard();
        }
        helper.succeed();
    }

    private static void withBrusher(GameTestHelper helper, BiConsumer<ServerPlayer, D4CCorpseRegistry> test) {
        var level = helper.getLevel();
        var saved = ServerSavedData.get(level.getServer());
        boolean found = saved.foundFirstArrows;
        try {
            D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                var player = D4CCorpseTestPlayers.silent(helper, "ArchaeologyTest", new Vec3(1.5D, 2, 1.5D));
                var arrow = JojoModLivingVariables.get(player);
                arrow.foundAnArrow = true;
                arrow.findMoreArrowsTimer = 0;
                test.accept(player, registry);
            });
        }
        finally {
            saved.foundFirstArrows = found;
        }
        helper.succeed();
    }

    private static BrushableBlockEntity place(GameTestHelper helper, int x) {
        return place(helper.getLevel(), helper.absolutePos(new BlockPos(x, 2, 1)));
    }

    private static BrushableBlockEntity place(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.below(), Blocks.SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.SUSPICIOUS_SAND.defaultBlockState());
        return (BrushableBlockEntity) level.getBlockEntity(pos);
    }

    private static BrushableBlockEntity placePalmSite(ServerLevel level, BlockPos pos) {
        var brushable = place(level, pos);
        brushable.setLootTable(D4CDevilPalms.ARCHAEOLOGY, 1L);
        return brushable;
    }

    private static void assertGenuine(GameTestHelper helper, D4CCorpseRegistry registry, BrushableBlockEntity brushable) {
        var stack = brushable.getItem();
        var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        var entry = registry.entry(arm);
        helper.assertTrue(stack.is(arm) && token != null && token.equals(entry.token())
                        && registry.ordinaryUsed(arm) == 1 && brushable.getBlockPos().equals(entry.pos()),
                "ARM_TOKEN: brushing must issue exactly one genuine Left Arm at the block position");
    }

    private static void seedArm(ServerPlayer player, double low, double high) {
        for (long seed = 0L; seed < 100_000L; seed++) {
            double draw = new LegacyRandomSource(seed).nextDouble();
            if (draw >= low && draw < high) {
                player.getRandom().setSeed(seed);
                return;
            }
        }
        throw new AssertionError("No fixture seed in the requested Left Arm roll range");
    }

    private static void seedArrow(ServerPlayer player) {
        var arrow = JojoModLivingVariables.get(player);
        arrow.foundAnArrow = false;
        arrow.findMoreArrowsTimer = 1;
        OOPMoment.RANDOM.setSeed(ARROW_WIN);
    }

    private static long arrowSeed() {
        for (long seed = 0L; seed < 100_000L; seed++) {
            if (new LegacyRandomSource(seed).nextInt(4) == 0) {
                return seed;
            }
        }
        throw new AssertionError("No fixture seed for a successful Stand Arrow roll");
    }
}
