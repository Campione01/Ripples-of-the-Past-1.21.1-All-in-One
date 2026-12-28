package rotp.addons.twoh.client.overwrite.placed;

import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

/**
 * A level as it is drawn, for a block that looks around before it says what it looks like itself. Some change the world when they
 * are asked that, as bamboo does under taller bamboo: through this one nothing happens to the level.
 */
@SuppressWarnings("deprecation")
final class DrawnView implements LevelAccessor {
    private final Level level;

    DrawnView(Level level) {
        this.level = level;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return DrawnCells.plain(level, pos, level.getBlockState(pos));
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return getBlockState(pos) == level.getBlockState(pos) ? level.getBlockEntity(pos) : null;
    }

    @Override public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) { return test.test(getBlockState(pos)); }
    @Override public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) { return test.test(getFluidState(pos)); }

    // ---- as the level itself
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { return level.getChunk(x, z, status, load); }
    @Override public boolean hasChunk(int x, int z) { return level.hasChunk(x, z); }
    @Override public ChunkSource getChunkSource() { return level.getChunkSource(); }
    @Override public int getHeight(Heightmap.Types kind, int x, int z) { return level.getHeight(kind, x, z); }
    @Override public int getSeaLevel() { return level.getSeaLevel(); }
    @Override public WorldBorder getWorldBorder() { return level.getWorldBorder(); }
    @Override public DimensionType dimensionType() { return level.dimensionType(); }
    @Override public BiomeManager getBiomeManager() { return level.getBiomeManager(); }
    @Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return level.getUncachedNoiseBiome(x, y, z); }
    @Override public RegistryAccess registryAccess() { return level.registryAccess(); }
    @Override public FeatureFlagSet enabledFeatures() { return level.enabledFeatures(); }
    @Override public LevelData getLevelData() { return level.getLevelData(); }
    @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) { return level.getCurrentDifficultyAt(pos); }
    @Override public int getSkyDarken() { return level.getSkyDarken(); }
    @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
    @Override public float getShade(Direction side, boolean shaded) { return level.getShade(side, shaded); }
    @Override public RandomSource getRandom() { return level.getRandom(); }
    @Override public List<? extends Player> players() { return level.players(); }

    @Override
    public List<Entity> getEntities(@Nullable Entity but, AABB where, Predicate<? super Entity> test) {
        return level.getEntities(but, where, test);
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> kind, AABB where, Predicate<? super T> test) {
        return level.getEntities(kind, where, test);
    }

    // ---- nothing happens
    @Override public boolean isClientSide() { return true; }
    @Nullable @Override public MinecraftServer getServer() { return null; }
    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) { return false; }
    @Override public boolean removeBlock(BlockPos pos, boolean moving) { return false; }
    @Override public boolean destroyBlock(BlockPos pos, boolean drops, @Nullable Entity breaker, int recursion) { return false; }
    @Override public long nextSubTickCount() { return 0; }
    @Override public LevelTickAccess<Block> getBlockTicks() { return BlackholeTickAccess.emptyLevelList(); }
    @Override public LevelTickAccess<Fluid> getFluidTicks() { return BlackholeTickAccess.emptyLevelList(); }
    @Override public void playSound(@Nullable Player but, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}
    @Override public void addParticle(ParticleOptions particle, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {}
    @Override public void levelEvent(@Nullable Player but, int event, BlockPos pos, int data) {}
    @Override public void gameEvent(Holder<GameEvent> event, Vec3 at, GameEvent.Context context) {}
}
