package rotp.addons.twoh.overwrite.area;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaShape;

/**
 * The blocks of a place that would change, and what each would become. Knows no level and is used on both sides; once
 * read it does not change, so any thread may look at it.
 */
public final class AreaChanges {
    /** Whoever cannot be told a place within this is not told of it at all: half of it would be a lie. */
    static final int MOST_BYTES = 512 * 1024;
    private static final int MOST_PAIRS = Character.MAX_VALUE;

    /**
     * @param now  what is there
     * @param then what would be there after the write
     */
    public record Pair(BlockState now, BlockState then) {}

    /** Is told of one block that would change, in level coordinates. */
    @FunctionalInterface
    public interface Visitor {
        void visit(int x, int y, int z, Pair pair);
    }

    private final AreaShape shape;
    private final int west;
    private final int north;
    private final int sideBlocks;
    private final int heightBlocks;
    private final List<Pair> pairs = new ArrayList<>();
    /** By height, then from north to south, then from west to east: the pair's place in the list + 1, or 0 for what stays. */
    private final char[] cells;
    private int count;

    private AreaChanges(AreaShape shape) {
        this.shape = shape;
        west = shape.centre().getX() - shape.radiusBlocks();
        north = shape.centre().getZ() - shape.radiusBlocks();
        sideBlocks = 2 * shape.radiusBlocks() + 1;
        heightBlocks = shape.maxY() - shape.minY() + 1;
        cells = new char[sideBlocks * sideBlocks * heightBlocks];
    }

    /** @return what the plan would change now; null if it could not be written or is too much of a mixture to be told */
    static @Nullable AreaChanges of(AreaShape shape, AreaPlan plan) {
        var changes = new AreaChanges(shape);
        var numbers = new Object2IntOpenHashMap<Pair>();
        var refusal = plan.visitBlocks((pos, now, then) -> {
            var pair = new Pair(now, then);
            int number = numbers.getInt(pair);
            if (number == 0) {
                changes.pairs.add(pair);
                number = changes.pairs.size();
                numbers.put(pair, number);
            }
            changes.cells[changes.index(pos.getX(), pos.getY(), pos.getZ())] = (char) number;
            changes.count++;
        });
        return refusal == AreaRefusal.NONE && changes.pairs.size() <= MOST_PAIRS ? changes : null;
    }

    private int index(int x, int y, int z) {
        return ((y - shape.minY()) * sideBlocks + z - north) * sideBlocks + x - west;
    }

    public AreaShape shape() {
        return shape;
    }

    /** How many blocks would change. */
    public int count() {
        return count;
    }

    /** Every kind of change that is found in the place. */
    public List<Pair> pairs() {
        return List.copyOf(pairs);
    }

    /** @return what would become of this block, in level coordinates; null if it stays or lies outside */
    public @Nullable Pair at(int x, int y, int z) {
        if (x < west || z < north || y < shape.minY() || x >= west + sideBlocks || z >= north + sideBlocks || y > shape.maxY()) {
            return null;
        }
        int number = cells[index(x, y, z)];
        return number == 0 ? null : pairs.get(number - 1);
    }

    /** From the lowest layer to the highest. */
    public void visit(Visitor visitor) {
        int index = 0;
        for (int y = 0; y < heightBlocks; y++) {
            for (int z = 0; z < sideBlocks; z++) {
                for (int x = 0; x < sideBlocks; x++) {
                    int number = cells[index++];
                    if (number != 0) visitor.visit(west + x, shape.minY() + y, north + z, pairs.get(number - 1));
                }
            }
        }
    }

    /** @return this for {@link #read}; null if it is longer than {@link #MOST_BYTES} */
    byte @Nullable [] write() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeBlockPos(shape.centre());
        buffer.writeVarInt(shape.radiusBlocks());
        buffer.writeVarInt(shape.upBlocks());
        buffer.writeVarInt(shape.downBlocks());
        buffer.writeVarInt(pairs.size());
        for (var pair : pairs) {
            buffer.writeVarInt(Block.getId(pair.now()));
            buffer.writeVarInt(Block.getId(pair.then()));
        }
        int told = 0;
        for (int index = 0; index < cells.length; ) {
            char number = cells[index];
            int end = index + 1;
            while (end < cells.length && cells[end] == number) end++;
            if (number != 0) {
                buffer.writeVarInt(index - told);
                buffer.writeVarInt(end - index);
                buffer.writeVarInt(number);
                told = end;
            }
            if (buffer.readableBytes() > MOST_BYTES) return null;
            index = end;
        }
        var bytes = new byte[buffer.readableBytes()];
        buffer.readBytes(bytes);
        return bytes;
    }

    /** @throws DecoderException if these are not the bytes of a place */
    public static AreaChanges read(byte[] bytes) {
        var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            var changes = new AreaChanges(new AreaShape(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readVarInt()));
            int pairs = buffer.readVarInt();
            if (pairs < 0 || pairs > MOST_PAIRS) throw new DecoderException("Kinds of change: " + pairs);
            for (int index = 0; index < pairs; index++) changes.pairs.add(new Pair(readState(buffer), readState(buffer)));
            int told = 0;
            while (buffer.isReadable()) {
                int skipped = buffer.readVarInt();
                int length = buffer.readVarInt();
                int number = buffer.readVarInt();
                if (skipped < 0 || length <= 0 || number <= 0 || number > pairs
                        || (long) told + skipped + length > changes.cells.length) {
                    throw new DecoderException("A run of " + length + " after " + told + " + " + skipped + " is number " + number);
                }
                Arrays.fill(changes.cells, told + skipped, told + skipped + length, (char) number);
                told += skipped + length;
                changes.count += length;
            }
            return changes;
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("Not the changes of a place", malformed);
        }
    }

    private static BlockState readState(FriendlyByteBuf buffer) {
        int id = buffer.readVarInt();
        var state = Block.BLOCK_STATE_REGISTRY.byId(id);
        if (state == null) throw new DecoderException("No block has the number " + id);
        return state;
    }

    @Override
    public String toString() {
        return count + " blocks around " + shape.centre().toShortString();
    }
}
