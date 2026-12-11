package rotp.addons.tusk.network;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskStopExecutionVoicePayload(UUID playback) implements CustomPacketPayload {
    public static final Type<TuskStopExecutionVoicePayload> TYPE = new Type<>(TuskAddon.id("tusk_stop_execution_voice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskStopExecutionVoicePayload> STREAM_CODEC =
            StreamCodec.ofMember(TuskStopExecutionVoicePayload::encode, TuskStopExecutionVoicePayload::decode);

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(playback);
    }

    private static TuskStopExecutionVoicePayload decode(RegistryFriendlyByteBuf buffer) {
        return new TuskStopExecutionVoicePayload(buffer.readUUID());
    }

    public static void handle(TuskStopExecutionVoicePayload payload, IPayloadContext context) {
        TuskClientHooks.stopExecutionVoice(payload.playback());
    }

    @Override
    public Type<TuskStopExecutionVoicePayload> type() {
        return TYPE;
    }
}
