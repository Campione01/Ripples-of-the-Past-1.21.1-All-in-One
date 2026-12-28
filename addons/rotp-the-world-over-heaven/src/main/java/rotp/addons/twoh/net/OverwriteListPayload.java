package rotp.addons.twoh.net;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Ordered S2C pages of one logical update. Chunking by encoded size also covers large nested rows. */
public record OverwriteListPayload(Kind kind, int page, boolean last, byte[] data) implements CustomPacketPayload {
    public static final int PAGE_BYTES = 64 * 1024;
    public static final Type<OverwriteListPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_list_page"));
    public static final StreamCodec<FriendlyByteBuf, OverwriteListPayload> STREAM_CODEC = StreamCodec.of(
            (buf, part) -> {
                buf.writeEnum(part.kind());
                buf.writeVarInt(part.page());
                buf.writeBoolean(part.last());
                buf.writeByteArray(part.data());
            }, buf -> new OverwriteListPayload(OverwriteWireCodecs.enumCodec(Kind.class).decode(buf),
                    buf.readVarInt(), buf.readBoolean(), buf.readByteArray(PAGE_BYTES)));

    public OverwriteListPayload {
        if (page < 0 || data.length == 0 || data.length > PAGE_BYTES || !last && data.length != PAGE_BYTES) {
            throw new IllegalArgumentException("Invalid overwrite list page");
        }
    }

    public enum Kind {
        OPEN, UPDATE, LEDGER, ARMED, CHARGE, ZONES, MARKS, FX, DEFINITIONS, QUOTES, PREFS
    }

    public static boolean sendPages(CustomPacketPayload payload, Consumer<OverwriteListPayload> send) {
        return switch (payload) {
            case OverwriteDefsPayload definitions -> send(Kind.DEFINITIONS, OverwriteDefsPayload.STREAM_CODEC, definitions, send);
            case OverwriteQuotes.Reply quotes -> send(Kind.QUOTES, OverwriteQuotes.Reply.STREAM_CODEC, quotes, send);
            case OverwritePrefsStatePayload prefs -> send(Kind.PREFS, OverwritePrefsStatePayload.STREAM_CODEC, prefs, send);
            case OverwritePagePayload open -> send(Kind.OPEN, OverwritePagePayload.STREAM_CODEC, open, send);
            case OverwritePageUpdatePayload update -> send(Kind.UPDATE, OverwritePageUpdatePayload.STREAM_CODEC, update, send);
            case OverwritesPayload ledger -> send(Kind.LEDGER, OverwritesPayload.STREAM_CODEC, ledger, send);
            case OverwriteArmedPayload armed -> send(Kind.ARMED, OverwriteArmedPayload.STREAM_CODEC, armed, send);
            case OverwriteChargeV2Payload charge -> send(Kind.CHARGE, OverwriteChargeV2Payload.STREAM_CODEC, charge, send);
            case WorldZonesPayload zones -> send(Kind.ZONES, WorldZonesPayload.STREAM_CODEC, zones, send);
            case TouchMarksV2Payload marks -> send(Kind.MARKS, TouchMarksV2Payload.STREAM_CODEC, marks, send);
            case OverwriteFxPayload fx -> send(Kind.FX, OverwriteFxPayload.STREAM_CODEC, fx, send);
            default -> false;
        };
    }

    private static <T> boolean send(Kind kind, StreamCodec<FriendlyByteBuf, T> codec, T value,
            Consumer<OverwriteListPayload> send) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            // Keep ordinary definition snapshots on their existing login channel.
            if (buf.readableBytes() <= (kind == Kind.DEFINITIONS ? 12 * PAGE_BYTES : PAGE_BYTES)) return false;
            int page = 0;
            while (buf.isReadable()) {
                byte[] data = new byte[Math.min(PAGE_BYTES, buf.readableBytes())];
                buf.readBytes(data);
                send.accept(new OverwriteListPayload(kind, page++, !buf.isReadable(), data));
            }
            return true;
        } finally {
            buf.release();
        }
    }

    public static final class Receiver {
        private final List<byte[]> pages = new ArrayList<>();
        private Kind kind;
        private long receivedBytes;

        /** Return a complete message once, after all ordered pages have arrived on this connection. */
        public CustomPacketPayload accept(OverwriteListPayload part) {
            if (part.page() == 0) {
                clear();
                kind = part.kind();
            }
            if (part.kind() != kind || part.page() != pages.size()
                    || receivedBytes + part.data().length > Integer.MAX_VALUE) {
                clear();
                throw new DecoderException("Nonconsecutive overwrite list pages");
            }
            pages.add(part.data());
            receivedBytes += part.data().length;
            if (!part.last()) return null;

            ByteBuf[] buffers = pages.stream().map(Unpooled::wrappedBuffer).toArray(ByteBuf[]::new);
            var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(buffers.length, buffers));
            try {
                CustomPacketPayload payload = switch (kind) {
                    case DEFINITIONS -> OverwriteDefsPayload.STREAM_CODEC.decode(buf);
                    case QUOTES -> OverwriteQuotes.Reply.STREAM_CODEC.decode(buf);
                    case PREFS -> OverwritePrefsStatePayload.STREAM_CODEC.decode(buf);
                    case OPEN -> OverwritePagePayload.STREAM_CODEC.decode(buf);
                    case UPDATE -> OverwritePageUpdatePayload.STREAM_CODEC.decode(buf);
                    case LEDGER -> OverwritesPayload.STREAM_CODEC.decode(buf);
                    case ARMED -> OverwriteArmedPayload.STREAM_CODEC.decode(buf);
                    case CHARGE -> OverwriteChargeV2Payload.STREAM_CODEC.decode(buf);
                    case ZONES -> WorldZonesPayload.STREAM_CODEC.decode(buf);
                    case MARKS -> TouchMarksV2Payload.STREAM_CODEC.decode(buf);
                    case FX -> OverwriteFxPayload.STREAM_CODEC.decode(buf);
                };
                if (buf.isReadable()) throw new DecoderException("Trailing overwrite list data");
                return payload;
            } finally {
                buf.release();
                clear();
            }
        }

        private void clear() {
            pages.clear();
            receivedBytes = 0;
            kind = null;
        }
    }

    @Override
    public Type<OverwriteListPayload> type() {
        return TYPE;
    }
}
