package rotp.core.network.c2s;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.entity.Humanoids;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.s2c.TrGELifeformPointDetailPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions_network.NetworkUtil;

public record ClGELifeformPointQueryPacket(int requestId, String subtypeId, @Nullable UUID geneId) implements CustomPacketPayload {
    private static Type<ClGELifeformPointQueryPacket> type;

    public static class Handler implements PacketsRegister.PacketCodecHandler<ClGELifeformPointQueryPacket> {
        public Handler(ResourceLocation id) { type = new Type<>(id); }
        public static final StreamCodec<RegistryFriendlyByteBuf, ClGELifeformPointQueryPacket> STREAM_CODEC = StreamCodec.ofMember(
                ClGELifeformPointQueryPacket::write, ClGELifeformPointQueryPacket::new);
        @Override public Type<ClGELifeformPointQueryPacket> type() { return type; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, ClGELifeformPointQueryPacket> reader() { return STREAM_CODEC; }
        @Override public void handle(ClGELifeformPointQueryPacket packet, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()) return;
            var state = GoldExperienceLifeformState.get(player);
            var level = player.serverLevel();
            if (!state.allowPointQuery(packet.requestId(), level.getGameTime())) return;
            if (packet.geneId() != null) {
                var power = StandPower.get(player);
                var gene = state.gene(packet.geneId());
                if (gene == null || !LifeformCopies.enabled(power)) return;
                LifeformCopies.plan(power, gene).ifPresent(plan -> PacketDistributor.sendToPlayer(player,
                        new TrGELifeformPointDetailPacket(player.getId(), packet.requestId(), gene.subtypeId(), gene.id(),
                                LifeformPoints.breakdown(plan.kind(), level), plan.points(), plan.ticks(), plan.humanoid())));
            }
            else {
                state.eligibleMetSubtype(packet.subtypeId(), level).ifPresent(kind -> {
                    var breakdown = LifeformPoints.breakdown(kind, level);
                    PacketDistributor.sendToPlayer(player, new TrGELifeformPointDetailPacket(player.getId(), packet.requestId(),
                            kind.getId().toString(), null, breakdown, breakdown.points(), -1, Humanoids.signal(kind, level).humanoid()));
                });
            }
        }
    }

    public ClGELifeformPointQueryPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readUtf(TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH), NetworkUtil.readOptional(buf, in -> in.readUUID()).orElse(null));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        buf.writeUtf(subtypeId, TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH);
        NetworkUtil.writeOptionally(geneId, buf, (out, id) -> out.writeUUID(id));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return type; }
}
