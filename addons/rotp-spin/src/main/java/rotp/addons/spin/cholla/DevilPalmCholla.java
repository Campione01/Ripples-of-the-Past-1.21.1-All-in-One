package rotp.addons.spin.cholla;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import rotp.addons.spin.config.ChollaWorldgenConfig;

/** The decoration step is the only writer. Every decision depends on the seed and generation inputs. */
final class DevilPalmCholla {
    private static final ResourceLocation PALM = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "devil_palm");
    private static final int START_RADIUS = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES)
            .directDependencies().getRadiusOf(ChunkStatus.STRUCTURE_STARTS);

    private DevilPalmCholla() {}

    @Nullable
    static ChunkPos nearbyStart(WorldGenLevel level, ChunkPos owner) {
        int radius = Math.min(START_RADIUS, ChollaWorldgenConfig.DEVIL_PALM_RADIUS_CHUNKS.get());
        if (radius == 0) return null;
        StructureSet set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(PALM);
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement spread)) return null;

        // A spread cell can only start a structure in [0, spacing - separation). The Palm uses
        // spacing >= 32, so a diameter of at most 16 touches at most two cells on each axis.
        int spacing = spread.spacing();
        int width = spacing - spread.separation();
        int lastX = Math.floorDiv(owner.x + radius, spacing);
        int lastZ = Math.floorDiv(owner.z + radius, spacing);
        for (int cx = Math.floorDiv(owner.x - radius, spacing); cx <= lastX; cx++) {
            int x = cx * spacing;
            if (x + width <= owner.x - radius) continue;
            for (int cz = Math.floorDiv(owner.z - radius, spacing); cz <= lastZ; cz++) {
                int z = cz * spacing;
                if (z + width <= owner.z - radius) continue;
                ChunkPos start = spread.getPotentialStructureChunk(level.getSeed(), x, z);
                int dx = owner.x - start.x;
                int dz = owner.z - start.z;
                if (dx * dx + dz * dz > radius * radius) continue;
                BlockPos center = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, owner.getMiddleBlockPosition(0));
                if (!ChollaPatchFeature.eligibleDesert(level.getBiome(center))) return null;
                Structure palm = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(PALM);
                if (palm != null && hasStart(level, palm, start.x, start.z)) return start;
            }
        }
        return null;
    }

    static boolean place(WorldGenLevel level, ChunkPos owner, ChunkPos start) {
        int radius = Math.min(START_RADIUS, ChollaWorldgenConfig.DEVIL_PALM_RADIUS_CHUNKS.get());
        if (!selected(level, start, owner, radius)) return false;
        if (plantPatch(level, owner, start, radius)) return true;

        // Only a selected chunk with inadequate ground consults writable neighbours.
        // Try the outer edge first, then either flank and the inner edge.
        int dx = owner.x - start.x;
        int dz = owner.z - start.z;
        int x = Math.abs(dx) >= Math.abs(dz) ? Integer.signum(dx) : 0;
        int z = x == 0 ? Integer.signum(dz) : 0;
        return plantPatch(level, new ChunkPos(owner.x + x, owner.z + z), start, radius)
                || plantPatch(level, new ChunkPos(owner.x - z, owner.z + x), start, radius)
                || plantPatch(level, new ChunkPos(owner.x + z, owner.z - x), start, radius)
                || plantPatch(level, new ChunkPos(owner.x - x, owner.z - z), start, radius);
    }

    private static boolean selected(WorldGenLevel level, ChunkPos start, ChunkPos owner, int radius) {
        RandomSource random = randomAt(level, start);
        int min = ChollaWorldgenConfig.DEVIL_PALM_PATCHES_MIN.get();
        int max = Math.max(min, ChollaWorldgenConfig.DEVIL_PALM_PATCHES_MAX.get());
        int count = Math.min(random.nextIntBetweenInclusive(min, max), radius == 1 ? 4 : 8);
        double turn = Math.PI * 2;
        double phase = random.nextDouble() * turn;
        for (int i = 0; i < count; i++) {
            // Keep small radii on distinct grid directions. At normal radii, reserve room for
            // rounding and stay outside the structure's central 3 by 3 footprint.
            double angle = phase + turn * i / count;
            if (radius <= 2) {
                int directions = radius == 1 ? 4 : 8;
                angle = Math.round(angle * directions / turn) * turn / directions;
            }
            double reach = radius <= 2 ? radius : 2.25 + random.nextDouble() * (radius - 3);
            int dx = (int) Math.round(Math.cos(angle) * reach);
            int dz = (int) Math.round(Math.sin(angle) * reach);
            ChunkPos outer = new ChunkPos(start.x + dx, start.z + dz);
            if (radius <= 3) {
                if (outer.equals(owner)) return true;
                continue;
            }
            ChunkPos inner = new ChunkPos(start.x + (int) Math.round(Math.cos(angle) * 2.25),
                    start.z + (int) Math.round(Math.sin(angle) * 2.25));
            if (!owner.equals(outer) && !owner.equals(inner)) continue;
            // Both candidate chunks see exactly the same biome-source sample, without reading
            // one another's terrain or requesting a BIOMES chunk outside the decoration region.
            boolean desert = ChollaPatchFeature.eligibleDesert(level.getUncachedNoiseBiome(
                    QuartPos.fromBlock(outer.getMiddleBlockX()), QuartPos.fromBlock(level.getSeaLevel()),
                    QuartPos.fromBlock(outer.getMiddleBlockZ())));
            if (owner.equals(desert ? outer : inner)) return true;
        }
        return false;
    }

    private static RandomSource randomAt(WorldGenLevel level, ChunkPos pos) {
        return RandomSource.create(level.getSeed()).forkPositional().at(pos.getWorldPosition());
    }

    private static boolean hasStart(WorldGenLevel level, Structure palm, int x, int z) {
        ChunkAccess chunk = localChunk(level, x, z, ChunkStatus.STRUCTURE_STARTS);
        StructureStart start = chunk == null ? null : chunk.getStartForStructure(palm);
        return start != null && start.isValid() && start.getChunkPos().equals(chunk.getPos());
    }

    @Nullable
    private static ChunkAccess localChunk(WorldGenLevel level, int x, int z, ChunkStatus status) {
        return level instanceof WorldGenRegion region ? region.getChunk(x, z, status, false)
                : level.getLevel().getChunkSource().getChunkNow(x, z);
    }

    private static boolean plantPatch(WorldGenLevel level, ChunkPos target, ChunkPos start, int radius) {
        if (target.getChessboardDistance(start) > radius
                || localChunk(level, target.x, target.z, ChunkStatus.CARVERS) == null) return false;
        BlockState plant = ChollaContent.CACTUS.get().defaultBlockState();
        int reach = SectionPos.sectionToBlockCoord(radius);
        int min = ChollaWorldgenConfig.PLANTS_PER_PATCH_MIN.get();
        RandomSource random = randomAt(level, target);
        int count = random.nextIntBetweenInclusive(min, Math.max(min, ChollaWorldgenConfig.PLANTS_PER_PATCH_MAX.get()));
        int spread = ChollaWorldgenConfig.PATCH_XZ_SPREAD.get();
        int height = ChollaWorldgenConfig.PATCH_Y_SPREAD.get();
        List<BlockPos> sites = new ArrayList<>(count);
        List<BlockPos> patch = new ArrayList<>(count);

        // A random odd stride visits each column at most once. Stop as soon as the patch is complete.
        int columns = SectionPos.SECTION_SIZE * SectionPos.SECTION_SIZE;
        int first = random.nextInt(columns);
        int stride = random.nextInt(columns) | 1;
        for (int i = 0; i < columns && patch.size() < count; i++) {
            int column = (first + i * stride) % columns;
            int x = target.getBlockX(column % SectionPos.SECTION_SIZE);
            int z = target.getBlockZ(column / SectionPos.SECTION_SIZE);
            int dx = x - start.getMiddleBlockX();
            int dz = z - start.getMiddleBlockZ();
            if (dx * dx + dz * dz > reach * reach) continue;
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!ChollaPatchFeature.canPlant(level, pos, plant, true)) continue;
            sites.add(pos);
            if (patch.isEmpty() || close(patch.getFirst(), pos, spread, height)) patch.add(pos);
        }

        // A lone column on a ledge must not hide an otherwise suitable pocket.
        if (sites.size() < min) return false;
        for (int i = 1; patch.size() < min && i < sites.size(); i++) {
            BlockPos center = sites.get(i);
            patch.clear();
            for (BlockPos site : sites) {
                if (close(center, site, spread, height)) patch.add(site);
                if (patch.size() == count) break;
            }
        }
        if (patch.size() < min) return false;
        boolean placed = false;
        for (BlockPos site : patch) placed |= level.setBlock(site, plant, Block.UPDATE_CLIENTS);
        return placed;
    }

    private static boolean close(BlockPos center, BlockPos site, int spread, int height) {
        return Math.abs(site.getX() - center.getX()) <= spread && Math.abs(site.getZ() - center.getZ()) <= spread
                && Math.abs(site.getY() - center.getY()) <= height;
    }
}
