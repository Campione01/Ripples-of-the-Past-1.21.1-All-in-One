package rotp.addons.killerqueen.network;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A player host's own HUD (DESIGN 4.6): lodged or not, the gaze and stay progress (0-1), and once, at the lodge, the
 * user's name for the identity title.
 */
public record BtdHostHudPayload(boolean lodged, float gaze, float stay, @Nullable String identityName)
        implements CustomPacketPayload {
    public static final Type<BtdHostHudPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_host_hud"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdHostHudPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL, BtdHostHudPayload::lodged,
                    ByteBufCodecs.FLOAT, BtdHostHudPayload::gaze,
                    ByteBufCodecs.FLOAT, BtdHostHudPayload::stay,
                    ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(64)), BtdHostHudPayload::identity,
                    (lodged, gaze, stay, identity) -> new BtdHostHudPayload(
                            lodged, gaze, stay, identity.orElse(null)));

    private Optional<String> identity() {
        return Optional.ofNullable(identityName);
    }

    public static void handle(BtdHostHudPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().hostHud(
                payload.lodged(), payload.gaze(), payload.stay(), payload.identityName());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
