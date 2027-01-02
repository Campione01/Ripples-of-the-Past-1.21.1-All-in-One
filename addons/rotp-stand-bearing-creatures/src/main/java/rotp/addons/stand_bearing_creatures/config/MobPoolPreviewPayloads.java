package rotp.addons.stand_bearing_creatures.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;

import net.minecraft.Util;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Pool;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Draft;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * The settings screen's chance table asks the server for its creature Stand roll (MobStandPoolPreview) with the tier
 * settings as the table has them, and gets every Stand's weight and share back: the server's data packs, bans and records
 * decide, not the client's. It reads the roll and changes nothing. Optional on both sides: a side without SBC connects.
 */
public final class MobPoolPreviewPayloads {
    /** At most this many override lines in a request, each at most this long. */
    public static final int MAX_LINES = 1024;
    public static final int MAX_LINE = 256;
    public static final int MAX_ROWS = 4096;
    // a request sooner than this after the player's last is dropped; the table sends at most one per 5 ticks. Time, not
    // server ticks: a single player game paused behind the settings screen does not tick, and would answer no more
    static final long MIN_MILLIS_APART = 100L;
    private static final Map<ServerPlayer, Long> LAST_REQUEST = new WeakHashMap<>();
    private static volatile @Nullable Reply latest;

    private MobPoolPreviewPayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // 2: a row carries this world's records' factor; 3: a Stand a player holds is left out (PLAYER_HELD); 4: so is one
        // that has appeared by nature (APPEARED). A client of another version sees no table
        PayloadRegistrar registrar = event.registrar("4").optional();
        registrar.playToServer(Request.TYPE, Request.STREAM_CODEC, Request::handle);
        registrar.playToClient(Reply.TYPE, Reply.STREAM_CODEC, Reply::handle);
    }

    /** Sends the table's request; the client checks first that the server takes it. */
    public static void send(Request request) {
        PacketDistributor.sendToServer(request);
    }

    /** The last reply the client got, for the table on screen. */
    @Nullable
    public static Reply latest() {
        return latest;
    }

    /** The tier settings of a request as the server reads them: a weight off its bounds is clamped, a bad tier is uncommon. */
    public static Draft draftOf(Request request) {
        Tier defaultTier = Tier.parse(request.defaultTier());
        return new Draft(MobStandTiers.parseOverrides(request.overrides()), weight(request.common()), weight(request.uncommon()),
                weight(request.rare()), weight(request.veryRare()), defaultTier != null ? defaultTier : Tier.UNCOMMON);
    }

    private static double weight(double weight) {
        return Double.isFinite(weight) ? Math.max(0.0D, Math.min(MobStandTiers.MAX_WEIGHT, weight)) : 0.0D;
    }

    /** The answer to the player's request: the roll with its tier settings, or null right after his last request. */
    @Nullable
    public static Reply answer(ServerPlayer player, Request request) {
        long now = Util.getMillis();
        Long last = LAST_REQUEST.get(player);
        if (last != null && now >= last && now - last < MIN_MILLIS_APART) {
            return null;
        }
        LAST_REQUEST.put(player, now);
        return new Reply(request.id(), MobStandPoolPreview.with(draftOf(request)));
    }

    public record Request(int id, List<String> overrides, double common, double uncommon, double rare, double veryRare,
            String defaultTier) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(MobsWithPowersAddon.id("pool_preview_request"));
        private static final StreamCodec<ByteBuf, List<String>> LINES =
                ByteBufCodecs.stringUtf8(MAX_LINE).apply(ByteBufCodecs.list(MAX_LINES));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.of(Request::write, Request::read);

        public Request {
            overrides = List.copyOf(overrides);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        private static void write(FriendlyByteBuf buf, Request request) {
            buf.writeVarInt(request.id);
            LINES.encode(buf, request.overrides);
            buf.writeDouble(request.common);
            buf.writeDouble(request.uncommon);
            buf.writeDouble(request.rare);
            buf.writeDouble(request.veryRare);
            buf.writeUtf(request.defaultTier, 16);
        }

        private static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readVarInt(), LINES.decode(buf), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readUtf(16));
        }

        static void handle(Request request, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player && context.listener().hasChannel(Reply.TYPE)) {
                    Reply reply = answer(player, request);
                    if (reply != null) {
                        context.reply(reply);
                    }
                }
            });
        }
    }

    public record Reply(int id, Pool pool) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(MobsWithPowersAddon.id("pool_preview_reply"));
        public static final StreamCodec<FriendlyByteBuf, Reply> STREAM_CODEC = StreamCodec.of(Reply::write, Reply::read);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        private static void write(FriendlyByteBuf buf, Reply reply) {
            buf.writeVarInt(reply.id);
            buf.writeDouble(reply.pool.total());
            buf.writeVarInt(reply.pool.rows().size());
            for (Row row : reply.pool.rows()) {
                buf.writeResourceLocation(row.id());
                writeEntry(buf, row.entry());
                writeEntry(buf, row.defaultEntry());
                buf.writeDouble(row.weight());
                buf.writeVarInt(row.reason() == null ? 0 : row.reason().ordinal() + 1);
                buf.writeDouble(row.factor());
            }
        }

        private static Reply read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            double total = buf.readDouble();
            int size = buf.readVarInt();
            if (size < 0 || size > MAX_ROWS) {
                throw new DecoderException("A pool preview of " + size + " Stands");
            }
            List<Row> rows = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                ResourceLocation stand = buf.readResourceLocation();
                Entry entry = readEntry(buf);
                Entry defaultEntry = readEntry(buf);
                double weight = buf.readDouble();
                int reason = buf.readVarInt();
                if (reason < 0 || reason > Reason.values().length) {
                    throw new DecoderException("No such pool reason " + reason);
                }
                double factor = buf.readDouble();
                if (!(factor >= 0.0D && factor <= 1.0D)) {
                    throw new DecoderException("A records factor of " + factor);
                }
                rows.add(new Row(stand, entry, defaultEntry, weight, reason == 0 ? null : Reason.values()[reason - 1],
                        factor));
            }
            return new Reply(id, new Pool(rows, total));
        }

        private static void writeEntry(FriendlyByteBuf buf, Entry entry) {
            buf.writeVarInt(entry.isNumber() ? 0 : entry.tier().ordinal() + 1);
            buf.writeDouble(entry.weight());
        }

        private static Entry readEntry(FriendlyByteBuf buf) {
            int tier = buf.readVarInt();
            double weight = buf.readDouble();
            if (tier < 0 || tier > Tier.values().length) {
                throw new DecoderException("No such tier " + tier);
            }
            return tier == 0 ? Entry.number(weight) : new Entry(Tier.values()[tier - 1], weight);
        }

        static void handle(Reply reply, IPayloadContext context) {
            context.enqueueWork(() -> latest = reply);
        }
    }
}
