package rotp.addons.sugarmountain;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Level-local actors like D4C's GameTest players, with no external connection or player-list entry. */
final class SpringPlayers {
    private SpringPlayers() {}

    static ServerPlayer create(GameTestHelper helper, String name, Vec3 relative) {
        return create(helper, name, relative, packet -> {});
    }

    /** Somebody who has been in the world long enough to be hurt. */
    static ServerPlayer create(GameTestHelper helper, String name, Vec3 relative, java.util.function.Consumer<Packet<?>> sent) {
        ServerPlayer player = arriving(helper, name, relative, sent);
        settle(player);
        return player;
    }

    static void settle(ServerPlayer player) {
        while (Assimilation.mustWait(player)) {
            player.tickCount++;
            player.tick();
        }
    }

    static ServerPlayer arriving(GameTestHelper helper, String name, Vec3 relative, java.util.function.Consumer<Packet<?>> sent) {
        var level = helper.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(level.getServer(), connection, player, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) { sent.accept(packet); }
            @Override public void send(Packet<?> packet, PacketSendListener listener) { sent.accept(packet); }
        };
        player.moveTo(helper.absoluteVec(relative), 0, 0);
        level.addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }
}
