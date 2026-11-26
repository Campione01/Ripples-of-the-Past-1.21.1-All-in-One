package rotp.core.network.s2c;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.client.ClientProxy;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.util.functions_network.NetworkUtil;

public record TrGELifeformPointDetailPacket(int entityId, int requestId, String subtypeId, @Nullable UUID geneId,
        LifeformPoints.Breakdown breakdown, int effectivePoints, int timeLimitTicks, boolean humanoid)
        implements CustomPacketPayload {
    private static Type<TrGELifeformPointDetailPacket> type;

    public TrGELifeformPointDetailPacket {
        NetworkPayloadValidation.requireUtfLength(subtypeId, TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH, "lifeform subtype");
        if (effectivePoints < 1 || effectivePoints > LifeformTier.MAX_POINT_CAP || timeLimitTicks < -1
                || timeLimitTicks > GECreatedLifeformEffect.MAX_COPY_TICKS) throw new IllegalArgumentException("Invalid lifeform point detail");
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrGELifeformPointDetailPacket> {
        public Handler(ResourceLocation id) { type = new Type<>(id); }
        public static final StreamCodec<RegistryFriendlyByteBuf, TrGELifeformPointDetailPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrGELifeformPointDetailPacket::write, TrGELifeformPointDetailPacket::new);
        @Override public Type<TrGELifeformPointDetailPacket> type() { return type; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, TrGELifeformPointDetailPacket> reader() { return STREAM_CODEC; }
        @Override public void handle(TrGELifeformPointDetailPacket packet, IPayloadContext context) {
            if (ClientProxy.getEntityById(packet.entityId()) instanceof LivingEntity living) {
                GoldExperienceLifeformState.get(living).applyPointDetail(packet);
            }
        }
    }

    public TrGELifeformPointDetailPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readVarInt(), buf.readUtf(TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH),
                NetworkUtil.readOptional(buf, in -> in.readUUID()).orElse(null), readBreakdown(buf),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeVarInt(requestId);
        buf.writeUtf(subtypeId, TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH);
        NetworkUtil.writeOptionally(geneId, buf, (out, id) -> out.writeUUID(id));
        buf.writeDouble(breakdown.width());
        buf.writeDouble(breakdown.height());
        buf.writeDouble(breakdown.health());
        buf.writeDouble(breakdown.attack());
        buf.writeDouble(breakdown.armor());
        buf.writeVarInt(breakdown.traits());
        buf.writeDouble(breakdown.score());
        buf.writeVarInt(breakdown.points());
        buf.writeBoolean(breakdown.overridden());
        buf.writeVarInt(effectivePoints);
        buf.writeVarInt(timeLimitTicks);
        buf.writeBoolean(humanoid);
    }

    private static LifeformPoints.Breakdown readBreakdown(RegistryFriendlyByteBuf buf) {
        double width = dimension(buf, "width");
        double height = dimension(buf, "height");
        double health = dimension(buf, "health");
        double attack = dimension(buf, "attack");
        double armor = dimension(buf, "armor");
        int traits = buf.readVarInt();
        double score = dimension(buf, "score");
        int points = buf.readVarInt();
        if (traits < 0 || traits > 7 || points < 1 || points > LifeformPoints.MAX_POINTS) {
            throw new IllegalArgumentException("Invalid lifeform point components");
        }
        return new LifeformPoints.Breakdown(width, height, health, attack, armor, traits, score, points, buf.readBoolean());
    }

    private static double dimension(RegistryFriendlyByteBuf buf, String name) {
        double value = NetworkPayloadValidation.requireFinite(buf.readDouble(), "lifeform " + name);
        if (value < 0) throw new IllegalArgumentException("Negative lifeform " + name);
        return value;
    }

    @Override public Type<? extends CustomPacketPayload> type() { return type; }
}
