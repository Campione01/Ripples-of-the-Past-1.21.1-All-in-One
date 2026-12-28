package rotp.addons.twoh.timeflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TwohTimeFlow.ActiveRow;
import rotp.addons.twoh.timeflow.TwohTimeFlow.Limits;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** Truth Page traffic bound to the shared overwrite session. Packet limits don't limit the saved lists. */
public final class TimeFlowPayloads {
    static final int MAX_EDIT_PART_BYTES = 24 * 1024;
    static final int MAX_STATE_PART_BYTES = 256 * 1024;
    static final int EDIT_IDLE_TICKS = 100;
    private static final int EDIT_CHOICE_BYTES = MAX_EDIT_PART_BYTES - 80;
    private static final int ENTITY_CHOICE_BYTES = 17;
    private static final AtomicLong STATE_SEQUENCE = new AtomicLong();

    private TimeFlowPayloads() {}

    /** What the settings are sent for: a price, the write itself, or an area to place with the crosshair. */
    public enum Purpose { PREVIEW, WRITE, AIM }

    /** {@code shownSouls}: the price on the page as he presses (WRITE), -1 for none; what costs more by now is not written. */
    public record Edit(SessionNonce nonce, int revision, Purpose purpose, int part, int entityCount, int typeCount,
            TimeFlowSpec spec, long shownSouls) implements CustomPacketPayload {
        public static final Type<Edit> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_flow_edit_v2"));
        public static final StreamCodec<FriendlyByteBuf, Edit> STREAM_CODEC =
                StreamCodec.of(TimeFlowPayloads::writeEdit, TimeFlowPayloads::readEdit);

        public Edit(SessionNonce nonce, int revision, Purpose purpose, TimeFlowSpec spec, long shownSouls) {
            this(nonce, revision, purpose, 0, spec.entities().size(), spec.types().size(), spec, shownSouls);
        }

        public Edit(SessionNonce nonce, int revision, Purpose purpose, TimeFlowSpec spec) {
            this(nonce, revision, purpose, spec, -1);
        }

        public Edit(SessionNonce nonce, int revision, Purpose purpose, int part, int entityCount, int typeCount,
                TimeFlowSpec spec) {
            this(nonce, revision, purpose, part, entityCount, typeCount, spec, -1);
        }

        public Edit {
            if (revision < 0 || part < 0 || shownSouls < -1 || shownSouls >= 0 && purpose != Purpose.WRITE
                    || entityCount < spec.entities().size() || typeCount < spec.types().size()
                    || (entityCount != 0 || typeCount != 0) && spec.entities().isEmpty() && spec.types().isEmpty()) {
                throw new IllegalArgumentException("Invalid time-flow edit fragment");
            }
        }

        @Override public Type<Edit> type() { return TYPE; }
    }

    /**
     * Yield packets as the client sends them. Each type ID contains only ASCII resource-location characters,
     * so its UTF-8 length is its character count. Reserve two bytes for that length and one for the choice.
     */
    public static Iterator<Edit> editParts(Edit edit) {
        TimeFlowSpec spec = edit.spec();
        var entities = spec.entities().entrySet().iterator();
        var types = spec.types().entrySet().iterator();
        return new Iterator<>() {
            private int part;
            private Map.Entry<ResourceLocation, Boolean> nextType;

            @Override
            public boolean hasNext() {
                return part == 0 || entities.hasNext() || types.hasNext() || nextType != null;
            }

            @Override
            public Edit next() {
                if (!hasNext()) throw new NoSuchElementException();
                int remaining = EDIT_CHOICE_BYTES;
                var exact = new HashMap<UUID, Boolean>();
                while (remaining >= ENTITY_CHOICE_BYTES && entities.hasNext()) {
                    var entry = entities.next();
                    exact.put(entry.getKey(), entry.getValue());
                    remaining -= ENTITY_CHOICE_BYTES;
                }
                var kinds = new HashMap<ResourceLocation, Boolean>();
                while (nextType != null || types.hasNext()) {
                    if (nextType == null) nextType = types.next();
                    int bytes = typeChoiceBytes(nextType.getKey());
                    if (remaining < bytes) break;
                    kinds.put(nextType.getKey(), nextType.getValue());
                    remaining -= bytes;
                    nextType = null;
                }
                return new Edit(edit.nonce(), edit.revision(), edit.purpose(), part++, edit.entityCount(), edit.typeCount(),
                        withChoices(spec, exact, kinds), edit.shownSouls());
            }
        };
    }

    /** One pending edit, with the overwrite runtime checking the authenticated nonce and request rate first. */
    public static final class EditReceiver {
        @Nullable private SessionNonce nonce;
        private int revision = -1;
        @Nullable private PendingEdit pending;

        public void retain(@Nullable SessionNonce current, long now) {
            if (!Objects.equals(nonce, current)) {
                nonce = current;
                revision = -1;
                pending = null;
            } else if (pending != null && now - pending.lastProgress >= EDIT_IDLE_TICKS) {
                pending = null;
            }
        }

        @Nullable
        public Edit accept(Edit fragment, long now) {
            if (!fragment.nonce().equals(nonce)) return null;
            retain(nonce, now);
            if (fragment.revision() < revision) return null;
            if (fragment.revision() > revision) {
                revision = fragment.revision();
                pending = null;
                if (fragment.part() != 0) return null;
                if (fragment.spec().entities().size() == fragment.entityCount()
                        && fragment.spec().types().size() == fragment.typeCount()) return fragment;
                pending = new PendingEdit(fragment);
            }

            PendingEdit current = pending;
            if (current == null) return null;
            if (!current.append(fragment, now)) {
                pending = null;
                return null;
            }
            if (!current.complete()) return null;
            pending = null;
            return current.finish();
        }
    }

    private static final class PendingEdit {
        private final Edit first;
        private final Map<UUID, Boolean> entities = new HashMap<>();
        private final Map<ResourceLocation, Boolean> types = new HashMap<>();
        private int nextPart;
        private long lastProgress;

        PendingEdit(Edit first) {
            this.first = first;
        }

        boolean append(Edit fragment, long now) {
            TimeFlowSpec spec = fragment.spec();
            TimeFlowSpec original = first.spec();
            if (fragment.part() != nextPart || fragment.purpose() != first.purpose()
                    || fragment.shownSouls() != first.shownSouls()
                    || fragment.entityCount() != first.entityCount() || fragment.typeCount() != first.typeCount()
                    || spec.scope() != original.scope() || spec.radiusChunks() != original.radiusChunks()
                    || spec.multiplier() != original.multiplier() || spec.thought() != original.thought()
                    || spec.permanent() != original.permanent()
                    || spec.entities().size() > first.entityCount() - entities.size()
                    || spec.types().size() > first.typeCount() - types.size()
                    || !addUnique(entities, spec.entities()) || !addUnique(types, spec.types())) {
                return false;
            }
            lastProgress = now;
            nextPart++;
            return true;
        }

        boolean complete() {
            return entities.size() == first.entityCount() && types.size() == first.typeCount();
        }

        Edit finish() {
            return new Edit(first.nonce(), first.revision(), first.purpose(), withChoices(first.spec(), entities, types),
                    first.shownSouls());
        }
    }

    private static <K> boolean addUnique(Map<K, Boolean> destination, Map<K, Boolean> choices) {
        for (var entry : choices.entrySet()) {
            if (destination.putIfAbsent(entry.getKey(), entry.getValue()) != null) return false;
        }
        return true;
    }

    private static TimeFlowSpec withChoices(TimeFlowSpec source, Map<UUID, Boolean> entities,
            Map<ResourceLocation, Boolean> types) {
        return new TimeFlowSpec(source.scope(), source.radiusChunks(), source.multiplier(), source.thought(),
                entities, types, source.permanent());
    }

    private static int typeChoiceBytes(ResourceLocation type) {
        return type.toString().length() + 3;
    }

    private static void writeEdit(FriendlyByteBuf buf, Edit edit) {
        if (edit.spec().entities().size() > EDIT_CHOICE_BYTES / ENTITY_CHOICE_BYTES) {
            throw new IllegalArgumentException("Time-flow edit fragment is too large");
        }
        int remaining = EDIT_CHOICE_BYTES - ENTITY_CHOICE_BYTES * edit.spec().entities().size();
        for (var type : edit.spec().types().keySet()) {
            remaining -= typeChoiceBytes(type);
            if (remaining < 0) throw new IllegalArgumentException("Time-flow edit fragment is too large");
        }
        buf.writeUUID(edit.nonce().value());
        buf.writeVarInt(edit.revision());
        buf.writeEnum(edit.purpose());
        buf.writeVarInt(edit.part());
        buf.writeVarInt(edit.entityCount());
        buf.writeVarInt(edit.typeCount());
        writeSpec(buf, edit.spec());
        buf.writeLong(edit.shownSouls());
    }

    private static Edit readEdit(FriendlyByteBuf buf) {
        if (buf.readableBytes() > MAX_EDIT_PART_BYTES) throw new DecoderException("Time-flow edit fragment is too large");
        var edit = new Edit(SessionNonce.from(buf.readUUID()), buf.readVarInt(), readEnum(buf, Purpose.values()),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), readSpec(buf), buf.readLong());
        requireEnd(buf);
        return edit;
    }

    public record Stop(SessionNonce nonce, UUID field) implements CustomPacketPayload {
        public static final Type<Stop> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_flow_stop_v2"));
        public static final StreamCodec<FriendlyByteBuf, Stop> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.nonce().value());
                    buf.writeUUID(value.field());
                }, buf -> new Stop(SessionNonce.from(buf.readUUID()), buf.readUUID()));

        @Override public Type<Stop> type() { return TYPE; }
    }

    /** {@code taken}: whether he now speaks the write, or may aim the area. */
    public record Reply(int revision, boolean taken, TimeFlowSpec request, Code code, long souls) {}

    /** {@code aimed}: the area he is placing with the crosshair. */
    public record State(@Nullable SessionNonce nonce, Limits limits, @Nullable TimeFlowSpec aimed,
            @Nullable Reply reply, List<ActiveRow> fields) {
        public State {
            fields = List.copyOf(fields);
        }
    }

    public record StatePart(long sequence, int part, boolean last, byte[] bytes) implements CustomPacketPayload {
        public static final Type<StatePart> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_flow_state_v2"));
        public static final StreamCodec<FriendlyByteBuf, StatePart> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarLong(value.sequence());
                    buf.writeVarInt(value.part());
                    buf.writeBoolean(value.last());
                    buf.writeByteArray(value.bytes());
                }, buf -> {
                    var packet = new StatePart(buf.readVarLong(), buf.readVarInt(), buf.readBoolean(),
                            buf.readByteArray(MAX_STATE_PART_BYTES));
                    requireEnd(buf);
                    return packet;
                });

        public StatePart {
            if (sequence <= 0 || part < 0 || bytes.length == 0 || bytes.length > MAX_STATE_PART_BYTES) {
                throw new IllegalArgumentException("Invalid time-flow state fragment");
            }
        }

        @Override public Type<StatePart> type() { return TYPE; }
    }

    public static void sendState(State state, Consumer<StatePart> send) {
        long sequence = STATE_SEQUENCE.incrementAndGet();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writeState(buf, state);
            for (int part = 0; buf.isReadable(); part++) {
                byte[] bytes = new byte[Math.min(buf.readableBytes(), MAX_STATE_PART_BYTES)];
                buf.readBytes(bytes);
                send.accept(new StatePart(sequence, part, !buf.isReadable(), bytes));
            }
        } finally {
            buf.release();
        }
    }

    /** The client publishes only a complete snapshot, in connection order. */
    public static final class StateReceiver {
        private long newest;
        @Nullable private List<byte[]> pending;

        public void clear() {
            newest = 0;
            pending = null;
        }

        @Nullable
        public State accept(StatePart packet) {
            if (packet.sequence() < newest) return null;
            if (packet.sequence() > newest) {
                newest = packet.sequence();
                pending = packet.part() == 0 ? new ArrayList<>() : null;
            }
            List<byte[]> pieces = pending;
            if (pieces == null) return null;
            if (packet.part() != pieces.size()) {
                pending = null;
                return null;
            }
            pieces.add(packet.bytes());
            if (!packet.last()) return null;

            pending = null;
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(pieces.size(), pieces.toArray(byte[][]::new)));
            try {
                State state = readState(buf);
                requireEnd(buf);
                return state;
            } finally {
                buf.release();
            }
        }
    }

    private static void writeSpec(FriendlyByteBuf buf, TimeFlowSpec spec) {
        buf.writeEnum(spec.scope());
        buf.writeVarInt(spec.radiusChunks());
        buf.writeFloat(spec.multiplier());
        buf.writeEnum(spec.thought());
        buf.writeBoolean(spec.permanent());
        buf.writeVarInt(spec.entities().size());
        spec.entities().forEach((key, affect) -> {
            buf.writeUUID(key);
            buf.writeBoolean(affect);
        });
        buf.writeVarInt(spec.types().size());
        spec.types().forEach((key, affect) -> {
            buf.writeUtf(key.toString(), TimeFlowSpec.MAX_TYPE_ID_LENGTH);
            buf.writeBoolean(affect);
        });
    }

    private static TimeFlowSpec readSpec(FriendlyByteBuf buf) {
        Scope scope = readEnum(buf, Scope.values());
        int radius = buf.readVarInt();
        float multiplier = buf.readFloat();
        var thought = readEnum(buf, TimeFlowSpec.Thought.values());
        boolean permanent = buf.readBoolean();
        var entities = readChoices(buf, ENTITY_CHOICE_BYTES, input -> input.readUUID());
        var types = readChoices(buf, 2, input -> ResourceLocation.parse(input.readUtf(TimeFlowSpec.MAX_TYPE_ID_LENGTH)));
        return new TimeFlowSpec(scope, radius, multiplier, thought, entities, types, permanent);
    }

    private static <K> Map<K, Boolean> readChoices(FriendlyByteBuf buf, int minEntryBytes,
            Function<FriendlyByteBuf, K> keys) {
        int count = readCount(buf, minEntryBytes);
        var result = new HashMap<K, Boolean>();
        for (int i = 0; i < count; i++) {
            if (result.putIfAbsent(keys.apply(buf), buf.readBoolean()) != null) {
                throw new DecoderException("Duplicate time-flow entity choice");
            }
        }
        return result;
    }

    private static int readCount(FriendlyByteBuf buf, int minEntryBytes) {
        int count = buf.readVarInt();
        if (count < 0 || count > buf.readableBytes() / minEntryBytes) {
            throw new DecoderException("Invalid time-flow list size " + count);
        }
        return count;
    }

    private static <E extends Enum<E>> E readEnum(FriendlyByteBuf buf, E[] values) {
        int index = buf.readVarInt();
        if (index < 0 || index >= values.length) throw new DecoderException("Invalid time-flow enum ordinal " + index);
        return values[index];
    }

    private static void requireEnd(FriendlyByteBuf buf) {
        if (buf.isReadable()) throw new DecoderException("Unexpected data in time-flow packet");
    }

    private static void writeState(FriendlyByteBuf buf, State state) {
        buf.writeBoolean(state.nonce() != null);
        if (state.nonce() != null) buf.writeUUID(state.nonce().value());
        Limits limits = state.limits();
        buf.writeBoolean(limits.available());
        buf.writeVarInt(limits.areaRadiusChunks());
        buf.writeBoolean(limits.dimension());
        buf.writeBoolean(limits.universe());
        buf.writeBoolean(limits.realm());
        buf.writeFloat(limits.minimum());
        buf.writeFloat(limits.maximum());
        buf.writeVarInt(limits.absorbedParts());
        buf.writeBoolean(state.aimed() != null);
        if (state.aimed() != null) writeSpec(buf, state.aimed());
        buf.writeBoolean(state.reply() != null);
        if (state.reply() != null) {
            Reply reply = state.reply();
            buf.writeVarInt(reply.revision());
            buf.writeBoolean(reply.taken());
            writeSpec(buf, reply.request());
            buf.writeEnum(reply.code());
            buf.writeVarLong(reply.souls());
        }
        buf.writeVarInt(state.fields().size());
        for (ActiveRow field : state.fields()) {
            buf.writeUUID(field.id());
            writeSpec(buf, field.spec());
            buf.writeResourceLocation(field.dimension());
            buf.writeInt(field.chunkX());
            buf.writeInt(field.chunkZ());
            buf.writeBoolean(field.realm() != null);
            if (field.realm() != null) buf.writeUUID(field.realm());
            buf.writeBoolean(field.effective());
        }
    }

    private static State readState(FriendlyByteBuf buf) {
        SessionNonce nonce = buf.readBoolean() ? SessionNonce.from(buf.readUUID()) : null;
        var limits = new Limits(buf.readBoolean(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
        TimeFlowSpec aimed = buf.readBoolean() ? readSpec(buf) : null;
        Reply reply = buf.readBoolean() ? new Reply(buf.readVarInt(), buf.readBoolean(), readSpec(buf),
                readEnum(buf, Code.values()), buf.readVarLong()) : null;
        int size = readCount(buf, 16);
        var active = new ArrayList<ActiveRow>();
        for (int i = 0; i < size; i++) {
            active.add(new ActiveRow(buf.readUUID(), readSpec(buf), buf.readResourceLocation(),
                    buf.readInt(), buf.readInt(), buf.readBoolean() ? buf.readUUID() : null, buf.readBoolean()));
        }
        return new State(nonce, limits, aimed, reply, active);
    }
}
