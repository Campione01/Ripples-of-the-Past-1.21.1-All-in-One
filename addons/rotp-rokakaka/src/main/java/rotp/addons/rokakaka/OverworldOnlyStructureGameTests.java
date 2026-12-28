package rotp.addons.rokakaka;

import java.util.stream.Stream;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverworldOnlyStructureGameTests {
    private OverworldOnlyStructureGameTests() {}

    @GameTest(template = "empty")
    public static void parallelGeneratorSpawnsNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().overworld();
        Sites.Kind grove = Sites.Kind.GROVE;
        var world = RokakakaDensityEvidenceGameTests.World.create(level, 31L);
        ChunkPos chunk = RokakakaConfigUnitTests.placement(level, grove).candidate(31L, 0, 0);
        var site = RokakakaConfigUnitTests.structure(level, grove);
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        var jungle = registry.getHolderOrThrow(Biomes.JUNGLE);
        var plains = registry.getHolderOrThrow(Biomes.PLAINS);
        // GameTest uses a flat Overworld. Give every generator the same isolated jungle at the candidate.
        BiomeSource island = new BiomeSource() {
            @Override
            protected MapCodec<? extends BiomeSource> codec() {
                return MapCodec.unit(this);
            }

            @Override
            protected Stream<Holder<Biome>> collectPossibleBiomes() {
                return Stream.of(jungle, plains);
            }

            @Override
            public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
                return Math.abs(QuartPos.toBlock(x) - chunk.getMiddleBlockX()) <= 16
                        && Math.abs(QuartPos.toBlock(z) - chunk.getMiddleBlockZ()) <= 16 ? jungle : plains;
            }
        };
        java.util.function.Function<ChunkGenerator, Structure.GenerationContext> context = generator ->
                new Structure.GenerationContext(level.registryAccess(), generator, island, world.random(),
                        level.getStructureManager(), 31L, chunk, level, site.biomes()::contains);
        var here = context.apply(level.getChunkSource().getGenerator());
        var other = context.apply(world.generator());
        helper.assertTrue(site.findGenerationPoint(here).isPresent(), "Live Overworld generator was rejected");
        helper.assertTrue(site.terrain(other, RokakakaConfigUnitTests.placement(level, grove)).isPresent(),
                "The cloned preset must pass the same terrain checks");
        helper.assertTrue(site.findGenerationPoint(other).isEmpty(), "Another Overworld preset generated a grove");
        var parallel = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "parallel_world")));
        if (parallel != null) {
            helper.assertTrue(site.findGenerationPoint(context.apply(parallel.getChunkSource().getGenerator())).isEmpty(),
                    "Parallel world generated a grove");
        }
        helper.succeed();
    }
}
