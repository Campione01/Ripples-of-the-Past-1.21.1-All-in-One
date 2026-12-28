package rotp.addons.d4c;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Mock players for the Saint Corpse game tests: in the level, out of the player list, ticked only by doTick. */
final class D4CCorpseTestPlayers {
    private static final java.util.List<ServerPlayer> CREATED = new java.util.ArrayList<>();

    private D4CCorpseTestPlayers() {}

    /** Discards every mock player made since the last call, those a failed assertion skipped too. */
    static void discardCreated() {
        CREATED.forEach(player -> {
            if (!player.isRemoved()) {
                player.discard();
            }
        });
        CREATED.clear();
    }

    static ServerPlayer silent(GameTestHelper helper, String name, Vec3 relative) {
        return silent(helper, new GameProfile(UUID.randomUUID(), name), relative);
    }

    /** The same person once more, as after a login or a respawn; whoever they were before has to be out of the level. */
    static ServerPlayer silent(GameTestHelper helper, GameProfile profile, Vec3 relative) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new SilentListener(server, connection, player, CommonListenerCookie.createInitial(profile, false));
        Vec3 at = helper.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addNewPlayer(player);
        CREATED.add(player);
        player.setGameMode(GameType.SURVIVAL);
        unprotect(player);
        return player;
    }

    // natural regeneration needs 18 food; these tests measure only what effects heal
    static void hungry(ServerPlayer player) {
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().setSaturation(0.0F);
    }

    static void ticks(ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            player.doTick();
        }
    }

    static void unprotect(ServerPlayer player) {
        try {
            // a real player loses this join protection in his connection's tick, which this player does not run
            java.lang.reflect.Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
        }
    }

    private static final class SilentListener extends ServerGamePacketListenerImpl {
        private SilentListener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, PacketSendListener sendListener) {}
    }
}
