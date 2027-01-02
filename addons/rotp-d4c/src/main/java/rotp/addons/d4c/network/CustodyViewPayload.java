package rotp.addons.d4c.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.d4c.D4CSaintCorpse;

/** One writer's current observation. Zero ticks removes exactly this view. No native custody IDs cross the wire. */
public record CustodyViewPayload(UUID recordId, ResourceLocation operationId, int remainingTicks,
        List<BlockPos> springs, List<Part> parts, Vec3 direction, Component linkedUser) implements CustomPacketPayload {
    public record Part(ResourceLocation part, String source, boolean active) {}

    public static final Type<CustodyViewPayload> TYPE = new Type<>(D4CPayloads.id("custody_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CustodyViewPayload> STREAM_CODEC =
            StreamCodec.of(CustodyViewPayload::write, CustodyViewPayload::read);

    public CustodyViewPayload {
        springs = List.copyOf(springs);
        parts = List.copyOf(parts);
    }

    public static CustodyViewPayload clear(UUID recordId, ResourceLocation operationId) {
        return new CustodyViewPayload(recordId, operationId, 0, List.of(), List.of(), Vec3.ZERO, Component.empty());
    }

    private static void write(RegistryFriendlyByteBuf buffer, CustodyViewPayload payload) {
        buffer.writeUUID(payload.recordId);
        buffer.writeResourceLocation(payload.operationId);
        buffer.writeVarInt(payload.remainingTicks);
        buffer.writeVarInt(payload.springs.size());
        for (BlockPos pos : payload.springs) buffer.writeBlockPos(pos);
        buffer.writeVarInt(payload.parts.size());
        for (var part : payload.parts) {
            buffer.writeResourceLocation(part.part);
            buffer.writeUtf(part.source, 512);
            buffer.writeBoolean(part.active);
        }
        buffer.writeVec3(payload.direction);
        ComponentSerialization.STREAM_CODEC.encode(buffer, payload.linkedUser);
    }

    private static int count(RegistryFriendlyByteBuf buffer, int maximum) {
        int size = buffer.readVarInt();
        if (size < 0 || size > maximum) throw new DecoderException("Invalid custody view size");
        return size;
    }

    private static CustodyViewPayload read(RegistryFriendlyByteBuf buffer) {
        var record = buffer.readUUID();
        var operation = buffer.readResourceLocation();
        int remaining = count(buffer, 1200);
        // The two spring parts each have at most 64 genuine instances in the registry.
        int springCount = count(buffer, 128);
        var springs = new ArrayList<BlockPos>(springCount);
        for (int i = 0; i < springCount; i++) springs.add(buffer.readBlockPos());
        int partCount = count(buffer, D4CSaintCorpse.parts().size());
        var parts = new ArrayList<Part>(partCount);
        for (int i = 0; i < partCount; i++) {
            parts.add(new Part(buffer.readResourceLocation(), buffer.readUtf(512), buffer.readBoolean()));
        }
        return new CustodyViewPayload(record, operation, remaining, springs, parts, buffer.readVec3(),
                ComponentSerialization.STREAM_CODEC.decode(buffer));
    }

    @Override
    public Type<CustodyViewPayload> type() {
        return TYPE;
    }
}
