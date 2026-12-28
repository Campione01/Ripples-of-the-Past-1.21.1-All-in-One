package rotp.addons.twoh.net;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.past.PastBeing;
import rotp.addons.twoh.overwrite.past.PastChoice;
import rotp.addons.twoh.overwrite.past.PastFact;
import rotp.addons.twoh.overwrite.past.PastKind;
import rotp.addons.twoh.overwrite.past.PastLine;
import rotp.addons.twoh.overwrite.past.PastList;
import rotp.addons.twoh.overwrite.past.PastOption;
import rotp.addons.twoh.overwrite.past.PastSubject;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

/** The past of one target of an open page, sent when it is asked for. */
public final class PastPayloads {
    /** The record of a line that its reader has not written. */
    public static final int NO_RECORD = -1;

    private static final StreamCodec<FriendlyByteBuf, PastBeing> BEING = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PastBeing::id, ID, PastBeing::type,
            ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, PastBeing::name, BOOL, PastBeing::player, PastBeing::new);
    private static final StreamCodec<FriendlyByteBuf, PastFact> FACT = StreamCodec.composite(
            enumCodec(PastKind.class), PastFact::kind, TEXT, PastFact::form, ByteBufCodecs.optional(BEING), PastFact::who,
            NUMBER, PastFact::number, ByteBufCodecs.optional(ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC), PastFact::thing,
            ByteBufCodecs.optional(ID), PastFact::place, PastFact::new);
    private static final StreamCodec<FriendlyByteBuf, PastSubject> SUBJECT = TEXT.map(PastSubject::new, PastSubject::id);
    private static final StreamCodec<FriendlyByteBuf, PastChoice> CHOICE = StreamCodec.composite(
            SUBJECT, PastChoice::subject, enumCodec(PastOption.class), PastChoice::option, FACT, PastChoice::says,
            BOOL, PastChoice::together, ByteBufCodecs.optional(ID), PastChoice::through, PastChoice::new);

    private PastPayloads() {}

    /**
     * Something that can be said instead, on its way to the reader.
     *
     * @param on the row that an order for it names; {@link TargetRef#NONE} for the one in whose past the line stands
     */
    public record Offer(PastChoice choice, TargetRef on) {
        private static final StreamCodec<FriendlyByteBuf, Offer> CODEC = StreamCodec.composite(
                CHOICE, Offer::choice, TARGET_REF, Offer::on, Offer::new);
    }

    /**
     * A line on its way to its reader.
     *
     * @param line its {@link PastLine#own} and {@link PastLine#choices} stay behind: a client has rows for them
     * @param record the row of the reader's record among those of the being that {@link PastLine#whose} names;
     *        {@link #NO_RECORD} for none
     */
    public record Line(PastLine line, int record, List<Offer> offers) {
        private static final StreamCodec<FriendlyByteBuf, PastLine.State> STATE = enumCodec(PastLine.State.class);
        private static final StreamCodec<FriendlyByteBuf, Optional<PastFact>> WAS = ByteBufCodecs.optional(FACT);
        private static final StreamCodec<FriendlyByteBuf, List<Offer>> OFFERS = pagedList(Offer.CODEC);
        static final StreamCodec<FriendlyByteBuf, Line> CODEC = StreamCodec.of((buf, value) -> {
            PastLine line = value.line();
            UUIDUtil.STREAM_CODEC.encode(buf, line.whose());
            SUBJECT.encode(buf, line.subject());
            STATE.encode(buf, line.state());
            buf.writeLong(line.agoTicks());
            FACT.encode(buf, line.now());
            WAS.encode(buf, line.was());
            buf.writeInt(value.record());
            OFFERS.encode(buf, value.offers());
        }, buf -> new Line(new PastLine(UUIDUtil.STREAM_CODEC.decode(buf), SUBJECT.decode(buf), STATE.decode(buf), buf.readLong(),
                FACT.decode(buf), WAS.decode(buf), Optional.empty(), List.of()), buf.readInt(), OFFERS.decode(buf)));

        public Line {
            offers = List.copyOf(offers);
        }
    }

    /** @param whole all of it is asked for; otherwise only the lines that are told where there is room for a few */
    public record Query(SessionNonce nonce, int requestId, TargetRef target, boolean whole) implements CustomPacketPayload {
        public static final Type<Query> TYPE = new Type<>(id("overwrite_past_query"));
        public static final StreamCodec<FriendlyByteBuf, Query> STREAM_CODEC = StreamCodec.composite(
                NONCE, Query::nonce, INT, Query::requestId, TARGET_REF, Query::target, BOOL, Query::whole, Query::new);

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    /** The answer to a {@link Query}, with what that asked for; {@code foremost} as {@link PastList} has it. */
    public record Past(SessionNonce nonce, int requestId, TargetRef target, boolean whole, List<Line> lines, List<Integer> foremost)
            implements CustomPacketPayload {
        public static final Type<Past> TYPE = new Type<>(id("overwrite_past"));
        public static final StreamCodec<FriendlyByteBuf, Past> STREAM_CODEC = StreamCodec.composite(
                NONCE, Past::nonce, INT, Past::requestId, TARGET_REF, Past::target, BOOL, Past::whole,
                pagedList(Line.CODEC), Past::lines, list(INT, PastList.FOREMOST), Past::foremost, Past::new);

        public Past {
            lines = List.copyOf(lines);
            foremost = List.copyOf(foremost);
        }

        @Override
        public Type<Past> type() {
            return TYPE;
        }
    }
}
