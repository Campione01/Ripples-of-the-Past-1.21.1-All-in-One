package rotp.core.network.c2s;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.OrderParam;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.subsystems.creature.FollowerPanelRequests;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * What its player's follower panel asks of the server (FollowerPanelRequests): his rows (LIST), some followers' rows
 * (ROWS), a follower's own panel (OPEN), settings (SETTINGS: follow and/or mode), an order (ORDER) or its cancel
 * (CANCEL, every order he gave with none named) for the followers named, or takes a permanent row off his panel
 * (FORGET). The server checks all of it as for any other
 * way of asking and answers with TrFollowerRosterPacket.
 */
public record ClFollowerPanelPacket(Action action, List<UUID> creatures, @Nullable Boolean follow,
        @Nullable FollowerMode mode, @Nullable ResourceLocation order, OrderParam param, int aimedEntityId,
        @Nullable BlockHitResult aimedBlock)
        implements CustomPacketPayload {
    public static final int NO_AIM = 0;
    private static CustomPacketPayload.Type<ClFollowerPanelPacket> type;

    public enum Action {
        LIST, ROWS, OPEN, SETTINGS, ORDER, CANCEL, FORGET, PICK_ORDER, CLEAR_SQUAD
    }

    public ClFollowerPanelPacket {
        creatures = List.copyOf(creatures);
        NetworkPayloadValidation.requireOutboundCollectionSize(creatures.size(), CreatureOrders.MAX_CREATURES_PER_ORDER,
                "follower panel creatures");
    }

    public ClFollowerPanelPacket(Action action, List<UUID> creatures, @Nullable Boolean follow,
            @Nullable FollowerMode mode, @Nullable ResourceLocation order, OrderParam param, int aimedEntityId) {
        this(action, creatures, follow, mode, order, param, aimedEntityId, null);
    }

    public ClFollowerPanelPacket(Action action, List<UUID> creatures, @Nullable Boolean follow,
            @Nullable FollowerMode mode, @Nullable ResourceLocation order, OrderParam param) {
        this(action, creatures, follow, mode, order, param, NO_AIM);
    }

    public static ClFollowerPanelPacket list() {
        return list(NO_AIM);
    }

    public static ClFollowerPanelPacket list(int aimedEntityId) {
        return new ClFollowerPanelPacket(Action.LIST, List.of(), null, null, null, OrderParam.NONE, aimedEntityId);
    }

    public static ClFollowerPanelPacket rows(List<UUID> creatures) {
        return new ClFollowerPanelPacket(Action.ROWS, creatures, null, null, null, OrderParam.NONE);
    }

    /** Refresh rows and the choices of the current order in one request. */
    public static ClFollowerPanelPacket browse(boolean full, List<UUID> creatures, @Nullable ResourceLocation order,
            int aimedEntityId, @Nullable BlockHitResult aimedBlock) {
        return new ClFollowerPanelPacket(full ? Action.LIST : Action.ROWS, creatures, null, null, order, OrderParam.NONE,
                aimedEntityId, aimedBlock);
    }

    public static ClFollowerPanelPacket open(UUID creature) {
        return new ClFollowerPanelPacket(Action.OPEN, List.of(creature), null, null, null, OrderParam.NONE);
    }

    public static ClFollowerPanelPacket settings(List<UUID> creatures, @Nullable Boolean follow, @Nullable FollowerMode mode) {
        return new ClFollowerPanelPacket(Action.SETTINGS, creatures, follow, mode, null, OrderParam.NONE);
    }

    public static ClFollowerPanelPacket order(List<UUID> creatures, ResourceLocation order, OrderParam param) {
        return new ClFollowerPanelPacket(Action.ORDER, creatures, null, null, order, param);
    }

    /** Give a choice from the panel. NONE means Here for a position order, or its existing default otherwise. */
    public static ClFollowerPanelPacket pickOrder(List<UUID> creatures, ResourceLocation order, OrderParam param,
            @Nullable BlockHitResult aimedBlock) {
        return new ClFollowerPanelPacket(Action.PICK_ORDER, creatures, null, null, order, param, NO_AIM, aimedBlock);
    }

    public static ClFollowerPanelPacket clearSquad() {
        return new ClFollowerPanelPacket(Action.CLEAR_SQUAD, List.of(), null, null, null, OrderParam.NONE);
    }

    public static ClFollowerPanelPacket cancel(List<UUID> creatures, @Nullable ResourceLocation order) {
        return new ClFollowerPanelPacket(Action.CANCEL, creatures, null, null, order, OrderParam.NONE);
    }

    public static ClFollowerPanelPacket forget(UUID creature) {
        return new ClFollowerPanelPacket(Action.FORGET, List.of(creature), null, null, null, OrderParam.NONE);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<ClFollowerPanelPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<ClFollowerPanelPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, ClFollowerPanelPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, ClFollowerPanelPacket> STREAM_CODEC = StreamCodec.ofMember(
                ClFollowerPanelPacket::write, ClFollowerPanelPacket::new);

        @Override
        public void handle(ClFollowerPanelPacket payload, IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player) {
                payload.handle(player);
            }
        }
    }

    /** The server's side, for the player who sent it. */
    public void handle(ServerPlayer player) {
        switch (action) {
            case LIST, ROWS -> FollowerPanelRequests.browse(player, action == Action.LIST, creatures, order, aimedEntityId,
                    aimedBlock);
            case OPEN -> FollowerPanelRequests.open(player, creatures);
            case SETTINGS -> FollowerPanelRequests.settings(player, creatures, follow, mode);
            case ORDER, PICK_ORDER -> {
                CreatureOrderType orderType = order != null ? CreatureOrders.type(order) : null;
                if (orderType == null) {
                    FollowerPanelRequests.refuse(player, CreatureOrders.REFUSED_BAD_PARAM);
                }
                else if (action == Action.ORDER) {
                    FollowerPanelRequests.order(player, creatures, orderType, param);
                }
                else {
                    FollowerPanelRequests.pickOrder(player, creatures, orderType, param, aimedBlock);
                }
            }
            case CANCEL -> FollowerPanelRequests.cancel(player, creatures, order);
            case FORGET -> FollowerPanelRequests.forget(player, creatures);
            case CLEAR_SQUAD -> FollowerPanelRequests.clearSquad(player);
        }
    }

    public ClFollowerPanelPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readEnum(Action.class),
                NetworkUtil.readCollection(buf, in -> in.readUUID(), CreatureOrders.MAX_CREATURES_PER_ORDER),
                NetworkUtil.readOptional(buf, in -> in.readBoolean()).orElse(null),
                NetworkUtil.readOptional(buf, in -> in.readEnum(FollowerMode.class)).orElse(null),
                NetworkUtil.readOptional(buf, in -> in.readResourceLocation()).orElse(null), readParam(buf),
                buf.readVarInt(), readAimedBlock(buf));
    }

    @Nullable
    private static BlockHitResult readAimedBlock(RegistryFriendlyByteBuf buf) {
        if (!buf.isReadable()) {
            return null;
        }
        BlockHitResult hit = buf.readBlockHitResult();
        NetworkPayloadValidation.requireFinite(hit.getLocation(), "follower panel aimed block");
        return hit;
    }

    private static OrderParam readParam(RegistryFriendlyByteBuf buf) {
        OrderParam param = OrderParam.read(buf);
        if (param.position() != null) {
            NetworkPayloadValidation.requireFinite(param.position(), "follower panel order position");
        }
        return param;
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(action);
        NetworkUtil.writeCollection(buf, creatures, (out, id) -> out.writeUUID(id), CreatureOrders.MAX_CREATURES_PER_ORDER);
        NetworkUtil.writeOptionally(follow, buf, (out, value) -> out.writeBoolean(value));
        NetworkUtil.writeOptionally(mode, buf, (out, value) -> out.writeEnum(value));
        NetworkUtil.writeOptionally(order, buf, (out, value) -> out.writeResourceLocation(value));
        param.write(buf);
        buf.writeVarInt(aimedEntityId);
        if (aimedBlock != null) {
            buf.writeBlockHitResult(aimedBlock);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
