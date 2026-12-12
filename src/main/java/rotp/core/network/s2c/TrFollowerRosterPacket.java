package rotp.core.network.s2c;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderView;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.subsystems.creature.FollowerMenu;
import rotp.core.subsystems.creature.FollowerRosters;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The server's answer to its player's follower panel (never pushed): his rows ({@code full}: all of them, nearest
 * first; else only those of the followers asked about or changed), and what became of what he asked, if he asked
 * something.
 */
public record TrFollowerRosterPacket(boolean full, List<FollowerRow> rows, @Nullable Component notice, boolean refused,
        @Nullable Aimed aimed, @Nullable Choices choices)
        implements CustomPacketPayload {
    private static CustomPacketPayload.Type<TrFollowerRosterPacket> type;
    private static final int MAX_TARGETS = FollowerRosters.MAX_ROWS;

    public TrFollowerRosterPacket {
        rows = List.copyOf(rows);
        NetworkPayloadValidation.requireOutboundCollectionSize(rows.size(), FollowerRosters.MAX_ROWS, "follower rows");
    }

    public TrFollowerRosterPacket(boolean full, List<FollowerRow> rows, @Nullable Component notice, boolean refused) {
        this(full, rows, notice, refused, null);
    }

    public TrFollowerRosterPacket(boolean full, List<FollowerRow> rows, @Nullable Component notice, boolean refused,
            @Nullable Aimed aimed) {
        this(full, rows, notice, refused, aimed, null);
    }

    public record Aimed(UUID id, int entityId, ResourceLocation type, Component name) {}

    /** Parameters the current selection can use. The captured entity, when accepted, comes first. */
    public record Choices(ResourceLocation order, List<UUID> creatures, List<Aimed> targets, @Nullable OrderParam aimedPlace,
            boolean defaultAvailable) {
        public Choices {
            creatures = List.copyOf(creatures);
            targets = List.copyOf(targets);
            NetworkPayloadValidation.requireOutboundCollectionSize(creatures.size(), CreatureOrders.MAX_CREATURES_PER_ORDER,
                    "follower choice creatures");
            NetworkPayloadValidation.requireOutboundCollectionSize(targets.size(), MAX_TARGETS, "follower order targets");
        }
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrFollowerRosterPacket> {
        @Nullable private static Choices panelChoices;

        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrFollowerRosterPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrFollowerRosterPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrFollowerRosterPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrFollowerRosterPacket::write, TrFollowerRosterPacket::new);

        @Override
        public void handle(TrFollowerRosterPacket payload, IPayloadContext context) {
            if (payload.full || payload.choices != null) {
                panelChoices = payload.choices;
            }
            ClientFollowerRoster.receive(payload.full, payload.rows, payload.notice, payload.refused, payload.aimed);
        }

        @Nullable
        public static Choices panelChoices() {
            return panelChoices;
        }

        public static void clearChoices() {
            panelChoices = null;
        }
    }

    public TrFollowerRosterPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readBoolean(), NetworkUtil.readCollection(buf, TrFollowerRosterPacket::readRow, FollowerRosters.MAX_ROWS),
                ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.decode(buf).orElse(null), buf.readBoolean(),
                NetworkUtil.readOptional(buf, TrFollowerRosterPacket::readAim).orElse(null),
                buf.isReadable() ? readChoices(buf) : null);
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(full);
        NetworkUtil.writeCollection(buf, rows, TrFollowerRosterPacket::writeRow, FollowerRosters.MAX_ROWS);
        ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.encode(buf, Optional.ofNullable(notice));
        buf.writeBoolean(refused);
        NetworkUtil.writeOptionally(aimed, buf, TrFollowerRosterPacket::writeAim);
        if (choices != null) {
            writeChoices(buf, choices);
        }
    }

    private static Choices readChoices(RegistryFriendlyByteBuf buf) {
        ResourceLocation order = buf.readResourceLocation();
        List<UUID> creatures = NetworkUtil.readCollection(buf, in -> in.readUUID(), CreatureOrders.MAX_CREATURES_PER_ORDER);
        List<Aimed> targets = NetworkUtil.readCollection(buf, TrFollowerRosterPacket::readAim, MAX_TARGETS);
        OrderParam aimedPlace = NetworkUtil.readOptional(buf, OrderParam::read).orElse(null);
        if (aimedPlace != null && aimedPlace.position() != null) {
            NetworkPayloadValidation.requireFinite(aimedPlace.position(), "follower aimed destination");
        }
        return new Choices(order, creatures, targets, aimedPlace, buf.readBoolean());
    }

    private static void writeChoices(RegistryFriendlyByteBuf buf, Choices choices) {
        buf.writeResourceLocation(choices.order());
        NetworkUtil.writeCollection(buf, choices.creatures(), (out, id) -> out.writeUUID(id),
                CreatureOrders.MAX_CREATURES_PER_ORDER);
        NetworkUtil.writeCollection(buf, choices.targets(), TrFollowerRosterPacket::writeAim, MAX_TARGETS);
        NetworkUtil.writeOptionally(choices.aimedPlace(), buf, (out, place) -> place.write(out));
        buf.writeBoolean(choices.defaultAvailable());
    }

    private static Aimed readAim(RegistryFriendlyByteBuf buf) {
        return new Aimed(buf.readUUID(), buf.readVarInt(), buf.readResourceLocation(),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf));
    }

    private static void writeAim(RegistryFriendlyByteBuf buf, Aimed aimed) {
        buf.writeUUID(aimed.id());
        buf.writeVarInt(aimed.entityId());
        buf.writeResourceLocation(aimed.type());
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, aimed.name());
    }

    private static void writeRow(RegistryFriendlyByteBuf buf, FollowerRow row) {
        buf.writeUUID(row.id());
        buf.writeVarInt(row.entityId());
        buf.writeResourceLocation(row.type());
        ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.encode(buf, Optional.ofNullable(row.name()));
        NetworkUtil.writeOptionally(row.source(), buf, (out, source) -> out.writeResourceLocation(source));
        buf.writeFloat(row.health());
        buf.writeFloat(row.maxHealth());
        buf.writeResourceLocation(row.dimension());
        buf.writeDouble(row.pos().x);
        buf.writeDouble(row.pos().y);
        buf.writeDouble(row.pos().z);
        buf.writeBoolean(row.loaded());
        buf.writeBoolean(row.follow());
        buf.writeEnum(row.mode());
        NetworkUtil.writeOptionally(row.rules(), buf, TrFollowerRosterPacket::writeRules);
        NetworkUtil.writeCollection(buf, row.orders(), TrFollowerRosterPacket::writeOrder, FollowerRow.MAX_ORDERS);
        NetworkUtil.writeCollection(buf, row.offered(), (out, id) -> out.writeResourceLocation(id), FollowerRow.MAX_OFFERED);
        buf.writeVarInt(row.backpack());
        buf.writeBoolean(row.page());
        buf.writeVarLong(row.age());
        buf.writeVarLong(row.bondLeft());
        buf.writeBoolean(row.permanent());
        NetworkUtil.writeOptionally(row.standId(), buf, (out, id) -> out.writeResourceLocation(id));
        buf.writeVarInt(row.standResolveLevel());
        buf.writeVarInt(row.geneCopyTicksLeft());
        buf.writeVarInt(row.lifeformPoints());
    }

    private static FollowerRow readRow(RegistryFriendlyByteBuf buf) {
        return new FollowerRow(buf.readUUID(), buf.readVarInt(), buf.readResourceLocation(),
                ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.decode(buf).orElse(null),
                NetworkUtil.readOptional(buf, in -> in.readResourceLocation()).orElse(null),
                finite(buf.readFloat()), finite(buf.readFloat()), buf.readResourceLocation(),
                NetworkPayloadValidation.requireFinite(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                        "follower row position"),
                buf.readBoolean(), buf.readBoolean(), buf.readEnum(FollowerMode.class),
                NetworkUtil.readOptional(buf, TrFollowerRosterPacket::readRules).orElse(null),
                NetworkUtil.readCollection(buf, TrFollowerRosterPacket::readOrder, FollowerRow.MAX_ORDERS),
                NetworkUtil.readCollection(buf, in -> in.readResourceLocation(), FollowerRow.MAX_OFFERED),
                Math.max(0, Math.min(FollowerMenu.MAX_SLOTS, buf.readVarInt())), buf.readBoolean(), buf.readVarLong(),
                buf.readVarLong(), buf.readBoolean(), NetworkUtil.readOptional(buf, in -> in.readResourceLocation()).orElse(null),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    private static void writeRules(RegistryFriendlyByteBuf buf, FollowerRules rules) {
        buf.writeBoolean(rules.follow());
        buf.writeBoolean(rules.fight());
        buf.writeBoolean(rules.pickup());
        buf.writeDouble(rules.followNear());
        buf.writeDouble(rules.followFar());
        buf.writeDouble(rules.fightRadius());
        buf.writeDouble(rules.pickupRadius());
    }

    // the record refuses numbers no server sends
    private static FollowerRules readRules(RegistryFriendlyByteBuf buf) {
        return new FollowerRules(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble());
    }

    private static void writeOrder(RegistryFriendlyByteBuf buf, OrderView order) {
        buf.writeResourceLocation(order.id());
        buf.writeEnum(order.group());
        buf.writeUUID(order.issuer());
        buf.writeResourceLocation(order.profile());
        buf.writeVarInt(order.ticksLeft());
        buf.writeVarInt(order.ticksTotal());
        order.param().write(buf);
        buf.writeBoolean(order.birth());
        buf.writeBoolean(order.implicit());
        buf.writeVarLong(order.sequence());
    }

    private static OrderView readOrder(RegistryFriendlyByteBuf buf) {
        return new OrderView(buf.readResourceLocation(), buf.readEnum(OrderGroup.class), buf.readUUID(),
                buf.readResourceLocation(), buf.readVarInt(), buf.readVarInt(), OrderParam.read(buf), buf.readBoolean(),
                buf.readBoolean(), buf.readVarLong());
    }

    private static float finite(float value) {
        return (float) NetworkPayloadValidation.requireFinite(value, "follower row health");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
