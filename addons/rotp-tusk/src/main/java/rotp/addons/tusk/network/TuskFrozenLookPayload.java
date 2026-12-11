package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.powersystem.standpower.StandUtil;

public record TuskFrozenLookPayload(float yaw, float pitch) implements CustomPacketPayload {
    public static final Type<TuskFrozenLookPayload> TYPE = new Type<>(TuskAddon.id("tusk_frozen_look"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskFrozenLookPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.FLOAT, TuskFrozenLookPayload::yaw,
                    ByteBufCodecs.FLOAT, TuskFrozenLookPayload::pitch, TuskFrozenLookPayload::new);

    public static void handle(TuskFrozenLookPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !Float.isFinite(payload.yaw()) || !Float.isFinite(payload.pitch())
                || !TuskTimeStop.powered(player) || !TuskTimeStop.frozen(player)) {
            return;
        }
        if (StandUtil.getSummonedStand(player) instanceof TuskEntity stand && stand.isManuallyControlled()) {
            return;
        }
        float yaw = player.getYRot();
        float delta = Mth.clamp(Mth.wrapDegrees(payload.yaw() - yaw), -90.0F, 90.0F);
        player.setYRot(yaw + delta);
        player.setXRot(Mth.clamp(payload.pitch(), -90.0F, 90.0F));
        player.setYHeadRot(player.getYRot());
    }

    @Override
    public Type<TuskFrozenLookPayload> type() {
        return TYPE;
    }
}
