package rotp.addons.d4c.world;

import java.util.function.LongPredicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/** Predicts a natural Palm from the same spread and biome samples as world generation, without loading a chunk. */
public final class D4CPalmLocator {
    private static final int MAX_RING = 8;

    /** Whether a predicted start may really be there; a pure prediction always says yes. */
    @FunctionalInterface
    public interface Presence {
        boolean mayHold(ChunkPos chunk, Structure palm, StructurePlacement placement);
    }

    public static final Presence PREDICTED = (chunk, palm, placement) -> true;

    private D4CPalmLocator() {}

    @Nullable
    public static ChunkPos find(ServerLevel level, ChunkPos origin, LongPredicate skipped) {
        var chunks = level.getChunkSource();
        return find(chunks.getGenerator(), chunks.randomState(), chunks.getGeneratorState(),
                level.getServer().getWorldData().worldGenOptions(), origin, skipped, recorded(level));
    }

    // A chunk generated before the Palm existed keeps a saved record without it; only unexplored ones stay predicted.
    public static Presence recorded(ServerLevel level) {
        return (chunk, palm, placement) -> level.structureManager()
                .checkStructurePresence(chunk, palm, placement, false) != StructureCheckResult.START_NOT_PRESENT;
    }

    @Nullable
    public static ChunkPos find(ChunkGenerator generator, RandomState random, ChunkGeneratorStructureState structures,
            WorldOptions options, ChunkPos origin, LongPredicate skipped, Presence present) {
        if (!options.generateStructures()) {
            return null;
        }
        // A registered set is not one the generator places: a preset such as a superflat world can leave it out.
        for (var holder : structures.possibleStructureSets()) {
            if (!holder.is(DevilPalmStructure.SET)) {
                continue;
            }
            if (!(holder.value().placement() instanceof RandomSpreadStructurePlacement spread)) {
                return null;
            }
            for (var entry : holder.value().structures()) {
                if (entry.structure().value() instanceof DevilPalmStructure palm) {
                    return search(generator, random, structures, origin, skipped, spread, palm, present);
                }
            }
            return null;
        }
        return null;
    }

    @Nullable
    private static ChunkPos search(ChunkGenerator generator, RandomState random,
            ChunkGeneratorStructureState structures, ChunkPos origin, LongPredicate skipped,
            RandomSpreadStructurePlacement spread, DevilPalmStructure palm, Presence present) {
        long seed = structures.getLevelSeed();
        int spacing = spread.spacing();
        int cellX = Math.floorDiv(origin.x, spacing);
        int cellZ = Math.floorDiv(origin.z, spacing);
        var biomes = generator.getBiomeSource();
        var sampler = random.sampler();
        int seaLevel = generator.getSeaLevel();
        for (int ring = 0; ring <= MAX_RING; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    ChunkPos candidate = spread.getPotentialStructureChunk(seed,
                            (cellX + dx) * spacing, (cellZ + dz) * spacing);
                    if (!skipped.test(candidate.toLong())
                            && spread.isStructureChunk(structures, candidate.x, candidate.z)
                            && DevilPalmStructure.isPalm(biomes, sampler, seaLevel, palm.biomes()::contains, spread,
                                    seed, candidate, palm.footprintRadius())
                            && present.mayHold(candidate, palm, spread)) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }
}
