package rotp.addons.spicegirl.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.spicegirl.SpiceGirlAddon;
import rotp.addons.spicegirl.entity.SpiceGirlStandEntity;
import rotp.core.api.stand.StandUserSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

public final class SpiceGirlSoftAreaService {
    public static final int DURATION_TICKS = 450;
    public static final int AREA_RADIUS = 1;
    private static final int MAX_AREA_RADIUS = 2;

    private SpiceGirlSoftAreaService() {}

    public static boolean mark(
            ServerPlayer owner,
            SpiceGirlStandEntity stand,
            BlockPos center) {
        if (!(owner.level() instanceof ServerLevel level)
                || stand != SpiceGirlAddon.activeStand(owner)
                || center == null
                || center.distSqr(owner.blockPosition())
                        > SpiceGirlAddon.MAX_RANGE
                                * SpiceGirlAddon.MAX_RANGE
                                * Mth.square(StandUserSize.stand(owner).rangeScale())) {
            return false;
        }

        int radius = Mth.clamp(
                Math.round(AREA_RADIUS * StandUserSize.stand(owner).moveSizeScale()),
                AREA_RADIUS, MAX_AREA_RADIUS);
        List<BlockPos> positions =
                areaPositions(center, radius);
        if (positions.stream().anyMatch(
                position -> loadedChunk(level, position) == null)) {
            return false;
        }

        SoftAreaIndexState.World index =
                SpiceGirlAddon.softAreaIndex(level);
        long gameTime = level.getGameTime();
        long expiresAt =
                gameTime + DURATION_TICKS;
        if (!index.upsertArea(
                positions,
                owner.getUUID(),
                stand.getUUID(),
                expiresAt,
                gameTime)) {
            return false;
        }

        SpiceGirlAddon.softAreaState(owner).set(
                positions,
                stand.getUUID(),
                level.dimension().location(),
                expiresAt);
        emitAreaFeedback(level, center, radius);
        return true;
    }

    public static boolean isSoftArea(
            ServerLevel level, BlockPos position) {
        return controllerAt(level, position) != null;
    }

    @Nullable
    public static SoftAreaIndexState.Entry controllerAt(
            ServerLevel level, BlockPos position) {
        if (level == null || position == null) {
            return null;
        }
        if (loadedChunk(level, position) == null
                || !level.hasData(SpiceGirlAddon.SOFT_AREA_INDEX)) {
            return null;
        }
        List<SoftAreaIndexState.Entry> entries =
                SpiceGirlAddon.softAreaIndex(level)
                        .entriesAt(position, level.getGameTime());
        return entries.isEmpty() ? null : entries.get(0);
    }

    @Nullable
    public static SoftAreaState validate(ServerPlayer owner) {
        if (owner == null
                || !owner.hasData(SpiceGirlAddon.SOFT_AREA)) {
            return null;
        }
        SoftAreaState state =
                SpiceGirlAddon.softAreaState(owner);
        if (!state.isActive()) {
            return null;
        }
        if (!(owner.level() instanceof ServerLevel level)
                || !owner.isAlive()
                || owner.isRemoved()
                || owner.isSpectator()
                || !level.dimension().location().equals(
                        state.dimension())
                || level.getGameTime() >= state.expiresAt()) {
            clearOwner(owner);
            return null;
        }
        return state;
    }

    public static void removeBlock(
            ServerLevel level, BlockPos position) {
        if (loadedChunk(level, position) == null
                || !level.hasData(SpiceGirlAddon.SOFT_AREA_INDEX)) {
            return;
        }
        SpiceGirlAddon.softAreaIndex(level).removePosition(position);
    }

    public static int removeAreasOfOthers(
            ServerLevel level, AABB region, Predicate<UUID> keepOwner) {
        if (!level.hasData(SpiceGirlAddon.SOFT_AREA_INDEX)) {
            return 0;
        }
        return SpiceGirlAddon.softAreaIndex(level)
                .removeOthersIn(region, keepOwner);
    }

    // Owner state is bookkeeping; world entries expire independently.
    public static boolean clearOwner(ServerPlayer owner) {
        if (owner == null
                || !owner.hasData(SpiceGirlAddon.SOFT_AREA)) {
            return false;
        }
        return SpiceGirlAddon.softAreaState(owner).clear();
    }

    private static List<BlockPos> areaPositions(
            BlockPos center, int radius) {
        List<BlockPos> positions =
                new ArrayList<>(SoftAreaState.MAX_POSITIONS);
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius;
                    y <= radius; y++) {
                for (int z = -radius;
                        z <= radius; z++) {
                    positions.add(
                            center.offset(x, y, z));
                }
            }
        }
        return positions;
    }

    @Nullable
    private static LevelChunk loadedChunk(
            ServerLevel level, BlockPos position) {
        return level.getChunkSource().getChunkNow(
                position.getX() >> 4,
                position.getZ() >> 4);
    }

    private static void emitAreaFeedback(
            ServerLevel level, BlockPos center, int radius) {
        for (int x = -radius; x <= radius; x += radius) {
            for (int y = -radius;
                    y <= radius; y += radius) {
                for (int z = -radius;
                        z <= radius; z += radius) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue;
                    }
                    BlockPos position =
                            center.offset(x, y, z);
                    level.sendParticles(
                            ParticleTypes.CLOUD,
                            position.getX() + 0.5D,
                            position.getY() + 0.5D,
                            position.getZ() + 0.5D,
                            3,
                            0.2D * radius,
                            0.2D * radius,
                            0.2D * radius,
                            0.02D);
                }
            }
        }
        level.playSound(
                null,
                center,
                SoundEvents.HONEY_BLOCK_PLACE,
                SoundSource.BLOCKS,
                1.0F,
                0.8F + level.random.nextFloat() * 0.4F);
    }
}
