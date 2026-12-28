package rotp.addons.twoh.net;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

/** The same typed fields travel in a quote, an order and its public preview. No native plans or item data. */
final class OverwriteInputCodecs {
    static final int MAX_FIELDS = 32;
    private static final int MAX_INPUT_BYTES = 8192;
    static final StreamCodec<FriendlyByteBuf, UUID> UUID_CODEC =
            StreamCodec.of((buf, id) -> buf.writeUUID(id), buf -> buf.readUUID());
    static final StreamCodec<FriendlyByteBuf, UUID> OPTIONAL_UUID = nullable(UUID_CODEC);
    private static final StreamCodec<FriendlyByteBuf, OperationSchema.InputKind> INPUT_KIND =
            enumCodec(OperationSchema.InputKind.class);
    private static final StreamCodec<FriendlyByteBuf, SubjectRef.Kind> SUBJECT_KIND = enumCodec(SubjectRef.Kind.class);
    private static final StreamCodec<FriendlyByteBuf, WriteRequest.Input> INPUT =
            StreamCodec.of(OverwriteInputCodecs::writeInput, OverwriteInputCodecs::readInput);
    private static final StreamCodec<FriendlyByteBuf, Map<String, WriteRequest.Input>> FIELDS =
            map(TEXT, INPUT, MAX_FIELDS);
    static final StreamCodec<FriendlyByteBuf, Map<String, WriteRequest.Input>> INPUTS = StreamCodec.of(
            (buf, inputs) -> {
                int start = buf.writerIndex();
                FIELDS.encode(buf, inputs);
                if (buf.writerIndex() - start > MAX_INPUT_BYTES) throw new EncoderException("Oversized overwrite input");
            }, buf -> {
                int start = buf.readerIndex();
                var fields = FIELDS.decode(buf);
                if (buf.readerIndex() - start > MAX_INPUT_BYTES) throw new DecoderException("Oversized overwrite input");
                return fields;
            });
    static final StreamCodec<FriendlyByteBuf, WriteRequest.Parameters> PARAMETERS = StreamCodec.composite(
            NUMBER, WriteRequest.Parameters::magnitude, TEXT, WriteRequest.Parameters::option,
            TEXT, WriteRequest.Parameters::shape, BOOL, WriteRequest.Parameters::permanent,
            INPUTS, WriteRequest.Parameters::inputs, WriteRequest.Parameters::new);

    private OverwriteInputCodecs() {}

    /** Check edited or restored orders before they enter the send queue. */
    static Map<String, WriteRequest.Input> checkedInputs(Map<String, WriteRequest.Input> values) {
        if (values.isEmpty()) return Map.of();
        var copy = Map.copyOf(values);
        if (copy.keySet().stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Empty overwrite field name");
        }
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            INPUTS.encode(buffer, copy);
        } catch (EncoderException ex) {
            throw new IllegalArgumentException("Invalid overwrite inputs", ex);
        } finally {
            buffer.release();
        }
        return copy;
    }

    static <K, V> StreamCodec<FriendlyByteBuf, Map<K, V>> map(StreamCodec<FriendlyByteBuf, K> key,
            StreamCodec<FriendlyByteBuf, V> value, int max) {
        return StreamCodec.of((buf, entries) -> {
            if (entries.size() > max) throw new EncoderException("Too many overwrite fields");
            buf.writeVarInt(entries.size());
            entries.forEach((name, field) -> {
                key.encode(buf, name);
                value.encode(buf, field);
            });
        }, buf -> {
            int count = buf.readVarInt();
            if (count < 0 || count > max || count > buf.readableBytes()) {
                throw new DecoderException("Invalid overwrite field count");
            }
            if (count == 0) return Map.of();
            var entries = new HashMap<K, V>();
            for (int index = 0; index < count; index++) {
                K name = key.decode(buf);
                if (entries.containsKey(name)) throw new DecoderException("Duplicate overwrite field");
                entries.put(name, value.decode(buf));
            }
            return Map.copyOf(entries);
        });
    }

    private static void writeInput(FriendlyByteBuf buf, WriteRequest.Input input) {
        INPUT_KIND.encode(buf, input.kind());
        switch (input) {
            case WriteRequest.Amount amount -> NUMBER.encode(buf, amount.value());
            case WriteRequest.Text text -> TEXT.encode(buf, text.value());
            case WriteRequest.Flag flag -> BOOL.encode(buf, flag.value());
            case WriteRequest.Selection selection -> TEXT.encode(buf, selection.key());
            case WriteRequest.RegistryId registry -> ID.encode(buf, registry.id());
            case WriteRequest.Related related -> writeSubject(buf, related.subject());
        }
    }

    private static WriteRequest.Input readInput(FriendlyByteBuf buf) {
        return switch (INPUT_KIND.decode(buf)) {
            case NUMBER -> new WriteRequest.Amount(NUMBER.decode(buf));
            case TEXT -> new WriteRequest.Text(TEXT.decode(buf));
            case FLAG -> new WriteRequest.Flag(BOOL.decode(buf));
            case CHOICE -> new WriteRequest.Selection(TEXT.decode(buf));
            case REGISTRY_ID -> new WriteRequest.RegistryId(ID.decode(buf));
            case SUBJECT -> new WriteRequest.Related(readSubject(buf));
        };
    }

    /** A related subject is only a selector. The server resolves its dimension and identity again. */
    private static void writeSubject(FriendlyByteBuf buf, SubjectRef subject) {
        ID.encode(buf, subject.dimension());
        switch (subject) {
            case SubjectRef.Entity entity -> {
                buf.writeByte(0);
                SUBJECT_KIND.encode(buf, entity.kind());
                buf.writeUUID(entity.entityId());
            }
            case SubjectRef.Item item -> {
                buf.writeByte(1);
                SUBJECT_KIND.encode(buf, item.kind());
                buf.writeUUID(item.holder());
                TEXT.encode(buf, item.location());
                ID.encode(buf, item.itemId());
                OPTIONAL_UUID.encode(buf, item.nativeId().orElse(null));
            }
            case SubjectRef.Stand stand -> {
                buf.writeByte(2);
                buf.writeUUID(stand.userId());
                ID.encode(buf, stand.standId());
                buf.writeBoolean(stand.slot().isPresent());
                stand.slot().ifPresent(buf::writeVarInt);
                OPTIONAL_UUID.encode(buf, stand.manifestation().orElse(null));
                OPTIONAL_UUID.encode(buf, stand.action().orElse(null));
            }
            case SubjectRef.Area area -> {
                buf.writeByte(3);
                buf.writeVarInt(area.origin().getX());
                buf.writeVarInt(area.origin().getY());
                buf.writeVarInt(area.origin().getZ());
                buf.writeBoolean(area.field().isPresent());
                area.field().ifPresent(field -> ID.encode(buf, field));
            }
        }
    }

    private static SubjectRef readSubject(FriendlyByteBuf buf) {
        var dimension = ID.decode(buf);
        return switch (buf.readUnsignedByte()) {
            case 0 -> new SubjectRef.Entity(SUBJECT_KIND.decode(buf), dimension, buf.readUUID());
            case 1 -> new SubjectRef.Item(SUBJECT_KIND.decode(buf), dimension, buf.readUUID(),
                    TEXT.decode(buf), ID.decode(buf), Optional.ofNullable(OPTIONAL_UUID.decode(buf)));
            case 2 -> new SubjectRef.Stand(dimension, buf.readUUID(), ID.decode(buf),
                    buf.readBoolean() ? OptionalInt.of(buf.readVarInt()) : OptionalInt.empty(),
                    Optional.ofNullable(OPTIONAL_UUID.decode(buf)), Optional.ofNullable(OPTIONAL_UUID.decode(buf)));
            case 3 -> new SubjectRef.Area(dimension, new BlockPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()),
                    buf.readBoolean() ? Optional.of(ID.decode(buf)) : Optional.empty());
            default -> throw new DecoderException("Unknown related overwrite subject");
        };
    }
}
