package rotp.addons.twoh.net;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.OverwriteProvider.Choice;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.addons.twoh.net.OverwriteInputCodecs.*;
import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

public final class OverwriteQuotes {
    private static final int MAX_ROWS = 32;
    private static final StreamCodec<FriendlyByteBuf, Selection> SELECTION = StreamCodec.composite(
            TARGET_REF, Selection::target, OPERATION, Selection::operation, nullable(ITEM_EDIT), Selection::itemEdit,
            Selection::new);
    private static final StreamCodec<FriendlyByteBuf, Label> LABEL = StreamCodec.composite(
            TEXT, Label::key, list(TEXT, 32), Label::arguments, Label::new);
    private static final StreamCodec<FriendlyByteBuf, Choice> CHOICE = StreamCodec.composite(
            TEXT, Choice::key, LABEL, Choice::label, Choice::new);
    private static final StreamCodec<FriendlyByteBuf, Detail> DETAIL = StreamCodec.composite(
            nullable(PARAMETERS), Detail::effective, LONG, Detail::durationTicks, INT, Detail::affectedCount,
            map(ID, NUMBER, MAX_FIELDS), Detail::resourceCosts, nullable(LABEL), Detail::label,
            map(TEXT, list(CHOICE, MAX_DEFINITIONS), MAX_FIELDS), Detail::choices, Detail::new);
    private static final StreamCodec<FriendlyByteBuf, Quote> QUOTE = StreamCodec.composite(
            SELECTION, Quote::selection, enumCodec(Code.class), Quote::status, LONG, Quote::souls,
            nullable(DETAIL), Quote::detail, OPTIONAL_UUID, Quote::quoteId, INT, Quote::refusedOperation, Quote::new);

    private OverwriteQuotes() {}

    /** {@code itemEdit}: every change the item editor would write in one press, for one price. */
    public record Selection(TargetRef target, Operation operation, @Nullable ItemEdit itemEdit) {
        public Selection {
            if (operation.quoteId() != null) throw new IllegalArgumentException("A preview cannot redeem a quote");
        }

        public Selection(TargetRef target, Operation operation) {
            this(target, operation, null);
        }
    }

    /** Only public values for this viewer. A refusal can still supply choices for an incomplete order. */
    public record Detail(@Nullable WriteRequest.Parameters effective, long durationTicks, int affectedCount,
            Map<ResourceLocation, Double> resourceCosts, @Nullable Label label, Map<String, List<Choice>> choices) {
        public Detail {
            resourceCosts = Map.copyOf(resourceCosts);
            if (durationTicks < 0 || affectedCount < 0 || resourceCosts.size() > MAX_FIELDS
                    || resourceCosts.values().stream().anyMatch(cost -> !Double.isFinite(cost) || cost < 0)
                    || choices.size() > MAX_FIELDS) {
                throw new IllegalArgumentException("Invalid overwrite preview");
            }
            var copied = new HashMap<String, List<Choice>>();
            choices.forEach((name, values) -> {
                if (values.size() > MAX_DEFINITIONS) throw new IllegalArgumentException("Too many overwrite choices");
                copied.put(name, List.copyOf(values));
            });
            choices = Map.copyOf(copied);
        }

        public static Detail ready(WritePlan.Ready plan, Map<String, List<Choice>> choices) {
            return new Detail(plan.effective(), plan.durationTicks(), plan.participants().size(),
                    plan.price().resourceCosts(), plan.preview().orElse(null), choices);
        }

        public static Detail refused(@Nullable Label label, Map<String, List<Choice>> choices) {
            return new Detail(null, 0, 0, Map.of(), label, choices);
        }

        /** Validate a provider's public strings and values before issuing a redeemable quote. */
        public boolean encodable() {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                DETAIL.encode(buffer, this);
                return true;
            } catch (IllegalArgumentException | EncoderException ex) {
                return false;
            } finally {
                buffer.release();
            }
        }
    }

    /** {@code refusedOperation}: the change of an item edit that a refusal is about, else -1. */
    public record Quote(Selection selection, Code status, long souls, @Nullable Detail detail, @Nullable UUID quoteId,
            int refusedOperation) {
        public Quote(Selection selection, Code status, long souls) {
            this(selection, status, souls, null, null);
        }

        public Quote(Selection selection, Code status, long souls, @Nullable Detail detail) {
            this(selection, status, souls, detail, null);
        }

        public Quote(Selection selection, Code status, long souls, @Nullable Detail detail, @Nullable UUID quoteId) {
            this(selection, status, souls, detail, quoteId, -1);
        }

        public Quote(Selection selection, Code status, long souls, int refusedOperation) {
            this(selection, status, souls, null, null, refusedOperation);
        }

        public Quote {
            if (status == Code.OK ? souls < 0 || refusedOperation != -1
                    : souls != -1 || quoteId != null || refusedOperation < -1) {
                throw new IllegalArgumentException("Invalid overwrite quote");
            }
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

        /** Leave room for packet metadata under the serverbound custom payload limit. */
        public static Request fitting(SessionNonce nonce, int requestId, List<Selection> selections) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                int count = 0;
                for (var selection : selections) {
                    if (count == MAX_ROWS) break;
                    SELECTION.encode(buffer, selection);
                    if (buffer.writerIndex() > 30 * 1024) break;
                    count++;
                }
                if (count == 0 && !selections.isEmpty()) throw new IllegalArgumentException("Oversized selection");
                return new Request(nonce, requestId, selections.subList(0, count));
            } finally {
                buffer.release();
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
