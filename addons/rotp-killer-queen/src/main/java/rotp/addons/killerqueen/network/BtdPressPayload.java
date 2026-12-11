package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Method 2's 24-tick hold (DESIGN 4.1): the aura and sparks on the user and his Stand; {@code ticks} 0 stops it. */
public record BtdPressPayload(int standId, int userId, int ticks) implements CustomPacketPayload {
    public static final Type<BtdPressPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_press"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdPressPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, BtdPressPayload::standId,
                    ByteBufCodecs.VAR_INT, BtdPressPayload::userId,
                    ByteBufCodecs.VAR_INT, BtdPressPayload::ticks,
                    BtdPressPayload::new);

    public static void handle(BtdPressPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().press(payload.standId(), payload.userId(), payload.ticks());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
