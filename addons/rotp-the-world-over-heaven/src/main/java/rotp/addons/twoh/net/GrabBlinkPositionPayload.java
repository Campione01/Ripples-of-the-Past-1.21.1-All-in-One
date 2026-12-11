package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.compat.v1_21_4.missingmethods._Vec3;
import rotp.core.network.s2c.TrDirectEntityPosPacket;

public record GrabBlinkPositionPayload(int entityId, Vec3 position) implements CustomPacketPayload {
    public static final Type<GrabBlinkPositionPayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("grab_blink_position"));
    public static final StreamCodec<FriendlyByteBuf, GrabBlinkPositionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrabBlinkPositionPayload::entityId,
            _Vec3.STREAM_CODEC, GrabBlinkPositionPayload::position,
            GrabBlinkPositionPayload::new);

    public void apply(LivingEntity entity) {
        if (entity.getId() == entityId) {
            TrDirectEntityPosPacket.applyPos(entity, position);
            entity.lerpTo(position.x, position.y, position.z, entity.getYRot(), entity.getXRot(), 0);
        }
    }

    @Override
    public Type<GrabBlinkPositionPayload> type() {
        return TYPE;
    }
}