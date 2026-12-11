package rotp.addons.tusk.network;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskExecutionVoicePayload(UUID playback, int entityId, UUID speaker, ResourceLocation sound,
        SoundSource source, Vec3 position, int elapsed, int duration, float volume, float pitch)
        implements CustomPacketPayload {
    public static final Type<TuskExecutionVoicePayload> TYPE = new Type<>(TuskAddon.id("tusk_execution_voice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskExecutionVoicePayload> STREAM_CODEC =
            StreamCodec.ofMember(TuskExecutionVoicePayload::encode, TuskExecutionVoicePayload::decode);

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(playback);
        buffer.writeVarInt(entityId);
        buffer.writeUUID(speaker);
        buffer.writeResourceLocation(sound);
        buffer.writeEnum(source);
        buffer.writeVec3(position);
        buffer.writeVarInt(elapsed);
        buffer.writeVarInt(duration);
        buffer.writeFloat(volume);
        buffer.writeFloat(pitch);
    }

    private static TuskExecutionVoicePayload decode(RegistryFriendlyByteBuf buffer) {
        return new TuskExecutionVoicePayload(buffer.readUUID(), buffer.readVarInt(), buffer.readUUID(),
                buffer.readResourceLocation(), buffer.readEnum(SoundSource.class), buffer.readVec3(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat(), buffer.readFloat());
    }

    public static void handle(TuskExecutionVoicePayload payload, IPayloadContext context) {
        TuskClientHooks.executionVoice(payload);
    }

    @Override
    public Type<TuskExecutionVoicePayload> type() {
        return TYPE;
    }
}
