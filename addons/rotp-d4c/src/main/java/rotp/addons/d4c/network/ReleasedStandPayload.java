package rotp.addons.d4c.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.core.powersystem.standpower.StandInstance;

/** The skin that colours the Stand's name is known only on the receiving client. */
public record ReleasedStandPayload(StandInstance.NetworkData stand) implements CustomPacketPayload {
    public static final Type<ReleasedStandPayload> TYPE = new Type<>(D4CPayloads.id("released_stand"));
    public static final StreamCodec<FriendlyByteBuf, ReleasedStandPayload> STREAM_CODEC =
            StandInstance.NetworkData.NETWORK_CODEC.map(ReleasedStandPayload::new, ReleasedStandPayload::stand);

    public Component message(boolean clientSide) {
        return Component.translatable("message.rotp_d4c.corpse.sealed_gone", stand.get().getStandName(clientSide));
    }

    @Override
    public Type<ReleasedStandPayload> type() {
        return TYPE;
    }
}
