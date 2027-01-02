package rotp.addons.tickettoride.state;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;

import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import rotp.addons.tickettoride.TicketToRideAddon;
import rotp.core.api.world.FinishedChunks;

/**
 * The water and lava sources a Love Train took out of one chunk, until the train is over and they come back. Kept on the
 * chunk itself: it is saved in the same write as the blocks that are missing, so neither a crash nor an unloaded chunk
 * loses them, and what one chunk can hold bounds it. Flowing blocks are left out, they run in again from their sources.
 */
@EventBusSubscriber(modid = TicketToRideAddon.MOD_ID)
public final class PartedSea implements INBTSerializable<ListTag> {
    private static final int MAX_CELLS_PER_PASS = 4096;
    private static final int PASS_INTERVAL_TICKS = 5;
    private static final int Y_OFFSET = 2048;

    /** The loaded chunks with something to put back. */
    private static final Map<ServerLevel, LongOpenHashSet> WAITING =
            new MapMaker().weakKeys().makeMap();

    private final List<Taken> trains = new ArrayList<>();

    private record Taken(UUID user, long startedAt, long expiresAt,
            IntLinkedOpenHashSet water, IntLinkedOpenHashSet lava) {
        // A user who is away may come back to a train that still runs.
        private boolean over(ServerLevel level) {
            if (level.getGameTime() > expiresAt) {
                return true;
            }
            LivingEntity rider = level.getEntity(user) instanceof LivingEntity living
                    ? living : level.getServer().getPlayerList().getPlayer(user);
            return rider != null && (!LoveTrainService.isActive(rider)
                    || TicketToRideAddon.loveTrainState(rider).startedAt() != startedAt);
        }
    }

    static void take(ServerLevel level, LivingEntity user, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isSource()) {
            return;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        LoveTrainState train = TicketToRideAddon.loveTrainState(user);
        Taken taken = chunk.getData(TicketToRideAddon.PARTED_SEA)
                .of(user.getUUID(), train.startedAt(), train.expiresAt());
        (state.is(Blocks.LAVA) ? taken.lava : taken.water).add(pack(pos));
        chunk.setUnsaved(true);
        waiting(level).add(chunk.getPos().toLong());
    }

    private Taken of(UUID user, long startedAt, long expiresAt) {
        for (Taken taken : trains) {
            if (taken.user.equals(user) && taken.startedAt == startedAt) {
                return taken;
            }
        }
        Taken taken = new Taken(user, startedAt, expiresAt,
                new IntLinkedOpenHashSet(), new IntLinkedOpenHashSet());
        trains.add(taken);
        return taken;
    }

    /** Puts back what trains that are over took, {@code ended}'s in any case, as far as one pass goes. */
    static void putBack(ServerLevel level, @Nullable LivingEntity ended) {
        LongOpenHashSet waiting = WAITING.get(level);
        if (waiting == null) {
            return;
        }
        int budget = MAX_CELLS_PER_PASS;
        for (long at : waiting.toLongArray()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk == null || !chunk.hasData(TicketToRideAddon.PARTED_SEA)) {
                waiting.remove(at);
                continue;
            }
            List<Taken> trains = chunk.getData(TicketToRideAddon.PARTED_SEA).trains;
            for (Iterator<Taken> all = trains.iterator(); budget > 0 && all.hasNext();) {
                Taken taken = all.next();
                if ((ended == null || !taken.user.equals(ended.getUUID())) && !taken.over(level)) {
                    continue;
                }
                budget -= putBack(level, chunk, taken.water, Blocks.WATER, budget);
                budget -= putBack(level, chunk, taken.lava, Blocks.LAVA, budget);
                chunk.setUnsaved(true);
                if (taken.water.isEmpty() && taken.lava.isEmpty()) {
                    all.remove();
                }
            }
            if (trains.isEmpty()) {
                chunk.removeData(TicketToRideAddon.PARTED_SEA);
                waiting.remove(at);
            }
            if (budget <= 0) {
                return;
            }
        }
    }

    // Only where there is still air, or that fluid run in from the side: what was built there since stays.
    private static int putBack(ServerLevel level, LevelChunk chunk, IntLinkedOpenHashSet cells, Block fluid, int budget) {
        int done = 0;
        for (IntIterator all = cells.iterator(); done < budget && all.hasNext();) {
            BlockPos pos = unpack(chunk.getPos(), all.nextInt());
            if (!FinishedChunks.isReadyWithNeighbours(level, pos)) {
                continue;
            }
            all.remove();
            done++;
            BlockState now = level.getBlockState(pos);
            if (now.isAir() || now.is(fluid) && !now.getFluidState().isSource()) {
                level.setBlockAndUpdate(pos, fluid.defaultBlockState());
            }
        }
        return done;
    }

    private static LongOpenHashSet waiting(ServerLevel level) {
        return WAITING.computeIfAbsent(level, key -> new LongOpenHashSet());
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk
                && chunk.hasData(TicketToRideAddon.PARTED_SEA)) {
            waiting(level).add(chunk.getPos().toLong());
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % PASS_INTERVAL_TICKS == 0) {
            putBack(level, null);
        }
    }

    private static int pack(BlockPos pos) {
        return (pos.getY() + Y_OFFSET) << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15;
    }

    private static BlockPos unpack(ChunkPos chunk, int cell) {
        return new BlockPos(chunk.getMinBlockX() + (cell & 15), (cell >> 8) - Y_OFFSET,
                chunk.getMinBlockZ() + (cell >> 4 & 15));
    }

    @Override
    public ListTag serializeNBT(HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Taken taken : trains) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("User", taken.user);
            tag.putLong("StartedAt", taken.startedAt);
            tag.putLong("ExpiresAt", taken.expiresAt);
            tag.putIntArray("Water", taken.water.toIntArray());
            tag.putIntArray("Lava", taken.lava.toIntArray());
            list.add(tag);
        }
        return list;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, ListTag list) {
        trains.clear();
        for (Tag entry : list) {
            if (entry instanceof CompoundTag tag && tag.hasUUID("User")) {
                trains.add(new Taken(tag.getUUID("User"), tag.getLong("StartedAt"), tag.getLong("ExpiresAt"),
                        new IntLinkedOpenHashSet(tag.getIntArray("Water")),
                        new IntLinkedOpenHashSet(tag.getIntArray("Lava"))));
            }
        }
    }
}
