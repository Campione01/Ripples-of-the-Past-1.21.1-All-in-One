package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.entity.BubbleBombSettings;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The server's bubble settings that its clients read (KQ-BUBBLE-03): sent at login and whenever its config reloads. */
public record BubbleSettingsPayload(boolean visibleToOthers, double revealParticleRadius)
        implements CustomPacketPayload {
    public static final Type<BubbleSettingsPayload> TYPE = new Type<>(KillerQueenAddon.id("bubble_settings"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BubbleSettingsPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL, BubbleSettingsPayload::visibleToOthers,
                    ByteBufCodecs.DOUBLE, BubbleSettingsPayload::revealParticleRadius,
                    BubbleSettingsPayload::new);

    public static void handle(BubbleSettingsPayload payload, IPayloadContext context) {
        BubbleBombSettings.receive(payload);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
