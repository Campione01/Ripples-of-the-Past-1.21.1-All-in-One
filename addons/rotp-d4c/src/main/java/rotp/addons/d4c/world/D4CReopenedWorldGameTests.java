package rotp.addons.d4c.world;

import java.util.List;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.travel.D4CParallelLevels;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Settings that wait for the world to be reopened. Each test asks for them as opening a world does, for two more worlds
 * in one run of the game: every world must have the settings as they were when it was opened.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CReopenedWorldGameTests {
    private D4CReopenedWorldGameTests() {}

    @GameTest(template = "empty", batch = "d4c_reopened_palms")
    public static void everyOpenedWorldPlacesPalmsByTheSettings(GameTestHelper helper) {
        int spacing = D4CConfig.PALM_SPACING_CHUNKS.getRaw();
        int separation = D4CConfig.PALM_SEPARATION_CHUNKS.getRaw();
        int footprint = D4CConfig.PALM_FOOTPRINT_RADIUS.getRaw();
        try {
            set(100, 150, 24);
            expect(helper, "the second world", nextWorld(helper), 100, 50, 24);
            set(40, 16, 0);
            expect(helper, "the third world", nextWorld(helper), 40, 0, 0);
            expect(helper, "the running world", helper.getLevel().registryAccess(), 64, 63, 8);
        }
        finally {
            // setters are memory-only: the config file is never saved here
            set(spacing, separation, footprint);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_reopened_parallels")
    public static void everyOpenedWorldMakesTheParallelsTicked(GameTestHelper helper) {
        List<? extends String> before = D4CConfig.PARALLEL_DIMENSIONS.getRaw();
        try {
            for (ResourceKey<Level> ticked : List.of(Level.NETHER, Level.END)) {
                D4CConfig.PARALLEL_DIMENSIONS.set(List.of(ticked.location().toString()));
                List<ResourceLocation> planned = D4CParallelLevels.plan(helper.getLevel().getServer(),
                        D4CConfig.parallelDimensions()).stream().map(D4CParallelLevels.Planned::source).toList();
                helper.assertTrue(planned.equals(List.of(ticked.location())),
                        "With " + ticked.location() + " ticked the next world plans parallels of " + planned);
            }
        }
        finally {
            D4CConfig.PARALLEL_DIMENSIONS.set(before);
        }
        helper.succeed();
    }

    private static void set(int spacing, int separation, int footprint) {
        D4CConfig.PALM_SPACING_CHUNKS.set(spacing);
        D4CConfig.PALM_SEPARATION_CHUNKS.set(separation);
        D4CConfig.PALM_FOOTPRINT_RADIUS.set(footprint);
    }

    private static RegistryAccess nextWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        return RegistryDataLoader.load(level.getServer().getResourceManager(), level.registryAccess(), List.of(
                new RegistryDataLoader.RegistryData<>(Registries.STRUCTURE, Structure.DIRECT_CODEC, false),
                new RegistryDataLoader.RegistryData<>(Registries.STRUCTURE_SET, StructureSet.DIRECT_CODEC, false)));
    }

    private static void expect(GameTestHelper helper, String world, RegistryAccess registries,
            int cell, int separation, int footprint) {
        var placement = (DevilPalmPlacement) registries.registryOrThrow(Registries.STRUCTURE_SET)
                .getOrThrow(DevilPalmStructure.SET).placement();
        var palm = (DevilPalmStructure) registries.registryOrThrow(Registries.STRUCTURE)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE, D4CAddon.id("devil_palm")));
        helper.assertTrue(placement.spacing() == cell && placement.separation() == separation
                        && palm.footprintRadius() == footprint,
                world + " has cell " + placement.spacing() + ", separation " + placement.separation() + ", footprint "
                        + palm.footprintRadius() + ", expected " + cell + ", " + separation + ", " + footprint);
    }
}
