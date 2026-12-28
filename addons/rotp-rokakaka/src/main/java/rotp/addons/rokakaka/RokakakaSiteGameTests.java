package rotp.addons.rokakaka;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RokakakaSiteGameTests {
    private RokakakaSiteGameTests() {}

    @GameTest(template = "site_fixture")
    public static void orchardHasOneBurialAndOneShrine(GameTestHelper helper) {
        BlockPos center = place(helper, Sites.Kind.WALL_EYES);
        ServerLevel level = helper.getLevel();
        int burial = 0;
        int shrine = 0;
        int soil = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-7, -6, -7), center.offset(7, 6, 7))) {
            var state = level.getBlockState(pos);
            if (state.is(Content.block("wall_eyes_burial_soil"))) {
                helper.assertTrue(pos.equals(center.below()) && Plants.blessed(state), "Unblessed or misplaced burial soil");
                burial++;
            }
            if (state.is(Content.block("wall_eyes_soil")) && Plants.blessed(state)) soil++;
            if (state.is(Content.block("higashikata_shrine_stone"))) {
                shrine++;
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        helper.assertTrue(level.getBlockState(pos.offset(x, 1, z)).isAir()
                                && level.getBlockState(pos.offset(x, 2, z)).isAir(), "Blocked shrine basin");
                        helper.assertTrue(x == 0 && z == 0 || level.getBlockState(pos.offset(x, 0, z)).isAir(),
                                "The shrine is sunk into the basin's floor");
                    }
                }
                helper.assertTrue(level.getBlockState(pos.below()).is(Blocks.DEEPSLATE_TILES), "No floor under the shrine");
                helper.assertFalse(state.canOcclude(), "The shrine hides the faces of the blocks around it");
            }
        }
        helper.assertTrue(burial == 1 && shrine == 1 && soil == 24, "Missing Wall Eyes features");
        for (BlockPos trunk : List.of(center.offset(-5, 1, -4), center.offset(-5, 1, 3),
                center.offset(-2, 1, 5), center.offset(4, 1, 5))) {
            helper.assertTrue(Plants.validLog(level.getBlockState(trunk)), "Orchard tree cannot accept a graft");
        }
        helper.assertTrue(level.getBlockState(center.offset(5, 0, 4)).is(Blocks.SPRUCE_TRAPDOOR)
                && level.getBlockState(center.offset(5, -4, 4)).is(Blocks.LADDER), "No vault entrance");
        helper.succeed();
    }

    @GameTest(template = "site_fixture")
    public static void groveHasMatureTreeAndCrate(GameTestHelper helper) {
        BlockPos center = place(helper, Sites.Kind.GROVE);
        var lower = helper.getLevel().getBlockState(center.above());
        var upper = helper.getLevel().getBlockState(center.above(2));
        helper.assertTrue(lower.is(Content.block("rokakaka_tree_lower")) && upper.is(Content.block("rokakaka_tree_upper"))
                && lower.getValue(PlantBlock.FRUITS) == 2 && upper.getValue(PlantBlock.FRUITS) == 2
                && lower.getValue(PlantBlock.HAS_BRANCH) && upper.getValue(PlantBlock.HAS_BRANCH)
                && helper.getLevel().getBlockEntity(center.above()) instanceof PlantEntity, "Missing mature grove tree");
        helper.succeed();
    }

    @GameTest(template = "site_fixture")
    public static void labHasBrewingBenchAndCabinet(GameTestHelper helper) {
        BlockPos center = place(helper, Sites.Kind.LAB);
        helper.assertTrue(helper.getLevel().getBlockState(center.offset(-2, 2, -3)).is(Blocks.BREWING_STAND),
                "Missing brewing stand on the lab bench");
        helper.succeed();
    }

    private static BlockPos place(GameTestHelper helper, Sites.Kind kind) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(7, 7, 7));
        for (BlockPos floor : BlockPos.betweenClosed(center.offset(-7, -6, -7), center.offset(7, -6, 7))) {
            level.setBlock(floor, Blocks.STONE.defaultBlockState(), 2);
        }
        var context = StructurePieceSerializationContext.fromLevel(level);
        var original = new SitePiece(kind, center, 1.0);
        SitePiece piece = new SitePiece(context, original.createTag(context));
        var start = new ChunkPos(center);
        piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                RandomSource.create(72L), piece.getBoundingBox(), start, center);
        helper.assertTrue(level.getBlockEntity(piece.supplies()) instanceof RandomizableContainer chest
                && kind.loot.equals(chest.getLootTable()), kind + " has no assigned loot table");
        BlockPos floor = center.offset(3, 0, 2);
        helper.assertTrue(level.removeBlock(floor, false) && level.getBlockState(floor).isAir(),
                "Could not remove a floor block at " + kind);
        SitePiece restored = new SitePiece(context, piece.createTag(context));
        restored.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                RandomSource.create(73L), restored.getBoundingBox(), start, center);
        helper.assertTrue(level.getBlockState(floor).isAir(), kind + " rebuilt its floor after reload");
        return center;
    }

    @GameTest(template = "empty")
    public static void siteChestBounds(GameTestHelper helper) {
        for (int extra = 0; extra <= 1; extra++) {
            double draw = extra == 0 ? 0.5 : Math.nextDown(0.5);
            var shed = roll(helper, Sites.Kind.WALL_EYES.loot, draw);
            helper.assertTrue(count(shed, "appraiser_loupe") == 1 && count(shed, "cultivation_pot") == 1
                    && count(shed, "rokakaka_branch") == 1 && count(shed, "grafting_tape") == 2 + extra
                    && count(shed, "rokakaka_pit") == 0,
                    "Incorrect shed supplies at " + draw);
            var crate = roll(helper, Sites.Kind.GROVE.loot, draw);
            helper.assertTrue(count(crate, "grafting_tape") == 1 + extra && count(crate, "rokakaka_pit") == 1,
                    "Incorrect crate supplies at " + draw);
            double pitDraw = extra == 0 ? 1.0 : Math.nextDown(1.0);
            var pitBoundary = roll(helper, Sites.Kind.GROVE.loot, pitDraw);
            helper.assertTrue(count(pitBoundary, "grafting_tape") == 1 && count(pitBoundary, "rokakaka_pit") == extra,
                    "Incorrect crate supplies at " + pitDraw);
            var cabinet = roll(helper, Sites.Kind.LAB.loot, draw);
            helper.assertTrue(count(cabinet, "rokakaka_6251_vial") == 1 + 2 * extra && count(cabinet, "rokakaka_pit") == 0,
                    "Incorrect cabinet supplies at " + draw);
            double otherDraw = extra == 0 ? Math.nextDown(0.5) : 0.5;
            var mixed = roll(helper, Sites.Kind.LAB.loot, draw, otherDraw);
            helper.assertTrue(count(mixed, "rokakaka_6251_vial") == 2 && count(mixed, "rokakaka_pit") == 0,
                    "Expected independent vial rolls at " + draw + " and " + otherDraw);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shipwreckSupplyOnly(GameTestHelper helper) {
        var hit = roll(helper, BuiltInLootTables.SHIPWRECK_SUPPLY, Math.nextDown(0.01));
        helper.assertTrue(count(hit, "rokakaka_pit") == 1
                && hit.stream().anyMatch(stack -> !stack.is(Content.item("rokakaka_pit"))),
                "Missing pit or vanilla supplies");
        helper.assertTrue(count(roll(helper, BuiltInLootTables.SHIPWRECK_SUPPLY, 0.01), "rokakaka_pit") == 0,
                "The shipwreck chance includes its upper bound");
        for (var key : List.of(BuiltInLootTables.SHIPWRECK_TREASURE, BuiltInLootTables.SHIPWRECK_MAP)) {
            // Inspect the attached pool without asking the exploration-map function to search unloaded terrain.
            var table = helper.getLevel().getServer().reloadableRegistries().getLootTable(key);
            helper.assertTrue(table.getPool(RokakakaAddon.id("shipwreck_pit").toString()) == null,
                    "Pit outside the supply chest");
        }
        helper.succeed();
    }

    private static int count(List<ItemStack> loot, String path) {
        return loot.stream().filter(stack -> stack.is(Content.item(path))).mapToInt(ItemStack::getCount).sum();
    }

    private static List<ItemStack> roll(GameTestHelper helper, ResourceKey<LootTable> key,
            double... draws) {
        ServerLevel level = helper.getLevel();
        var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)))
                .create(LootContextParamSets.CHEST);
        return level.getServer().reloadableRegistries().getLootTable(key).getRandomItems(params,
                new LegacyRandomSource(779L) {
                    private int index;

                    @Override
                    public double nextDouble() {
                        return draws[Math.min(index++, draws.length - 1)];
                    }
                });
    }
}
