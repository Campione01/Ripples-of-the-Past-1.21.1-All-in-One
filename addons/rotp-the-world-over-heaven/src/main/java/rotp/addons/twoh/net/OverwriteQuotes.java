package rotp.addons.twoh.net;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

public final class OverwriteQuotes {
    private static final int MAX_ROWS = 32;
    private static final StreamCodec<FriendlyByteBuf, Selection> SELECTION = StreamCodec.composite(
            TARGET_REF, Selection::target, OPERATION, Selection::operation, Selection::new);
    private static final StreamCodec<FriendlyByteBuf, Quote> QUOTE = StreamCodec.composite(
            SELECTION, Quote::selection, enumCodec(Code.class), Quote::status, LONG, Quote::souls, Quote::new);

    private OverwriteQuotes() {}

    public record Selection(TargetRef target, Operation operation) {}
    public record Quote(Selection selection, Code status, long souls) {
        public Quote {
            if (status == Code.OK ? souls < 0 : souls != -1) throw new IllegalArgumentException("Invalid quote amount");
        }
    }

    public record Request(SessionNonce nonce, int requestId, List<Selection> selections) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_quote"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                NONCE, Request::nonce, INT, Request::requestId, list(SELECTION, MAX_ROWS), Request::selections, Request::new);

        public Request {
            selections = List.copyOf(selections);
            if (selections.size() > MAX_ROWS || requestId < 0) {
                throw new IllegalArgumentException("Invalid quote request");
            }
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Reply(SessionNonce nonce, int requestId, List<Quote> quotes) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_quote_result"));
        public static final StreamCodec<FriendlyByteBuf, Reply> STREAM_CODEC = StreamCodec.composite(
                NONCE, Reply::nonce, INT, Reply::requestId, list(QUOTE, MAX_ROWS), Reply::quotes, Reply::new);

        public Reply {
            quotes = List.copyOf(quotes);
            if (quotes.isEmpty() || quotes.size() > MAX_ROWS || requestId < 0) {
                throw new IllegalArgumentException("Invalid quote response");
            }
        }

        @Override public Type<Reply> type() { return TYPE; }
    }
}
