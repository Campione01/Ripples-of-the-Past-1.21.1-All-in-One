package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

import java.util.Objects;

import static rotp.addons.twoh.net.OverwriteWireCodecs.LONG;
import static rotp.addons.twoh.net.OverwriteWireCodecs.NONCE;

public record OverwriteZoneStopPayload(SessionNonce nonce, long zoneId) implements CustomPacketPayload {
    public static final Type<OverwriteZoneStopPayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("overwrite_zone_stop"));
    public static final StreamCodec<FriendlyByteBuf, OverwriteZoneStopPayload> STREAM_CODEC = StreamCodec.composite(
            NONCE, OverwriteZoneStopPayload::nonce,
            LONG, OverwriteZoneStopPayload::zoneId,
            OverwriteZoneStopPayload::new);

    public OverwriteZoneStopPayload {
        Objects.requireNonNull(nonce);
        if (zoneId <= 0) {
            throw new IllegalArgumentException("Invalid world-rule zone ID");
        }
    }

    @Override
    public Type<OverwriteZoneStopPayload> type() {
        return TYPE;
    }
}
