package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskRecallVisualPayload(int entityId, int holeId, int entryId, long started,
        Vec3 source, Vec3 entry, Vec3 landing, boolean selfWarp) implements CustomPacketPayload {
    public static final Type<TuskRecallVisualPayload> TYPE = new Type<>(TuskAddon.id("tusk_recall_visual"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskRecallVisualPayload> STREAM_CODEC =
            StreamCodec.ofMember(TuskRecallVisualPayload::encode, TuskRecallVisualPayload::decode);

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(entityId);
        buffer.writeVarInt(holeId);
        buffer.writeVarInt(entryId);
        buffer.writeLong(started);
        buffer.writeVec3(source);
        buffer.writeVec3(entry);
        buffer.writeVec3(landing);
        buffer.writeBoolean(selfWarp);
    }

    private static TuskRecallVisualPayload decode(RegistryFriendlyByteBuf buffer) {
        return new TuskRecallVisualPayload(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readLong(), buffer.readVec3(), buffer.readVec3(), buffer.readVec3(), buffer.readBoolean());
    }

    public static void handle(TuskRecallVisualPayload payload, IPayloadContext context) {
        TuskClientHooks.recallVisual(payload);
    }

    @Override
    public Type<TuskRecallVisualPayload> type() {
        return TYPE;
    }
}
