package rotp.addons.lonesomeme.arm;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.lonesomeme.LonesomeMeAddon;

/** Donor ArmInputPacket: held attack/use keys only, plus the arm they were pressed for. */
public record ArmInputPayload(UUID arm, boolean attackHeld, boolean useHeld) implements CustomPacketPayload {
    public static final Type<ArmInputPayload> TYPE = new Type<>(LonesomeMeAddon.id("arm_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArmInputPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ArmInputPayload::arm,
            ByteBufCodecs.BOOL, ArmInputPayload::attackHeld,
            ByteBufCodecs.BOOL, ArmInputPayload::useHeld,
            ArmInputPayload::new);

    public static void handle(ArmInputPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sender) {
                RopeArmEntity.acceptInput(sender, payload.arm(), payload.attackHeld(), payload.useHeld());
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
