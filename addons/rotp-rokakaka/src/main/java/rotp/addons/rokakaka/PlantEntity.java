package rotp.addons.rokakaka;

import static rotp.addons.rokakaka.PlantBlock.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.LevelChunkTicks;

/** Absolute deadlines survive a save, a time rewind and carrying a plant in a pot. */
final class PlantEntity extends BlockEntity {
    static final long PERIOD = 72_000L, POT_PERIOD = 120_000L;
    private static final long SAP_WINDOW = PERIOD / 10;
    private static final int POT_LIMIT = 1;
    long nextFruitGameTime, nextBranchGameTime, harvestDeadlineGameTime;
    boolean mutated, geAccelerated;
    int remainingFruits;
    byte fruitsBorne;
    long site;
    ItemStack first = ItemStack.EMPTY, second = ItemStack.EMPTY;
    long burialDeadline;
    private boolean fruitReady;

    PlantEntity(BlockPos pos, BlockState state) {
        super(Content.PLANT_ENTITY.get(), pos, state);
    }

    private boolean mutatingGraft() {
        BlockState state = getBlockState();
        return state.is(Content.block(GRAFT)) && state.getValue(STATE) == Stage.MUTATING;
    }

    boolean nearRipe(long now) {
        long remaining = harvestDeadlineGameTime - now;
        return mutatingGraft() && remaining > 0 && remaining <= SAP_WINDOW;
    }

    // The block state carries the stage. Only its deadline is needed by chunk watchers.
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag tag = new CompoundTag();
        if (mutatingGraft()) tag.putLong("harvestDeadlineGameTime", harvestDeadlineGameTime);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return mutatingGraft() ? ClientboundBlockEntityDataPacket.create(this) : null;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel server) initialize(server.getGameTime());
    }

    private void initialize(long now) {
        BlockState state = getBlockState();
        if (state.is(Content.block(SAPLING)) || state.is(Content.block(GRAFT))) {
            if (harvestDeadlineGameTime == 0) harvestDeadlineGameTime = now + PERIOD;
        } else if (state.is(Content.block(POT))) {
            fruitReady |= state.getValue(FRUIT_READY);
            if (nextFruitGameTime == 0 && !fruitReady) nextFruitGameTime = now + POT_PERIOD;
        } else if (state.is(Content.block(LOWER))) {
            if (nextFruitGameTime == 0 && state.getValue(FRUITS) < 3) nextFruitGameTime = now + PERIOD;
            if (nextBranchGameTime == 0 && !state.getValue(HAS_BRANCH)) nextBranchGameTime = now + PERIOD;
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !getBlockState().is(Content.block(BURIAL))) {
            schedule(server, server.getGameTime() + 1L);
        }
    }

    // Vanilla deduplicates by type and position, ignoring whether a new tick is earlier.
    // Replace only this plant's tick when a growth boost or a reload moves it forward.
    private void schedule(ServerLevel server, long deadline) {
        if (deadline <= 0) return;
        Block block = getBlockState().getBlock();
        if (server.getBlockTicks().hasScheduledTick(worldPosition, block)) {
            LevelChunk chunk = server.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
            if (chunk != null && chunk.getBlockTicks() instanceof LevelChunkTicks<Block> ticks) {
                ticks.removeIf(tick -> tick.type() == block && tick.pos().equals(worldPosition)
                        && tick.triggerTick() > deadline);
            }
        }
        server.scheduleTick(worldPosition, block, (int) Math.clamp(deadline - server.getGameTime(), 1L, Integer.MAX_VALUE));
    }

    void refresh(ServerLevel server) {
        if (isRemoved() || server.getBlockEntity(worldPosition) != this) return;
        long now = server.getGameTime();
        initialize(now);
        BlockState state = getBlockState();
        if (state.is(Content.block(SAPLING))) {
            if (now < harvestDeadlineGameTime) schedule(server, harvestDeadlineGameTime);
            else if (!server.isEmptyBlock(worldPosition.above()) || server.isOutsideBuildHeight(worldPosition.above())) {
                schedule(server, now + 200L);
            } else {
                server.setBlock(worldPosition, Content.block(LOWER).defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                server.setBlockAndUpdate(worldPosition.above(), Content.block(UPPER).defaultBlockState());
                if (server.getBlockEntity(worldPosition) instanceof PlantEntity tree) {
                    tree.nextFruitGameTime = tree.nextBranchGameTime = harvestDeadlineGameTime + PERIOD;
                    tree.setChanged();
                    tree.refresh(server);
                }
            }
        } else if (state.is(Content.block(LOWER))) {
            int fruit = state.getValue(FRUITS);
            boolean branch = state.getValue(HAS_BRANCH);
            while (fruit < 3 && now >= nextFruitGameTime) {
                fruit++;
                nextFruitGameTime += PERIOD;
            }
            if (fruit == 3) nextFruitGameTime = 0;
            if (!branch && now >= nextBranchGameTime) branch = true;
            if (branch) nextBranchGameTime = 0;
            treeState(server, state.setValue(FRUITS, fruit).setValue(HAS_BRANCH, branch));
            if (nextFruitGameTime > 0) schedule(server, nextFruitGameTime);
            if (nextBranchGameTime > 0) schedule(server, nextBranchGameTime);
        } else if (state.is(Content.block(POT))) {
            if (fruitsBorne >= POT_LIMIT) {
                server.setBlockAndUpdate(worldPosition, Content.block(EMPTY_POT).defaultBlockState());
                return;
            }
            fruitReady |= now >= nextFruitGameTime;
            if (fruitReady) change(server, state.setValue(FRUIT_READY, true));
            else schedule(server, nextFruitGameTime);
        } else if (state.is(Content.block(GRAFT)) && state.getValue(STATE) != Stage.WITHERED) {
            if (now >= harvestDeadlineGameTime) {
                if (mutated && !claim(server)) mutated = false;
                if (remainingFruits == 0) remainingFruits = 2;
                change(server, state.setValue(STATE, mutated ? Stage.MUTATED_RIPE : Stage.RIPE));
            } else {
                change(server, state.setValue(STATE, mutated ? Stage.MUTATING : Stage.ORDINARY));
                schedule(server, harvestDeadlineGameTime);
            }
        }
    }

    private void change(ServerLevel server, BlockState state) {
        if (getBlockState() != state) {
            server.setBlock(worldPosition, state, Block.UPDATE_CLIENTS);
            setChanged();
        }
    }

    private void treeState(ServerLevel server, BlockState lower) {
        change(server, lower);
        BlockState upper = server.getBlockState(worldPosition.above());
        if (upper.is(Content.block(UPPER))) {
            BlockState crown = upper.setValue(FRUITS, lower.getValue(FRUITS)).setValue(HAS_BRANCH, lower.getValue(HAS_BRANCH));
            if (upper != crown) server.setBlock(worldPosition.above(), crown, Block.UPDATE_CLIENTS);
        }
    }

    void graft(ServerLevel server, Long siteKey) {
        if (siteKey != null) {
            site = siteKey;
            mutated = claim(server);
        }
        setChanged();
        refresh(server);
    }

    private boolean claim(ServerLevel server) {
        RokakakaWorldData data = RokakakaWorldData.get(server.getServer());
        Long owner = data.grafts.get(site);
        if (owner != null && owner == worldPosition.asLong()) return true;
        if (owner != null) {
            BlockPos pos = BlockPos.of(owner);
            // An unloaded owner is not evidence that the site is vacant.
            if (server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                    || server.getBlockEntity(pos) instanceof PlantEntity other
                    && other.getBlockState().is(Content.block(GRAFT)) && other.mutated && other.site == site
                    && other.getBlockState().getValue(STATE) != Stage.WITHERED) return false;
        }
        data.grafts.put(site, worldPosition.asLong());
        data.setDirty();
        return true;
    }

    void release(ServerLevel server) {
        if (!mutated) return;
        RokakakaWorldData data = RokakakaWorldData.get(server.getServer());
        if (data.grafts.remove(site, worldPosition.asLong())) data.setDirty();
    }

    boolean accelerate(ServerLevel server, boolean goldExperience) {
        refresh(server);
        if (isRemoved()) return false;
        BlockState state = getBlockState();
        if (state.is(Content.block(SAPLING))) {
            harvestDeadlineGameTime = Math.max(1L, harvestDeadlineGameTime - PERIOD / 10);
        } else if (state.is(Content.block(LOWER)) && nextFruitGameTime > 0) {
            nextFruitGameTime = Math.max(1L, nextFruitGameTime - PERIOD / 10);
        } else if (state.is(Content.block(GRAFT)) && goldExperience && mutated && !geAccelerated
                && state.getValue(STATE) == Stage.MUTATING) {
            geAccelerated = true;
            harvestDeadlineGameTime = Math.max(1L, harvestDeadlineGameTime - PERIOD / 5);
        } else return false;
        setChanged();
        refresh(server);
        if (state.is(Content.block(GRAFT)) && state == getBlockState()) {
            // Gold Experience can move the deadline without changing the block state.
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    ItemStack harvest(ServerLevel server, boolean snip, boolean bubble) {
        refresh(server);
        if (isRemoved()) return ItemStack.EMPTY;
        BlockState state = getBlockState();
        long now = server.getGameTime();
        if (state.is(Content.block(LOWER))) {
            if ((snip || bubble) && state.getValue(HAS_BRANCH)) {
                nextBranchGameTime = now + PERIOD;
                treeState(server, state.setValue(HAS_BRANCH, false));
                schedule(server, nextBranchGameTime);
                return new ItemStack(Content.item("rokakaka_branch"));
            }
            int count = state.getValue(FRUITS);
            if (count == 0) return ItemStack.EMPTY;
            if (count == 3) nextFruitGameTime = now + PERIOD;
            treeState(server, state.setValue(FRUITS, count - 1));
            schedule(server, nextFruitGameTime);
        } else if (state.is(Content.block(POT)) && fruitReady && !bubble) {
            fruitsBorne++;
            if (fruitsBorne >= POT_LIMIT) {
                if (!server.setBlockAndUpdate(worldPosition, Content.block(EMPTY_POT).defaultBlockState())) {
                    fruitsBorne--;
                    return ItemStack.EMPTY;
                }
                Block.popResource(server, worldPosition, new ItemStack(Items.STICK));
            } else {
                fruitReady = false;
                nextFruitGameTime = now + POT_PERIOD;
                change(server, state.setValue(FRUIT_READY, false));
                schedule(server, nextFruitGameTime);
            }
        } else if (state.is(Content.block(GRAFT)) && state.getValue(STATE) != Stage.WITHERED) {
            if (snip && mutated && nearRipe(now) && claim(server)) {
                if (!server.removeBlock(worldPosition, false)) return ItemStack.EMPTY;
                return new ItemStack(Content.item("mutated_rokakaka_branch"));
            }
            if (remainingFruits == 0) return ItemStack.EMPTY;
            if (--remainingFruits == 0) {
                change(server, state.setValue(STATE, Stage.WITHERED));
                release(server);
            }
            setChanged();
            return new ItemStack(Content.item(mutated ? "new_rokakaka_fruit" : "rokakaka_fruit"));
        } else return ItemStack.EMPTY;
        return new ItemStack(Content.item("rokakaka_fruit"));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.putLong("nextFruitGameTime", nextFruitGameTime);
        tag.putLong("nextBranchGameTime", nextBranchGameTime);
        tag.putLong("harvestDeadlineGameTime", harvestDeadlineGameTime);
        tag.putBoolean("mutated", mutated);
        tag.putLong("site", site);
        tag.putBoolean("geAccelerated", geAccelerated);
        tag.putInt("remainingFruits", remainingFruits);
        tag.putBoolean("FRUIT_READY", fruitReady);
        tag.putByte("fruitsBorne", fruitsBorne);
        if (!first.isEmpty()) tag.put("first", first.save(lookup));
        if (!second.isEmpty()) tag.put("second", second.save(lookup));
        tag.putLong("burialDeadline", burialDeadline);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        nextFruitGameTime = tag.getLong("nextFruitGameTime");
        nextBranchGameTime = tag.getLong("nextBranchGameTime");
        harvestDeadlineGameTime = tag.getLong("harvestDeadlineGameTime");
        mutated = tag.getBoolean("mutated");
        site = tag.getLong("site");
        geAccelerated = tag.getBoolean("geAccelerated");
        remainingFruits = Math.clamp(tag.getInt("remainingFruits"), 0, 2);
        fruitReady = tag.getBoolean("FRUIT_READY");
        fruitsBorne = tag.getByte("fruitsBorne");
        first = ItemStack.parseOptional(lookup, tag.getCompound("first"));
        second = ItemStack.parseOptional(lookup, tag.getCompound("second"));
        burialDeadline = tag.getLong("burialDeadline");
    }
}
