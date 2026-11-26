package rotp.core.network.c2s;

import java.util.UUID;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Answer;
import rotp.core.network.s2c.TrGELifeformRosterPacket;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The lifeform menu asks the server for its rows, to revert one of them, or to take a permanent one off the panel; the
 * server answers with the rows.
 */
public record ClGELifeformRosterPacket(Action action, UUID lifeformId) implements CustomPacketPayload {
    private static final UUID NONE = new UUID(0L, 0L);
    private static CustomPacketPayload.Type<ClGELifeformRosterPacket> type;

    public enum Action {
        LIST,
        REVERT,
        FORGET
    }

    public static ClGELifeformRosterPacket list() {
        return new ClGELifeformRosterPacket(Action.LIST, NONE);
    }

    public static ClGELifeformRosterPacket revert(UUID lifeformId) {
        return new ClGELifeformRosterPacket(Action.REVERT, lifeformId);
    }

    public static ClGELifeformRosterPacket forget(UUID lifeformId) {
        return new ClGELifeformRosterPacket(Action.FORGET, lifeformId);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<ClGELifeformRosterPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<ClGELifeformRosterPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, ClGELifeformRosterPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, ClGELifeformRosterPacket> STREAM_CODEC = StreamCodec.ofMember(
                ClGELifeformRosterPacket::write,
                ClGELifeformRosterPacket::new);

        @Override
        public void handle(ClGELifeformRosterPacket payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            Answer answer = Answer.NONE;
            Component subject = null;
            if (payload.action != Action.LIST) {
                subject = GoldExperienceLifeformRoster.rows(player).stream()
                        .filter(row -> row.id().equals(payload.lifeformId))
                        .findFirst().map(TrGELifeformRosterPacket::rowName).orElse(null);
                answer = payload.action == Action.REVERT
                        ? GoldExperienceLifeformRoster.revert(player, payload.lifeformId)
                        : GoldExperienceLifeformRoster.forget(player, payload.lifeformId);
            }
            PacketDistributor.sendToPlayer(player, new TrGELifeformRosterPacket(
                    GoldExperienceLifeformRoster.rows(player), answer, subject, LifeformBudgets.of(StandPower.get(player))));
        }
    }

    public ClGELifeformRosterPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readEnum(Action.class), buf.readUUID());
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(action);
        buf.writeUUID(lifeformId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
