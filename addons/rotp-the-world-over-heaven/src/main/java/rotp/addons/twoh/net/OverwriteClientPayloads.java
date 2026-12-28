package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWire.MAX_BATCH_MARKS;
import static rotp.addons.twoh.net.OverwriteWire.PRESET_SLOTS;
import static rotp.addons.twoh.net.OverwriteWireCodecs.BOOL;
import static rotp.addons.twoh.net.OverwriteWireCodecs.HOLD_KEY;
import static rotp.addons.twoh.net.OverwriteWireCodecs.INT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.ITEM_EDIT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.LONG;
import static rotp.addons.twoh.net.OverwriteWireCodecs.NONCE;
import static rotp.addons.twoh.net.OverwriteWireCodecs.OPERATION;
import static rotp.addons.twoh.net.OverwriteWireCodecs.TARGET_REF;
import static rotp.addons.twoh.net.OverwriteWireCodecs.WORLD_ORDER;
import static rotp.addons.twoh.net.OverwriteWireCodecs.list;
import static rotp.addons.twoh.net.OverwriteWireCodecs.nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;

/** The complete set of client requests. Target references resolve against the sender's live page. */
public final class OverwriteClientPayloads {
    private static final StreamCodec<FriendlyByteBuf, TargetSelection> TARGET_SELECTION = selectionCodec();
    private static final StreamCodec<FriendlyByteBuf, ArmExtras> ARM_EXTRAS = StreamCodec.composite(
            nullable(WORLD_ORDER), ArmExtras::worldRule,
            OverwriteInputCodecs.map(INT, OverwriteInputCodecs.UUID_CODEC, MAX_BATCH_MARKS), ArmExtras::quoteIds,
            INT, ArmExtras::holdSeconds,
            LONG, ArmExtras::shownTotal,
            OverwriteInputCodecs.map(INT, LONG, MAX_BATCH_MARKS), ArmExtras::shownRows,
            ArmExtras::new);

    private OverwriteClientPayloads() {}

    /**
     * {@code shownTotal}: the souls the writer sees while pressing, -1 when the page shows none; {@code shownRows}: the
     * same for each mark row of a batch. What costs more by now is not written, and an item edit at no other price.
     */
    public record Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot, List<Integer> markRows,
                      @Nullable ItemEdit itemEdit, @Nullable WorldOrder worldRule, Map<Integer, UUID> quoteIds,
                      int holdSeconds, long shownTotal, Map<Integer, Long> shownRows)
            implements CustomPacketPayload {
        public static final Type<Arm> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_arm"));
        public static final StreamCodec<FriendlyByteBuf, Arm> STREAM_CODEC = StreamCodec.composite(
                NONCE, Arm::nonce,
                TARGET_SELECTION, value -> new TargetSelection(value.target(), value.markRows()),
                OPERATION, Arm::operation,
                INT, Arm::presetSlot,
                nullable(ITEM_EDIT), Arm::itemEdit,
                ARM_EXTRAS, value -> new ArmExtras(value.worldRule(), value.quoteIds(), value.holdSeconds(),
                        value.shownTotal(), value.shownRows()),
                (nonce, rows, operation, slot, itemEdit, extras) ->
                        new Arm(nonce, rows.target(), operation, slot, rows.markRows(), itemEdit, extras.worldRule(),
                                extras.quoteIds(), extras.holdSeconds(), extras.shownTotal(), extras.shownRows()));

        public Arm {
            markRows = copyMarkRows(target, markRows);
            quoteIds = Map.copyOf(quoteIds);
            shownRows = Map.copyOf(shownRows);
            if (!quoteIds.isEmpty() && (!quoteIds.keySet().equals(new HashSet<>(markRows))
                    || new HashSet<>(quoteIds.values()).size() != markRows.size())
                    || !markRows.isEmpty() && operation.quoteId() != null) {
                throw new IllegalArgumentException("A batch needs distinct quotes for its exact rows");
            }
            if (presetSlot < -1 || presetSlot >= PRESET_SLOTS) {
                throw new IllegalArgumentException("Invalid overwrite preset slot");
            }
            if (worldRule != null && (itemEdit != null || !markRows.isEmpty()
                    || target.kind() != TargetKind.WORLD && (target.kind() != TargetKind.NONE || presetSlot < 0))) {
                throw new IllegalArgumentException("A world rule needs the world or a preset slot");
            }
            if (shownTotal < -1 || shownTotal >= 0 && (presetSlot >= 0 || !markRows.isEmpty())) {
                throw new IllegalArgumentException("Only one write on one target has a shown price");
            }
            if (!markRows.containsAll(shownRows.keySet()) || shownRows.values().stream().anyMatch(souls -> souls < 0)) {
                throw new IllegalArgumentException("A price is shown for a mark row of the batch");
            }
        }

        public Arm withHoldSeconds(int seconds) {
            return new Arm(nonce, target, operation, presetSlot, markRows, itemEdit, worldRule, quoteIds, seconds,
                    shownTotal, shownRows);
        }

        public Arm withShownTotal(long souls) {
            return new Arm(nonce, target, operation, presetSlot, markRows, itemEdit, worldRule, quoteIds, holdSeconds,
                    souls, shownRows);
        }

        public Arm withShownRows(Map<Integer, Long> souls) {
            return new Arm(nonce, target, operation, presetSlot, markRows, itemEdit, worldRule, quoteIds, holdSeconds,
                    shownTotal, souls);
        }

        public Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot, List<Integer> markRows,
                @Nullable ItemEdit itemEdit, @Nullable WorldOrder worldRule, Map<Integer, UUID> quoteIds) {
            this(nonce, target, operation, presetSlot, markRows, itemEdit, worldRule, quoteIds, 0, -1, Map.of());
        }

        public Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot, List<Integer> markRows,
                @Nullable ItemEdit itemEdit, @Nullable WorldOrder worldRule) {
            this(nonce, target, operation, presetSlot, markRows, itemEdit, worldRule, Map.of());
        }

        public Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot, List<Integer> markRows,
                @Nullable ItemEdit itemEdit) {
            this(nonce, target, operation, presetSlot, markRows, itemEdit, null);
        }

        public Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot, List<Integer> markRows) {
            this(nonce, target, operation, presetSlot, markRows, null);
        }

        public Arm(SessionNonce nonce, TargetRef target, Operation operation, int presetSlot) {
            this(nonce, target, operation, presetSlot, List.of());
        }

        public Arm(SessionNonce nonce, List<Integer> markRows, Operation operation, int presetSlot) {
            this(nonce, TargetRef.NONE, operation, presetSlot, requireMarkRows(markRows));
        }

        @Override
        public Type<Arm> type() {
            return TYPE;
        }
    }

    public record MarkForget(SessionNonce nonce, TargetRef target, List<Integer> markRows) implements CustomPacketPayload {
        public static final Type<MarkForget> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_mark_forget"));
        public static final StreamCodec<FriendlyByteBuf, MarkForget> STREAM_CODEC = StreamCodec.composite(
                NONCE, MarkForget::nonce,
                TARGET_SELECTION, value -> new TargetSelection(value.target(), value.markRows()),
                (nonce, selection) -> new MarkForget(nonce, selection.target(), selection.markRows()));

        public MarkForget {
            markRows = copyMarkRows(target, markRows);
            if (markRows.isEmpty() && target.kind() != TargetKind.MARK && target.kind() != TargetKind.DEAD && target.kind() != TargetKind.STAND) {
                throw new IllegalArgumentException("Only a mark or dead row can be forgotten");
            }
        }

        public MarkForget(SessionNonce nonce, TargetRef target) {
            this(nonce, target, List.of());
        }

        public MarkForget(SessionNonce nonce, List<Integer> markRows) {
            this(nonce, TargetRef.NONE, markRows);
        }

        @Override
        public Type<MarkForget> type() {
            return TYPE;
        }
    }

    public record Favorite(SessionNonce nonce, int rowIndex, boolean favorite) implements CustomPacketPayload {
        public static final Type<Favorite> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_favorite"));
        public static final StreamCodec<FriendlyByteBuf, Favorite> STREAM_CODEC = StreamCodec.composite(
                NONCE, Favorite::nonce,
                INT, Favorite::rowIndex,
                BOOL, Favorite::favorite,
                Favorite::new);

        public Favorite {
            if (rowIndex < 0) {
                throw new IllegalArgumentException("Negative overwrite mark row");
            }
        }

        @Override
        public Type<Favorite> type() {
            return TYPE;
        }
    }

    public record PresetPick(int slot) implements CustomPacketPayload {
        public static final Type<PresetPick> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_preset_pick"));
        public static final StreamCodec<FriendlyByteBuf, PresetPick> STREAM_CODEC = StreamCodec.composite(
                INT, PresetPick::slot, PresetPick::new);

        public PresetPick {
            if (slot < -1 || slot >= PRESET_SLOTS) {
                throw new IllegalArgumentException("Invalid overwrite preset slot");
            }
        }

        @Override
        public Type<PresetPick> type() {
            return TYPE;
        }
    }

    public record EndProcess(long processId) implements CustomPacketPayload {
        public static final Type<EndProcess> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_end_process"));
        public static final StreamCodec<FriendlyByteBuf, EndProcess> STREAM_CODEC = StreamCodec.composite(
                LONG, EndProcess::processId, EndProcess::new);

        public EndProcess {
            if (processId < 0) {
                throw new IllegalArgumentException("Invalid overwrite process index");
            }
        }

        @Override
        public Type<EndProcess> type() {
            return TYPE;
        }
    }

    public record PageClose(SessionNonce nonce) implements CustomPacketPayload {
        public static final Type<PageClose> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_page_close"));
        public static final StreamCodec<FriendlyByteBuf, PageClose> STREAM_CODEC = StreamCodec.composite(
                NONCE, PageClose::nonce, PageClose::new);

        @Override
        public Type<PageClose> type() {
            return TYPE;
        }
    }

    /**
     * The words beside a target turn into the book, or a grid opens on them: the page he has open gets everything it has left
     * out for them, as its next updates. Asked again, or for a page that has it all, it does nothing.
     */
    public record PageRest() implements CustomPacketPayload {
        public static final Type<PageRest> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_page_rest"));
        public static final StreamCodec<FriendlyByteBuf, PageRest> STREAM_CODEC = StreamCodec.unit(new PageRest());

        @Override
        public Type<PageRest> type() {
            return TYPE;
        }
    }

    public record PageRenew(SessionNonce nonce) implements CustomPacketPayload {
        public static final Type<PageRenew> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_page_renew"));
        public static final StreamCodec<FriendlyByteBuf, PageRenew> STREAM_CODEC = StreamCodec.composite(
                NONCE, PageRenew::nonce, PageRenew::new);

        @Override
        public Type<PageRenew> type() {
            return TYPE;
        }
    }

    public record SetHold(SessionNonce nonce, HoldKey key, int holdSeconds) implements CustomPacketPayload {
        public static final Type<SetHold> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_set_hold"));
        public static final StreamCodec<FriendlyByteBuf, SetHold> STREAM_CODEC = StreamCodec.composite(
                NONCE, SetHold::nonce,
                HOLD_KEY, SetHold::key,
                INT, SetHold::holdSeconds,
                SetHold::new);

        @Override
        public Type<SetHold> type() {
            return TYPE;
        }
    }

    public record Prefs(boolean autoOvertime, boolean autoRealmOvertime, boolean marksEnabled) implements CustomPacketPayload {
        public static final Type<Prefs> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_prefs"));
        public static final StreamCodec<FriendlyByteBuf, Prefs> STREAM_CODEC = StreamCodec.composite(
                BOOL, Prefs::autoOvertime,
                BOOL, Prefs::autoRealmOvertime,

                BOOL, Prefs::marksEnabled,
                Prefs::new);

        @Override
        public Type<Prefs> type() {
            return TYPE;
        }
    }

    /**
     * A press of Reality Overwrite's touch that comes without the key: from the strip of quick writes.
     *
     * @param slot   the slot it writes, counted from 0, whatever slot the key writes; {@link TouchPress#NO_SLOT} for none
     * @param number see {@link TouchPress#number}
     * @param met    see {@link TouchPress#met}
     */
    public record Press(int slot, int number, @Nullable TouchPress.Met met) implements CustomPacketPayload {
        public static final Type<Press> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_press"));
        public static final StreamCodec<FriendlyByteBuf, Press> STREAM_CODEC = StreamCodec.composite(
                INT, Press::slot,
                INT, Press::number,
                nullable(TouchPress.Met.STREAM_CODEC), Press::met,
                Press::new);

        public Press {
            TouchPress.requireValid(number, slot);
        }

        /** The same press as the touch takes it. It is never meant to stop what he speaks. */
        public TouchPress asPress() {
            return new TouchPress(null, false, number, slot, met);
        }

        @Override
        public Type<Press> type() {
            return TYPE;
        }
    }

    /**
     * What each of his quick writes costs now with what he aims at; {@link SlotPricesPayload} answers. A question that is
     * one too many within a second gets no answer.
     *
     * @param number comes back with the answer, 0 or more
     * @param met    see {@link TouchPress#met}
     */
    public record SlotPricesAsk(int number, @Nullable TouchPress.Met met) implements CustomPacketPayload {
        public static final Type<SlotPricesAsk> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_slot_prices_ask"));
        public static final StreamCodec<FriendlyByteBuf, SlotPricesAsk> STREAM_CODEC = StreamCodec.composite(
                INT, SlotPricesAsk::number,
                nullable(TouchPress.Met.STREAM_CODEC), SlotPricesAsk::met,
                SlotPricesAsk::new);

        public SlotPricesAsk {
            TouchPress.requireValid(number, null);
        }

        @Override
        public Type<SlotPricesAsk> type() {
            return TYPE;
        }
    }

    private record TargetSelection(TargetRef target, List<Integer> markRows) {}
    private record ArmExtras(@Nullable WorldOrder worldRule, Map<Integer, UUID> quoteIds, int holdSeconds,
            long shownTotal, Map<Integer, Long> shownRows) {}

    private static StreamCodec<FriendlyByteBuf, TargetSelection> selectionCodec() {
        var rowsCodec = list(INT, MAX_BATCH_MARKS);
        return StreamCodec.of((buf, selection) -> {
            boolean batch = !selection.markRows().isEmpty();
            BOOL.encode(buf, batch);
            if (batch) {
                rowsCodec.encode(buf, selection.markRows());
            }
            else {
                TARGET_REF.encode(buf, selection.target());
            }
        }, buf -> BOOL.decode(buf)
                ? new TargetSelection(TargetRef.NONE, requireMarkRows(rowsCodec.decode(buf)))
                : new TargetSelection(TARGET_REF.decode(buf), List.of()));
    }

    private static List<Integer> requireMarkRows(List<Integer> rows) {
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Empty overwrite mark row list");
        }
        return rows;
    }

    private static List<Integer> copyMarkRows(TargetRef target, List<Integer> markRows) {
        Objects.requireNonNull(target);
        var rows = List.copyOf(markRows);
        if (!rows.isEmpty() && (!target.equals(TargetRef.NONE) || rows.size() > MAX_BATCH_MARKS
                || rows.stream().anyMatch(row -> row < 0) || new HashSet<>(rows).size() != rows.size())) {
            throw new IllegalArgumentException("Invalid overwrite mark row list");
        }
        return rows;
    }
}
