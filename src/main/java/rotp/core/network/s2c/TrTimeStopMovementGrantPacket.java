package rotp.core.network.s2c;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions_network.NetworkUtil;

public record TrTimeStopMovementGrantPacket(int entityId, ResourceLocation dimension, @Nullable List<Long> segments)
        implements CustomPacketPayload {
    private static Type<TrTimeStopMovementGrantPacket> type;

    public TrTimeStopMovementGrantPacket {
        if (segments != null) {
            segments = List.copyOf(segments);
        }
    }

    private TrTimeStopMovementGrantPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readResourceLocation(), buf.readBoolean()
                ? NetworkUtil.readCollection(buf, RegistryFriendlyByteBuf::readVarLong) : null);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeResourceLocation(dimension);
        buf.writeBoolean(segments != null);
        if (segments != null) {
            NetworkUtil.writeCollection(buf, segments, RegistryFriendlyByteBuf::writeVarLong);
        }
    }

    @Override
    public Type<TrTimeStopMovementGrantPacket> type() {
        return type;
    }

    public static final class Handler implements PacketsRegister.PacketCodecHandler<TrTimeStopMovementGrantPacket> {
        public Handler(ResourceLocation id) {
            type = new Type<>(id);
        }

        @Override
        public Type<TrTimeStopMovementGrantPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, TrTimeStopMovementGrantPacket> reader() {
            return StreamCodec.ofMember(TrTimeStopMovementGrantPacket::write, TrTimeStopMovementGrantPacket::new);
        }

        @Override
        public void handle(TrTimeStopMovementGrantPacket payload, IPayloadContext context) {
            Level level = context.player().level();
            if (level.isClientSide() && payload.dimension.equals(level.dimension().location())) {
                TimeStopState.putClientMovementGrant(level, payload.entityId, payload.segments);
            }
        }
    }
}
