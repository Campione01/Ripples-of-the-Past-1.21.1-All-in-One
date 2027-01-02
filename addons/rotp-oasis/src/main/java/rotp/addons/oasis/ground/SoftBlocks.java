package rotp.addons.oasis.ground;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * The liquefied blocks somebody has laid in one chunk, saved with it. Each is soft ground for as long as its maker wears the
 * suit in that world; a block that is replaced or broken is none any more.
 */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public record SoftBlocks(Map<BlockPos, Laid> laid) {
    /** @param cast which of its maker's undoings it has outlived, see {@link SoftBlockIndex} */
    public record Laid(UUID maker, int cast, Block block) {}

    private record Entry(BlockPos pos, UUID maker, int cast, Block block) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
                UUIDUtil.CODEC.fieldOf("maker").forGetter(Entry::maker),
                Codec.INT.fieldOf("cast").forGetter(Entry::cast),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Entry::block)).apply(instance, Entry::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Entry::pos, UUIDUtil.STREAM_CODEC, Entry::maker, ByteBufCodecs.VAR_INT, Entry::cast,
                ByteBufCodecs.registry(Registries.BLOCK), Entry::block, Entry::new);
    }

    public static final SoftBlocks NONE = new SoftBlocks(Map.of());
    public static final Codec<SoftBlocks> CODEC = Entry.CODEC.listOf().xmap(SoftBlocks::of, SoftBlocks::entries);
    public static final StreamCodec<RegistryFriendlyByteBuf, SoftBlocks> STREAM_CODEC =
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()).map(SoftBlocks::of, SoftBlocks::entries);

    private static SoftBlocks of(List<Entry> entries) {
        Map<BlockPos, Laid> laid = new HashMap<>();
        entries.forEach(entry -> laid.put(entry.pos, new Laid(entry.maker, entry.cast, entry.block)));
        return new SoftBlocks(Map.copyOf(laid));
    }

    private List<Entry> entries() {
        return laid.entrySet().stream()
                .map(entry -> new Entry(entry.getKey(), entry.getValue().maker, entry.getValue().cast, entry.getValue().block)).toList();
    }

    private static SoftBlocks in(LevelChunk chunk) {
        return chunk.hasData(OasisAddon.SOFT_BLOCKS) ? chunk.getData(OasisAddon.SOFT_BLOCKS) : NONE;
    }

    @Nullable
    private static Laid at(Level level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        Laid found = chunk != null ? in(chunk).laid.get(pos) : null;
        return found != null && chunk.getBlockState(pos).is(found.block) ? found : null;
    }

    /** Whether a liquefied block was laid here and still stands. On both sides. */
    public static boolean isLaid(Level level, BlockPos pos) {
        return at(level, pos) != null;
    }

    static boolean isLaidBy(Level level, BlockPos pos, UUID maker) {
        return at(level, pos) instanceof Laid found && found.maker.equals(maker);
    }

    /** Whether one is laid here and its maker wears the suit in this world, as far as this side knows. On both sides. */
    public static boolean isSoftNow(Level level, BlockPos pos) {
        return at(level, pos) instanceof Laid found && level.getPlayerByUUID(found.maker) instanceof Player maker
                && OasisAddon.controller(maker) != null;
    }

    /** Where in this chunk one is laid and still stands. On both sides. */
    public static List<BlockPos> laidIn(LevelChunk chunk) {
        return in(chunk).laid.entrySet().stream().filter(entry -> chunk.getBlockState(entry.getKey()).is(entry.getValue().block))
                .map(Map.Entry::getKey).toList();
    }

    /** Server: a liquefied block now stands here. */
    public static void lay(ServerLevel level, BlockPos pos, UUID maker) {
        LevelChunk chunk = level.getChunkAt(pos);
        SoftBlockIndex index = SoftBlockIndex.of(level);
        Map<BlockPos, Laid> laid = new HashMap<>(in(chunk).laid);
        laid.put(pos.immutable(), new Laid(maker, index.cast(maker), chunk.getBlockState(pos).getBlock()));
        chunk.setData(OasisAddon.SOFT_BLOCKS, new SoftBlocks(Map.copyOf(laid)));
        index.add(maker, chunk.getPos());
        if (level.getPlayerByUUID(maker) instanceof Player player && OasisAddon.controller(player) instanceof OasisControllerEntity stand) {
            SunkenBodies.softenLaid(stand, player);
        }
    }

    /**
     * Server: makes all of them that this player has laid in this world ordinary blocks; those in chunks that are not there now
     * as soon as they are.
     *
     * @return whether there was one
     */
    public static boolean undoAll(ServerLevel level, UUID maker) {
        SoftBlockIndex index = SoftBlockIndex.of(level);
        long[] chunks = index.chunks(maker);
        for (long pos : chunks) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos));
            if (chunk != null) {
                forget(chunk, found -> found.maker.equals(maker));
            }
        }
        index.undo(maker);
        if (chunks.length > 0 && level.getPlayerByUUID(maker) instanceof Player player) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), OasisAddon.HARDEN.get(), player.getSoundSource(), 1, 1);
        }
        return chunks.length > 0;
    }

    /** Server: whether {@link #undoAll} would find one. */
    public static boolean hasAny(ServerLevel level, UUID maker) {
        return SoftBlockIndex.of(level).chunks(maker).length > 0;
    }

    /** Server: what holds all of a maker's that are there now, one box a chunk, up to where feet on them are. */
    static List<AABB> boxes(ServerLevel level, UUID maker) {
        List<AABB> boxes = new ArrayList<>();
        SoftBlockIndex index = SoftBlockIndex.of(level);
        for (long pos : index.chunks(maker)) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos));
            if (chunk == null) {
                continue;
            }
            // What somebody has mined or pushed away since.
            if (in(chunk).laid.entrySet().stream().anyMatch(entry -> !chunk.getBlockState(entry.getKey()).is(entry.getValue().block))) {
                Map<BlockPos, Laid> left = new HashMap<>(in(chunk).laid);
                left.entrySet().removeIf(entry -> !chunk.getBlockState(entry.getKey()).is(entry.getValue().block));
                put(chunk, left);
            }
            AABB box = in(chunk).laid.entrySet().stream().filter(entry -> entry.getValue().maker.equals(maker))
                    .map(entry -> new AABB(entry.getKey())).reduce(AABB::minmax).orElse(null);
            if (box == null) {
                index.remove(maker, chunk.getPos());
            }
            else {
                boxes.add(box.expandTowards(0, 1, 0));
            }
        }
        return boxes;
    }

    private static void forget(LevelChunk chunk, Predicate<Laid> whose) {
        Map<BlockPos, Laid> left = new HashMap<>(in(chunk).laid);
        if (left.values().removeIf(whose)) {
            put(chunk, left);
        }
    }

    private static void put(LevelChunk chunk, Map<BlockPos, Laid> laid) {
        if (laid.isEmpty()) {
            chunk.removeData(OasisAddon.SOFT_BLOCKS);
        }
        else {
            chunk.setData(OasisAddon.SOFT_BLOCKS, new SoftBlocks(Map.copyOf(laid)));
        }
        chunk.setUnsaved(true);
    }

    // Before whoever lays a liquefied one says so: an ordinary block of the same kind takes the place of one that was mined.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(event.getPos().getX() >> 4, event.getPos().getZ() >> 4);
            if (chunk != null && in(chunk).laid.containsKey(event.getPos())) {
                Map<BlockPos, Laid> left = new HashMap<>(in(chunk).laid);
                left.remove(event.getPos());
                put(chunk, left);
            }
        }
    }

    @SubscribeEvent
    public static void onLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk
                && chunk.hasData(OasisAddon.SOFT_BLOCKS)) {
            SoftBlockIndex index = SoftBlockIndex.of(level);
            forget(chunk, found -> found.cast != index.cast(found.maker));
            in(chunk).laid.values().forEach(found -> index.add(found.maker, chunk.getPos()));
        }
    }

    // A rewind puts the lists of the chunks back and tells nobody.
    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        ServerLevel level = event.getLevel();
        SoftBlockIndex index = SoftBlockIndex.of(level);
        for (LevelChunk chunk : loadedIn(level, event.getRegion())) {
            in(chunk).laid.values().forEach(found -> index.add(found.maker, chunk.getPos()));
            chunk.syncData(OasisAddon.SOFT_BLOCKS.get());
        }
    }

    private static List<LevelChunk> loadedIn(ServerLevel level, AABB region) {
        List<LevelChunk> chunks = new ArrayList<>();
        // By the players: whatever a rewind reached and nobody sees tells its list as it is sent.
        int view = level.getServer().getPlayerList().getViewDistance() + 1;
        for (Player player : level.players()) {
            ChunkPos at = player.chunkPosition();
            for (int x = Math.max(at.x - view, Mth.floor(region.minX) >> 4); x <= Math.min(at.x + view, Mth.floor(region.maxX) >> 4); x++) {
                for (int z = Math.max(at.z - view, Mth.floor(region.minZ) >> 4); z <= Math.min(at.z + view, Mth.floor(region.maxZ) >> 4); z++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk != null && !chunks.contains(chunk)) {
                        chunks.add(chunk);
                    }
                }
            }
        }
        return chunks;
    }
}
