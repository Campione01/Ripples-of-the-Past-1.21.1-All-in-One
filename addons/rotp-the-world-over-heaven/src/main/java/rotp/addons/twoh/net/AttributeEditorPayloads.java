package rotp.addons.twoh.net;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits.Bounds;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.SlotView;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

/** One requested editor view, with target data independent of the client's installed attribute registry. */
public final class AttributeEditorPayloads {
    private static final StreamCodec<FriendlyByteBuf, TargetRef> TARGET_REF_CODEC = StreamCodec.composite(
            enumCodec(OverwriteWire.TargetKind.class), TargetRef::kind, INT, TargetRef::row, TargetRef::new);
    private static final StreamCodec<FriendlyByteBuf, Bounds> BOUNDS =
            StreamCodec.composite(NUMBER, Bounds::min, NUMBER, Bounds::max, Bounds::new);
    private static final StreamCodec<FriendlyByteBuf, Current> CURRENT =
            StreamCodec.composite(net.minecraft.network.codec.ByteBufCodecs.DOUBLE, Current::value,
                    BOUNDS, Current::absolute, Current::new);
    private static final StreamCodec<FriendlyByteBuf, AttributeRow> ATTRIBUTE_ROW = StreamCodec.composite(
            ID, AttributeRow::id, BOOL, AttributeRow::toggle, BOOL, AttributeRow::contextual, INT, AttributeRow::sentiment,
            BOUNDS, AttributeRow::percent, nullable(CURRENT), AttributeRow::current, AttributeRow::new);
    private static final StreamCodec<FriendlyByteBuf, SlotView> SLOT =
            StreamCodec.composite(TEXT, SlotView::id, INT, SlotView::count, INT, SlotView::natural, SlotView::new);

    private AttributeEditorPayloads() {}

    public record Current(double value, Bounds absolute) {}
    public record AttributeRow(ResourceLocation id, boolean toggle, boolean contextual, int sentiment,
            Bounds percent, @Nullable Current current) {}

    public record Query(SessionNonce nonce, int requestId, TargetRef target) implements CustomPacketPayload {
        public static final Type<Query> TYPE = new Type<>(id("overwrite_attribute_query"));
        public static final StreamCodec<FriendlyByteBuf, Query> STREAM_CODEC = StreamCodec.composite(
                NONCE, Query::nonce, INT, Query::requestId, TARGET_REF_CODEC, Query::target, Query::new);

        @Override public Type<Query> type() { return TYPE; }
    }

    public record Catalogue(SessionNonce nonce, int requestId, TargetRef target, List<AttributeRow> attributes,
            List<String> slotIds, List<SlotView> slots, int slotMin, int slotMax, boolean adult, boolean baby)
            implements CustomPacketPayload {
        public static final Type<Catalogue> TYPE = new Type<>(id("overwrite_attribute_catalogue"));
        public static final StreamCodec<FriendlyByteBuf, Catalogue> STREAM_CODEC = codec();

        public Catalogue {
            attributes = List.copyOf(attributes);
            slotIds = List.copyOf(slotIds);
            slots = List.copyOf(slots);
        }

        private static StreamCodec<FriendlyByteBuf, Catalogue> codec() {
            var attributesCodec = pagedList(ATTRIBUTE_ROW);
            var idsCodec = pagedList(TEXT);
            var slotsCodec = pagedList(SLOT);
            return StreamCodec.of((buf, value) -> {
                NONCE.encode(buf, value.nonce());
                INT.encode(buf, value.requestId());
                TARGET_REF_CODEC.encode(buf, value.target());
                attributesCodec.encode(buf, value.attributes());
                idsCodec.encode(buf, value.slotIds());
                slotsCodec.encode(buf, value.slots());
                INT.encode(buf, value.slotMin());
                INT.encode(buf, value.slotMax());
                BOOL.encode(buf, value.adult());
                BOOL.encode(buf, value.baby());
            }, buf -> new Catalogue(NONCE.decode(buf), INT.decode(buf), TARGET_REF_CODEC.decode(buf),
                    attributesCodec.decode(buf), idsCodec.decode(buf), slotsCodec.decode(buf), INT.decode(buf),
                    INT.decode(buf), BOOL.decode(buf), BOOL.decode(buf)));
        }

        @Override public Type<Catalogue> type() { return TYPE; }
    }

    public enum ChangeKind { GROWTH, CURIOS_SLOT }

    public record Change(int targetEntityId, ChangeKind kind, String option, int before, int after)
            implements CustomPacketPayload {
        public static final Type<Change> TYPE = new Type<>(id("overwrite_attribute_change"));
        public static final StreamCodec<FriendlyByteBuf, Change> STREAM_CODEC = StreamCodec.composite(
                INT, Change::targetEntityId, enumCodec(ChangeKind.class), Change::kind,
                TEXT, Change::option, INT, Change::before, INT, Change::after, Change::new);

        @Override public Type<Change> type() { return TYPE; }
    }

    public static boolean negotiated(ServerPlayer player, Type<?> type) {
        return player.connection != null && player.connection.getConnection().isConnected() && player.connection.hasChannel(type);
    }

    public static void publish(LivingEntity target, ChangeKind kind, String option, int before, int after) {
        if (before == after || !(target.level() instanceof ServerLevel level)) return;
        var change = new Change(target.getId(), kind, option, before, after);
        for (ServerPlayer viewer : level.players()) {
            if ((viewer == target || viewer.distanceToSqr(target) <= 128 * 128)
                    && negotiated(viewer, Change.TYPE)) {
                PacketDistributor.sendToPlayer(viewer, change);
            }
        }
    }
}
