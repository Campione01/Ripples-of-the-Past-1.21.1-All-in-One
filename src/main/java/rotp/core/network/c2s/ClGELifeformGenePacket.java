package rotp.core.network.c2s;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;

public record ClGELifeformGenePacket(Action action, UUID geneId) implements CustomPacketPayload {
    private static Type<ClGELifeformGenePacket> type;

    public enum Action { SELECT, FORGET }

    public static class Handler implements PacketsRegister.PacketCodecHandler<ClGELifeformGenePacket> {
        public Handler(ResourceLocation id) { type = new Type<>(id); }
        public static final StreamCodec<RegistryFriendlyByteBuf, ClGELifeformGenePacket> STREAM_CODEC = StreamCodec.ofMember(
                ClGELifeformGenePacket::write, ClGELifeformGenePacket::new);
        @Override public Type<ClGELifeformGenePacket> type() { return type; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, ClGELifeformGenePacket> reader() { return STREAM_CODEC; }
        @Override public void handle(ClGELifeformGenePacket packet, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()) return;
            GoldExperienceLifeformState state = GoldExperienceLifeformState.get(player);
            if (!state.rosterOpen()) return;
            switch (packet.action()) {
                case SELECT -> state.selectGene(packet.geneId());
                case FORGET -> state.forgetGene(packet.geneId());
            }
        }
    }

    public ClGELifeformGenePacket(RegistryFriendlyByteBuf buf) { this(buf.readEnum(Action.class), buf.readUUID()); }
    private void write(RegistryFriendlyByteBuf buf) { buf.writeEnum(action); buf.writeUUID(geneId); }
    @Override public Type<? extends CustomPacketPayload> type() { return type; }
}
