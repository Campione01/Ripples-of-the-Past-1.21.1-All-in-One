package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.BOOL;
import static rotp.addons.twoh.net.OverwriteWireCodecs.INT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.ITEM;
import static rotp.addons.twoh.net.OverwriteWireCodecs.NONCE;
import static rotp.addons.twoh.net.OverwriteWireCodecs.TARGET_REF;
import static rotp.addons.twoh.net.OverwriteWireCodecs.enumCodec;
import static rotp.addons.twoh.net.OverwriteWireCodecs.list;
import static rotp.addons.twoh.net.OverwriteWireCodecs.nullable;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.ItemSnapshot;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.slots.Cells;

/** What lies in the cells of a target of the page: of a chest or a cart, of a body, of his own bag. */
public final class OverwriteCellPayloads {
    /**
     * The most that the pictures of all cells of one {@link Held} take together: a large chest full of heads with the signed skins
     * of players has room. What finds none any more is drawn plain.
     */
    public static final int PICTURES_BYTES = 96 * 1024;

    private OverwriteCellPayloads() {}

    /**
     * Client to server: he looks into this target; with {@link TargetRef#NONE} into nothing any more. {@link Held} answers,
     * and comes again whenever something in it has changed. He looks into one target at a time.
     */
    public record Watch(SessionNonce nonce, TargetRef holder) implements CustomPacketPayload {
        public static final Type<Watch> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_cells_watch"));
        public static final StreamCodec<FriendlyByteBuf, Watch> STREAM_CODEC = StreamCodec.composite(
                NONCE, Watch::nonce, TARGET_REF, Watch::holder, Watch::new);

        @Override
        public Type<Watch> type() {
            return TYPE;
        }
    }

    /**
     * One cell as it is now.
     *
     * @param row     that of the {@link TargetKind#CELL} target he writes on it with. With other contents it has another row, and
     *                the older one is lost for good
     * @param place   which one it is: counted from 0 through both halves of a large chest; the ordinal of the
     *                {@code EquipmentSlot} for a worn or held thing; the number in the player's inventory for a bag; for a Curios
     *                slot a number that it keeps while he looks into this target
     * @param item    null for an empty one
     * @param against what keeps every write off what lies there
     */
    public record CellRow(int row, CellRef.Part part, int place, @Nullable ItemSnapshot item, Code against) {
        private static final StreamCodec<FriendlyByteBuf, CellRow> STREAM_CODEC = StreamCodec.composite(
                INT, CellRow::row,
                enumCodec(CellRef.Part.class), CellRow::part,
                INT, CellRow::place,
                nullable(ITEM), CellRow::item,
                enumCodec(Code.class), CellRow::against,
                CellRow::new);

        public int pictureBytes() {
            return item == null ? 0 : item.picture().components().length;
        }
    }

    /**
     * Server to client.
     *
     * @param state    {@code OK}, or why he cannot look into it; there are no cells then
     * @param unopened nobody has opened it yet, and only then is it decided what lies in it
     * @param whole    the row of the {@link TargetKind#CELL} target for all of them at once; -1 where there is none
     * @param free     the row of the free cell that what he holds would go into; -1 where there is none
     */
    public record Held(SessionNonce nonce, TargetRef holder, Code state, boolean unopened, int whole, int free,
            List<CellRow> cells) implements CustomPacketPayload {
        public static final Type<Held> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_cells_held"));
        private static final StreamCodec<FriendlyByteBuf, Code> STATE = enumCodec(Code.class);
        private static final StreamCodec<FriendlyByteBuf, List<CellRow>> CELLS = list(CellRow.STREAM_CODEC, Cells.MOST);
        public static final StreamCodec<FriendlyByteBuf, Held> STREAM_CODEC = StreamCodec.of((buffer, held) -> {
            NONCE.encode(buffer, held.nonce);
            TARGET_REF.encode(buffer, held.holder);
            STATE.encode(buffer, held.state);
            BOOL.encode(buffer, held.unopened);
            INT.encode(buffer, held.whole);
            INT.encode(buffer, held.free);
            CELLS.encode(buffer, held.cells);
        }, buffer -> new Held(NONCE.decode(buffer), TARGET_REF.decode(buffer), STATE.decode(buffer), BOOL.decode(buffer),
                INT.decode(buffer), INT.decode(buffer), CELLS.decode(buffer)));

        public Held {
            cells = List.copyOf(cells);
        }

        @Override
        public Type<Held> type() {
            return TYPE;
        }
    }
}
