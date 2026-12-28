package rotp.addons.rokakaka;

import java.util.List;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RokakakaConfigUnitTests {
    private RokakakaConfigUnitTests() {}

    static SitePlacement placement(ServerLevel level, Sites.Kind kind) {
        return placement(level.registryAccess(), kind);
    }

    private static SitePlacement placement(RegistryAccess world, Sites.Kind kind) {
        return (SitePlacement) world.registryOrThrow(Registries.STRUCTURE_SET).getOrThrow(kind.set).placement();
    }

    static RokakakaStructure structure(ServerLevel level, Sites.Kind kind) {
        return (RokakakaStructure) level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(kind.structure).value();
    }

    @GameTest(template = "empty")
    public static void sitesEnabledAndValid(GameTestHelper helper) {
        for (Sites.Kind kind : Sites.Kind.values()) {
            var spread = placement(helper.getLevel(), kind);
            int expected = Math.max(kind.spacing.getDefault(), kind.separation.getDefault() / 2 + 1);
            int minimum = switch (kind) {
                case WALL_EYES -> 190;
                case GROVE -> 160;
                case LAB -> 166;
            };
            helper.assertTrue(kind.enabled.getDefault() && spread.enabled && spread.kind == kind,
                    "Disabled or mismatched structure set " + kind);
            helper.assertTrue(spread.spacing() == expected && spread.separation() < expected
                    && spread.separation() == Math.max(0, kind.separation.getDefault() - expected)
                    && spread.minimum == minimum && spread.footprint == (kind == Sites.Kind.WALL_EYES ? 10 : 8),
                    "Invalid separation or footprint for " + kind);
        }
        helper.assertTrue(SitePlacement.cellSpacing(80, 160) == 81 && SitePlacement.cellSpacing(96, 190) == 96
                && SitePlacement.cellSpacing(70, 16) == 70, "Wrong cell spacing for even separation");
        helper.assertTrue(SiteLoot.PIT.chance.getDefault() == 0.01 && SiteLoot.shipwreckEnabled.getDefault(),
                "Shipwreck defaults differ");
        helper.assertTrue(SiteLoot.GROVE_PIT.chance.getDefault() == 1.0
                && SiteLoot.LAB_THIRD_VIAL.chance.getDefault() == 0.5, "Grove and lab supply defaults differ");
        helper.succeed();
    }

    /** The settings wait for the world to be reopened: the sets of two more worlds in one run of the game. */
    @GameTest(template = "empty")
    public static void everyOpenedWorldTakesTheSiteSettings(GameTestHelper helper) {
        double fruit = SiteLoot.extraFruitChance.getRaw();
        for (Sites.Kind kind : Sites.Kind.values()) {
            boolean enabled = kind.enabled.getRaw();
            int spacing = kind.spacing.getRaw();
            int separation = kind.separation.getRaw();
            int radius = kind.radius.getRaw();
            String running = summary(helper.getLevel().registryAccess(), kind);
            try {
                set(kind, false, 300, 400, 3, 0.25);
                expect(helper, "the second world", kind, "false 300/100 400 3 0.25");
                set(kind, true, 50, 0, 0, 1.0);
                expect(helper, "the third world", kind, "true 50/0 0 0 1.0");
                helper.assertTrue(summary(helper.getLevel().registryAccess(), kind).equals(running),
                        "The running world changed its " + kind + " sites");
            }
            finally {
                // setters are memory-only: the config file is never saved here
                set(kind, enabled, spacing, separation, radius, fruit);
            }
        }
        helper.succeed();
    }

    private static void set(Sites.Kind kind, boolean enabled, int spacing, int separation, int radius, double fruit) {
        kind.enabled.set(enabled);
        kind.spacing.set(spacing);
        kind.separation.set(separation);
        kind.radius.set(radius);
        SiteLoot.extraFruitChance.set(fruit);
    }

    private static void expect(GameTestHelper helper, String world, Sites.Kind kind, String expected) {
        String actual = summary(RegistryDataLoader.load(helper.getLevel().getServer().getResourceManager(),
                helper.getLevel().registryAccess(), List.of(new RegistryDataLoader.RegistryData<>(
                        Registries.STRUCTURE_SET, StructureSet.DIRECT_CODEC, false))), kind);
        helper.assertTrue(actual.equals(expected),
                world + " places " + kind + " with " + actual + ", expected " + expected);
    }

    private static String summary(RegistryAccess world, Sites.Kind kind) {
        SitePlacement site = placement(world, kind);
        return site.enabled + " " + site.spacing() + "/" + site.separation() + " " + site.minimum + " " + site.footprint
                + " " + site.extraFruitChance;
    }

    @GameTest(template = "empty")
    public static void footprintRespectsBiomeRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        var plains = registry.getHolderOrThrow(Biomes.PLAINS);
        var shore = registry.getHolderOrThrow(Biomes.STONY_SHORE);
        var jungle = registry.getHolderOrThrow(Biomes.JUNGLE);
        var peaks = registry.getHolderOrThrow(Biomes.STONY_PEAKS);
        for (Sites.Kind kind : Sites.Kind.values()) {
            SitePlacement spread = placement(level, kind);
            var site = structure(level, kind);
            ChunkPos chunk = spread.candidate(218L, -1, 3);
            int cx = chunk.getMiddleBlockX();
            int cz = chunk.getMiddleBlockZ();
            var middle = switch (kind) {
                case WALL_EYES -> shore;
                case GROVE -> jungle;
                case LAB -> peaks;
            };
            RokakakaStructure.Samples good = (x, z) -> {
                if (x == cx && z == cz) return middle;
                if (Math.abs(x - cx) > spread.footprint || Math.abs(z - cz) > spread.footprint) return plains;
                return kind == Sites.Kind.WALL_EYES ? plains : middle;
            };
            helper.assertTrue(RokakakaStructure.accepts(spread, 218L, chunk, site.biomes()::contains, good),
                    "Incorrectly rejected valid " + kind + " corners");
            for (var invalid : java.util.List.of(Biomes.OCEAN, Biomes.RIVER)) {
                var bad = registry.getHolderOrThrow(invalid);
                helper.assertTrue(!RokakakaStructure.accepts(spread, 218L, chunk, site.biomes()::contains,
                        (x, z) -> x == cx - spread.footprint && z == cz + spread.footprint ? bad : good.at(x, z)),
                        "Accepted a water corner in " + kind);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void minimumSeparationHolds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        var plains = biomes.getHolderOrThrow(Biomes.PLAINS);
        int near = 0;
        int far = 0;
        for (Sites.Kind kind : Sites.Kind.values()) {
            SitePlacement spread = placement(level, kind);
            var allowed = structure(level, kind).biomes();
            var target = allowed.get(0);
            var flaw = kind == Sites.Kind.WALL_EYES ? biomes.getHolderOrThrow(Biomes.OCEAN) : plains;
            // A biome that fills the world: with no separation every candidate generates.
            var unseparated = new SitePlacement(kind, 0, spread.spacing(), 0);
            for (int cell = -3; cell <= 3; cell++) {
                helper.assertTrue(RokakakaStructure.accepts(unseparated, 777L, unseparated.candidate(777L, cell, cell),
                        allowed::contains, (x, z) -> target), "Zero separation still suppressed " + kind);
            }
            for (int laterX = -8; laterX <= 8; laterX++) {
                ChunkPos later = spread.candidate(777L, laterX, -5);
                for (int[] cell : new int[][] {{laterX - 1, -5}, {laterX - 1, -6}, {laterX, -6}, {laterX + 1, -6}}) {
                    ChunkPos earlier = spread.candidate(777L, cell[0], cell[1]);
                    boolean close = Math.max(Math.abs(earlier.x - later.x), Math.abs(earlier.z - later.z)) < spread.minimum;
                    if (close) near++;
                    else far++;
                    RokakakaStructure.Samples pair = (x, z) -> {
                        boolean left = Math.abs(x - earlier.getMiddleBlockX()) <= spread.footprint
                                && Math.abs(z - earlier.getMiddleBlockZ()) <= spread.footprint;
                        boolean right = Math.abs(x - later.getMiddleBlockX()) <= spread.footprint
                                && Math.abs(z - later.getMiddleBlockZ()) <= spread.footprint;
                        return left || right ? target : plains;
                    };
                    helper.assertTrue(RokakakaStructure.accepts(spread, 777L, earlier, allowed::contains, pair)
                            && RokakakaStructure.accepts(spread, 777L, later, allowed::contains, pair) == !close,
                            "Separation not applied: " + earlier + " vs " + later + ", minimum " + spread.minimum);
                    // A neighbour whose own footprint cannot generate does not suppress the later site.
                    RokakakaStructure.Samples flawed = (x, z) -> spread.footprint > 0
                            && x == earlier.getMiddleBlockX() - spread.footprint
                            && z == earlier.getMiddleBlockZ() - spread.footprint ? flaw : pair.at(x, z);
                    helper.assertTrue(spread.footprint == 0
                                    || RokakakaStructure.accepts(spread, 777L, later, allowed::contains, flawed),
                            "An ineligible neighbour suppressed " + later + " in " + kind);
                }
            }
        }
        helper.assertTrue(near > 0 && far > 0, "Fixture lacks near or far neighbours: " + near + "/" + far);
        helper.succeed();
    }
}
