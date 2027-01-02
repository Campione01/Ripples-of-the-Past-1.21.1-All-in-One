package rotp.addons.oasis.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;

/**
 * To a wearer whose eardrums have burst, and to everybody who sees him.
 *
 * @param at where he was in the ground
 */
public record EarsBurstPayload(int wearerId, Vec3 at) implements CustomPacketPayload {
    public static final Type<EarsBurstPayload> TYPE = new Type<>(OasisAddon.id("ears_burst"));
    public static final StreamCodec<FriendlyByteBuf, EarsBurstPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                ByteBufCodecs.VAR_INT.encode(buffer, payload.wearerId);
                buffer.writeVec3(payload.at);
            }, buffer -> new EarsBurstPayload(ByteBufCodecs.VAR_INT.decode(buffer), buffer.readVec3()));

    @Override
    public Type<EarsBurstPayload> type() {
        return TYPE;
    }
}
