package rotp.addons.twoh.overwrite.block;

import java.util.Collection;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;

/**
 * What is drawn in some cells of a chunk instead of the blocks that stand there. Whoever sees the chunk is told; nothing but the
 * picture hangs on it. The records are {@link BlockLooks}', so this is not saved. Both sides.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class ChunkLooks {
    /**
     * @param real  the block it lies on
     * @param shown what is drawn there, air for nothing at all
     */
    public record Look(Block real, BlockState shown) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Look> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.BLOCK), Look::real,
                ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY), Look::shown, Look::new);

        /** Whether it lies on this block too. On a client a block can change a moment before its look does. */
        public boolean isOn(BlockState now) {
            return now.is(real) || stays(real, now);
        }
    }

    public static final ChunkLooks NONE = new ChunkLooks(new Int2ObjectOpenHashMap<>());
    /** A place in the height of any world counts from 0 with this added: a {@link BlockPos} goes no deeper. */
    private static final int DEEPEST_BLOCKS = 2048;
    private static final StreamCodec<RegistryFriendlyByteBuf, ChunkLooks> STREAM_CODEC = ByteBufCodecs
            .<RegistryFriendlyByteBuf, Integer, Look, Int2ObjectOpenHashMap<Look>>map(Int2ObjectOpenHashMap::new, ByteBufCodecs.VAR_INT,
                    Look.STREAM_CODEC)
            .map(ChunkLooks::new, looks -> looks.cells);
    private static final AttachmentType<ChunkLooks> SHOWN = AttachmentType.<ChunkLooks>builder(() -> NONE).sync(new Sync()).build();

    /** While a chunk is being loaded nobody has it: its looks go to its viewers right after it. Server thread. */
    private static boolean loading;

    /** By the place in the chunk. */
    private final Int2ObjectOpenHashMap<Look> cells;

    private ChunkLooks(Int2ObjectOpenHashMap<Look> cells) {
        this.cells = cells;
    }

    static ChunkLooks of(Collection<Cell> looks) {
        if (looks.isEmpty()) return NONE;
        var cells = new Int2ObjectOpenHashMap<Look>(looks.size());
        for (Cell cell : looks) cells.put(place(cell.pos()), new Look(cell.block(), cell.shown()));
        return new ChunkLooks(cells);
    }

    private static int place(BlockPos pos) {
        return pos.getY() + DEEPEST_BLOCKS << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15;
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("block_looks"), () -> SHOWN);
    }

    /** What this chunk looks like now. Both sides. */
    public static ChunkLooks in(LevelChunk chunk) {
        ChunkLooks looks = chunk.getExistingDataOrNull(SHOWN);
        return looks == null ? NONE : looks;
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    /** The look in this cell of the chunk, or null. Whether it is still on what stands there is {@link Look#isOn}'s to say. */
    @Nullable
    public Look at(BlockPos pos) {
        return cells.get(place(pos));
    }

    /** @param chunk where these looks are */
    public void each(ChunkPos chunk, BiConsumer<BlockPos, Look> visitor) {
        for (var cell : cells.int2ObjectEntrySet()) {
            int place = cell.getIntKey();
            visitor.accept(new BlockPos(chunk.getMinBlockX() + (place & 15), (place >> 8) - DEEPEST_BLOCKS,
                    chunk.getMinBlockZ() + (place >> 4 & 15)), cell.getValue());
        }
    }

    /**
     * Whether a place is still the same one when another block stands there now: grass that has become earth, a log without its
     * bark, a piston that draws in its own head. It is not once it was empty, flooded or taken by what a piston pushes.
     */
    public static boolean stays(Block before, BlockState now) {
        return now.is(Blocks.MOVING_PISTON) ? before instanceof PistonBaseBlock
                : !before.defaultBlockState().canBeReplaced() && !now.canBeReplaced();
    }

    /** Whether this says which way a block lies. A look has a way of its own; in all else that both have it does what the block does. */
    public static boolean isWay(Property<?> property) {
        return property.getValueClass() == Direction.class || property == BlockStateProperties.ROTATION_16
                || property == BlockStateProperties.BED_PART || property == BlockStateProperties.DOUBLE_BLOCK_HALF;
    }

    /** This block with what the other one has in this property. Both must have it. */
    public static <T extends Comparable<T>> BlockState with(BlockState block, BlockState other, Property<T> property) {
        return block.setValue(property, other.getValue(property));
    }

    /** What whoever sees this chunk draws from now on. Server side. */
    static void show(LevelChunk chunk, ChunkLooks looks) {
        if (!looks.equals(in(chunk))) chunk.setData(SHOWN, looks);
    }

    /** The same for a chunk that is just being loaded. */
    static void load(LevelChunk chunk, ChunkLooks looks) {
        loading = true;
        try {
            show(chunk, looks);
        }
        finally {
            loading = false;
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChunkLooks looks && cells.equals(looks.cells);
    }

    @Override
    public int hashCode() {
        return cells.hashCode();
    }

    private static final class Sync implements AttachmentSyncHandler<ChunkLooks> {
        @Override
        public boolean sendToPlayer(IAttachmentHolder chunk, ServerPlayer viewer) {
            return !loading;
        }

        @Override
        public void write(RegistryFriendlyByteBuf buf, ChunkLooks looks, boolean initialSync) {
            // Nothing at all is sent with a chunk that has no looks.
            if (!initialSync || !looks.isEmpty()) STREAM_CODEC.encode(buf, looks);
        }

        @Nullable
        @Override
        public ChunkLooks read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf, @Nullable ChunkLooks previousValue) {
            ChunkLooks now = STREAM_CODEC.decode(buf);
            if (holder instanceof LevelChunk chunk) TwohClientHooks.get().placedLooks(chunk, previousValue == null ? NONE : previousValue, now);
            return now.isEmpty() ? null : now;
        }
    }
}
