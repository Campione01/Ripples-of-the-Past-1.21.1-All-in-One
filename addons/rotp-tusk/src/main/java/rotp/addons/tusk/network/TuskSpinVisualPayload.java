package rotp.addons.tusk.network;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskSpinVisualPayload(UUID victim, long startedAt) implements CustomPacketPayload {
    public static final Type<TuskSpinVisualPayload> TYPE = new Type<>(TuskAddon.id("tusk_spin_visual"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskSpinVisualPayload> STREAM_CODEC =
            StreamCodec.ofMember(TuskSpinVisualPayload::encode, TuskSpinVisualPayload::decode);

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(victim);
        buffer.writeLong(startedAt);
    }

    private static TuskSpinVisualPayload decode(RegistryFriendlyByteBuf buffer) {
        return new TuskSpinVisualPayload(buffer.readUUID(), buffer.readLong());
    }

    public static void handle(TuskSpinVisualPayload payload, IPayloadContext context) {
        TuskClientHooks.spinVisual(payload.victim(), payload.startedAt());
    }

    @Override
    public Type<TuskSpinVisualPayload> type() {
        return TYPE;
    }
}
