package rotp.addons.scarymonsters.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

/**
 * A channel on its user's screen, shared by Make Dinosaur and the tool skill (DESIGN-tool-dinosaur 10.4): at its start
 * its length, at its end {@link #ENDED}. The client fills the bar by itself, so nothing is sent while it runs.
 */
public record ChannelPayload(int totalTicks) implements CustomPacketPayload {
    public static final Type<ChannelPayload> TYPE = new Type<>(ScaryMonstersAddon.id("channel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChannelPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ChannelPayload::totalTicks,
            ChannelPayload::new);
    public static final ChannelPayload ENDED = new ChannelPayload(0);

    private static volatile ChannelPayload latest = ENDED;
    private static volatile long startedAt;

    public static void send(ServerPlayer player, ChannelPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void handle(ChannelPayload payload, IPayloadContext context) {
        latest = payload;
        startedAt = context.player().level().getGameTime();
    }

    /** Forgets the client's channel, as on leaving a server. */
    public static void clear() {
        latest = ENDED;
    }

    /** The client's channel now (total 0: none). */
    public static ChannelPayload latest() {
        return latest;
    }

    /** The game tick the client's channel began. */
    public static long startedAt() {
        return startedAt;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
