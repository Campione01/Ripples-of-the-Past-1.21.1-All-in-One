package rotp.addons.twoh.net;

import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The two sides of a single recipient's cross-dimension visual handoff. */
public final class RealmSeamlessPayload {
    private RealmSeamlessPayload() {}

    public record Before(UUID transferId, boolean entering, ResourceLocation dimension, ChunkPos center, Vec3 velocity)
            implements CustomPacketPayload {
        public static final Type<Before> TYPE = new Type<>(TheWorldOverHeavenAddon.id("realm_transfer_before"));
        public static final StreamCodec<FriendlyByteBuf, Before> STREAM_CODEC = StreamCodec.ofMember(
                (packet, buf) -> {
                    buf.writeUUID(packet.transferId);
                    buf.writeBoolean(packet.entering);
                    buf.writeResourceLocation(packet.dimension);
                    buf.writeChunkPos(packet.center);
                    buf.writeDouble(packet.velocity.x);
                    buf.writeDouble(packet.velocity.y);
                    buf.writeDouble(packet.velocity.z);
                },
                buf -> new Before(buf.readUUID(), buf.readBoolean(), buf.readResourceLocation(), buf.readChunkPos(),
                        new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())));

        @Override
        public Type<Before> type() { return TYPE; }
    }

    public record Ready(UUID transferId, ResourceLocation dimension, ChunkPos center, boolean complete)
            implements CustomPacketPayload {
        public static final Type<Ready> TYPE = new Type<>(TheWorldOverHeavenAddon.id("realm_transfer_ready"));
        public static final StreamCodec<FriendlyByteBuf, Ready> STREAM_CODEC = StreamCodec.ofMember(
                (packet, buf) -> {
                    buf.writeUUID(packet.transferId);
                    buf.writeResourceLocation(packet.dimension);
                    buf.writeChunkPos(packet.center);
                    buf.writeBoolean(packet.complete);
                },
                buf -> new Ready(buf.readUUID(), buf.readResourceLocation(), buf.readChunkPos(), buf.readBoolean()));

        @Override
        public Type<Ready> type() { return TYPE; }
    }
}

