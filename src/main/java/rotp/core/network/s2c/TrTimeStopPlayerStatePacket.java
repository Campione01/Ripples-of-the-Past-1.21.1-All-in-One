package rotp.core.network.s2c;

import rotp.core.PacketsRegister;
import rotp.core.client.ClientTimeStopHandler;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TrTimeStopPlayerStatePacket(boolean canSee, boolean canMove, boolean frozenView,
        boolean canMoveWithoutTargetRelease, ResourceKey<Level> dimension) implements CustomPacketPayload {
    private static final StreamCodec<ByteBuf, ResourceKey<Level>> DIMENSION_CODEC =
            ResourceKey.streamCodec(Registries.DIMENSION);
    private static CustomPacketPayload.Type<TrTimeStopPlayerStatePacket> type;

    public TrTimeStopPlayerStatePacket {
        canMove = canSee && canMove;
        canMoveWithoutTargetRelease = canMove && canMoveWithoutTargetRelease;
    }

    public TrTimeStopPlayerStatePacket(boolean canSee, boolean canMove, boolean frozenView, ResourceKey<Level> dimension) {
        this(canSee, canMove, frozenView, canMove, dimension);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrTimeStopPlayerStatePacket> {

        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrTimeStopPlayerStatePacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrTimeStopPlayerStatePacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrTimeStopPlayerStatePacket> STREAM_CODEC = StreamCodec.ofMember(
                TrTimeStopPlayerStatePacket::write, TrTimeStopPlayerStatePacket::new);

        @Override
        public void handle(TrTimeStopPlayerStatePacket payload, IPayloadContext context) {
            if (context.player().level().dimension().equals(payload.dimension())) {
                ClientTimeStopHandler.setTimeStopClientState(payload.canSee(), payload.canMove(), payload.frozenView(),
                        payload.canMoveWithoutTargetRelease());
            }
        }
    }

    public TrTimeStopPlayerStatePacket(RegistryFriendlyByteBuf buf) {
        this(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), DIMENSION_CODEC.decode(buf));
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(canSee);
        buf.writeBoolean(canMove);
        buf.writeBoolean(frozenView);
        buf.writeBoolean(canMoveWithoutTargetRelease);
        DIMENSION_CODEC.encode(buf, dimension);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
