package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.VECTOR;
import static rotp.addons.twoh.net.OverwriteWireCodecs.nullable;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The optional world-space direction points from the armored entity toward the attacker. */
public record AuraArmorPayload(int entityId, boolean blocked, float amount, @Nullable Vec3 hitDirection)
        implements CustomPacketPayload {
    public static final Type<AuraArmorPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("aura_armor"));
    public static final StreamCodec<FriendlyByteBuf, AuraArmorPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AuraArmorPayload::entityId,
            ByteBufCodecs.BOOL, AuraArmorPayload::blocked,
            ByteBufCodecs.FLOAT, AuraArmorPayload::amount,
            nullable(VECTOR), AuraArmorPayload::hitDirection,
            AuraArmorPayload::new);

    public AuraArmorPayload(int entityId, boolean blocked, float amount) {
        this(entityId, blocked, amount, null);
    }

    @Override
    public Type<AuraArmorPayload> type() {
        return TYPE;
    }
}
