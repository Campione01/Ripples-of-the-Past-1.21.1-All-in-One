package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohGrabBlinkSync;
import rotp.core.compat.v1_21_4.missingmethods._Vec3;

public record GrabInPlacePayload(int targetId, int carrierId, Vec3 fixedPosition, boolean anchored)
        implements CustomPacketPayload {
    public static final Type<GrabInPlacePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("grab_in_place"));
    public static final StreamCodec<FriendlyByteBuf, GrabInPlacePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrabInPlacePayload::targetId,
            ByteBufCodecs.VAR_INT, GrabInPlacePayload::carrierId,
            _Vec3.STREAM_CODEC, GrabInPlacePayload::fixedPosition,
            ByteBufCodecs.BOOL, GrabInPlacePayload::anchored,
            GrabInPlacePayload::new);

    public void apply(LivingEntity target) {
        if (target.getId() == targetId) {
            TwohGrabBlinkSync.update(target, carrierId, fixedPosition, anchored);
        }
    }

    @Override
    public Type<GrabInPlacePayload> type() {
        return TYPE;
    }
}