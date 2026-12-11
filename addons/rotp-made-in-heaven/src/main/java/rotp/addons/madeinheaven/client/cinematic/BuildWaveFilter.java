package rotp.addons.madeinheaven.client.cinematic;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.client.cosmos.CosmosPlateBuilder;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** The formation's two meshes on the same plates: the plate builder's filter of each wave (BuildWaveClassifier). */
@OnlyIn(Dist.CLIENT)
final class BuildWaveFilter {
    // the builders read it off the render thread
    private static final Map<BlockState, BuildWaveClassifier.Wave> WAVES = new ConcurrentHashMap<>();

    private BuildWaveFilter() {}

    static BuildWaveClassifier.Wave of(BlockState state) {
        return WAVES.computeIfAbsent(state, BuildWaveFilter::classify);
    }

    /** The coarse far cells, which have no blocks of their own, go with the ground. */
    static CosmosPlateBuilder.Filter filter(BuildWaveClassifier.Wave wave) {
        return new CosmosPlateBuilder.Filter(state -> of(state) == wave, wave == BuildWaveClassifier.Wave.TERRAIN);
    }

    /** Tags change with a world's data packs. */
    static void forget() {
        WAVES.clear();
    }

    private static BuildWaveClassifier.Wave classify(BlockState state) {
        List<String> tags = state.getTags().map(tag -> tag.location().toString()).toList();
        return BuildWaveClassifier.classify(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), tags,
                state.getBlock() instanceof LiquidBlock);
    }
}
