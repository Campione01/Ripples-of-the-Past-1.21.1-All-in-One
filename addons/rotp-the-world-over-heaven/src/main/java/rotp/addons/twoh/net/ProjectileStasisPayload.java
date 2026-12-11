package rotp.addons.twoh.net;

import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record ProjectileStasisPayload(ResourceLocation dimension, int entityId, UUID entityUuid, boolean frozen)
        implements CustomPacketPayload {
    public static final Type<ProjectileStasisPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("projectile_stasis"));
    public static final StreamCodec<FriendlyByteBuf, ProjectileStasisPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeResourceLocation(payload.dimension());
                buf.writeVarInt(payload.entityId());
                buf.writeUUID(payload.entityUuid());
                buf.writeBoolean(payload.frozen());
            },
            buf -> new ProjectileStasisPayload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(),
                    buf.readBoolean()));

    @Override
    public Type<ProjectileStasisPayload> type() {
        return TYPE;
    }
}
