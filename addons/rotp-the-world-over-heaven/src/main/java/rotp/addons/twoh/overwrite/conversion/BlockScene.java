package rotp.addons.twoh.overwrite.conversion;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
 * A few blocks over a floor of stone and nothing else, for asking a block what it does there. Nothing in it changes, it only
 * notes what was asked. Whoever wants more of a world fails here. Both sides, for one thread.
 */
final class BlockScene implements LevelAccessor {
    private final Map<BlockPos, BlockState> blocks;
    private final int floorY;
    /** The empty cells that somebody looked into. */
    final Set<BlockPos> lookedInto = new HashSet<>();
    private final RandomSource random = RandomSource.create();
    private boolean broken;

    BlockScene(Map<BlockPos, BlockState> blocks, int floorY) {
        this.blocks = blocks;
        this.floorY = floorY;
    }

    BlockState at(BlockPos pos) {
        BlockState there = blocks.get(pos);
        return there != null ? there : (pos.getY() == floorY ? Blocks.STONE : Blocks.AIR).defaultBlockState();
    }

    /** Whether the block in this cell is still there after it has heard of the neighbour on that side. */
    boolean stays(BlockPos cell, Direction side) {
        broken = false;
        BlockState block = blocks.get(cell);
        BlockPos beside = cell.relative(side);
        return block.updateShape(side, at(beside), this, cell, beside).is(block.getBlock()) && !broken;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState there = at(pos);
        if (there.isAir()) lookedInto.add(pos.immutable());
        return there;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return at(pos).getFluidState();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> state) {
        return state.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> state) {
        return state.test(getFluidState(pos));
    }

    @Override
    @Nullable
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        broken = true;
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean isMoving) {
        broken = true;
        return true;
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean dropBlock, @Nullable Entity entity, int recursionLeft) {
        broken = true;
        return true;
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public void scheduleTick(BlockPos pos, Block block, int delay) {}

    @Override
    public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {}

    @Override
    public long nextSubTickCount() {
        return 0;
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    @Nullable
    public MinecraftServer getServer() {
        return null;
    }

    @Override
    public void playSound(@Nullable Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {}

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}

    @Override
    public List<Entity> getEntities(@Nullable Entity entity, AABB area, Predicate<? super Entity> predicate) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> kind, AABB area, Predicate<? super T> predicate) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    @Nullable
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean nonnull) {
        if (nonnull) throw missing("chunks");
        return null;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return floorY + 1;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public int getSeaLevel() {
        return floorY;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return new WorldBorder();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return FeatureFlags.DEFAULT_FLAGS;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        throw missing("difficulty");
    }

    @Override
    public LevelData getLevelData() {
        throw missing("level data");
    }

    @Override
    public ChunkSource getChunkSource() {
        throw missing("chunks");
    }

    @Override
    public LevelLightEngine getLightEngine() {
        throw missing("light");
    }

    @Override
    public BiomeManager getBiomeManager() {
        throw missing("biomes");
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        throw missing("biomes");
    }

    @Override
    public DimensionType dimensionType() {
        throw missing("dimension");
    }

    @Override
    public RegistryAccess registryAccess() {
        throw missing("registries");
    }

    private static UnsupportedOperationException missing(String what) {
        return new UnsupportedOperationException("There are no " + what + " here");
    }
}
