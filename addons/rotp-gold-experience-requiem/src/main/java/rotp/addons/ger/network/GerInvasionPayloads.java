package rotp.addons.ger.network;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerInvasionClientState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class GerInvasionPayloads {
    private GerInvasionPayloads() {}

    public static void register(
            RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(
                OverlayPayload.TYPE,
                OverlayPayload.STREAM_CODEC,
                OverlayPayload::handle);
    }

    /** Whether the receiving player is shown Requiem's cosmos in place of the time he is in. */
    public record OverlayPayload(boolean on)
            implements CustomPacketPayload {
        public static final Type<OverlayPayload> TYPE =
                new Type<>(GoldExperienceRequiemAddon.id(
                        "invasion_overlay"));
        public static final StreamCodec<
                RegistryFriendlyByteBuf,
                OverlayPayload> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public OverlayPayload decode(
                            RegistryFriendlyByteBuf buffer) {
                        return new OverlayPayload(
                                buffer.readBoolean());
                    }

                    @Override
                    public void encode(
                            RegistryFriendlyByteBuf buffer,
                            OverlayPayload payload) {
                        buffer.writeBoolean(payload.on());
                    }
                };

        private static void handle(
                OverlayPayload payload,
                IPayloadContext context) {
            GerInvasionClientState.set(payload.on());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
