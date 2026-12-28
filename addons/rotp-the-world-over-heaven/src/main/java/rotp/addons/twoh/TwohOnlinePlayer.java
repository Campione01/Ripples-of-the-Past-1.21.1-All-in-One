package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.powersystem.standpower.StandPower;

/** A GameTest's own player, logged in through the player list; he can die, respawn, leave and come back. */
public final class TwohOnlinePlayer implements GameTestListener {
    private final PlayerList players;
    private final GameProfile profile;
    private EmbeddedChannel channel;

    public TwohOnlinePlayer(GameTestHelper helper, BlockPos local) {
        var level = helper.getLevel();
        players = level.getServer().getPlayerList();
        UUID identity = UUID.randomUUID();
        profile = new GameProfile(identity, "form" + identity.toString().substring(0, 8));
        helper.testInfo.addListener(this);
        var player = login();
        TwohTestIsolation.of(helper).guard(player);
        player.setGameMode(GameType.SURVIVAL);
        helper.setBlock(local.below(), Blocks.STONE);
        player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(local)));
        player.setRespawnPosition(level.dimension(), helper.absolutePos(local), 0, true, false);
    }

    /** His first login, or his return with what the world saved of him. */
    public ServerPlayer login() {
        var server = players.getServer();
        var info = ClientInformation.createDefault();
        var player = new ServerPlayer(server, server.overworld(), profile, info);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(transport);
        NetworkRegistry.configureMockConnection(transport);
        players.placeNewPlayer(transport, player, new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
        return player;
    }

    public ServerPlayer player() {
        return players.getPlayer(profile.getId());
    }

    public UUID id() {
        return profile.getId();
    }

    /** The server ticks a player through his connection, and this one is not in its list. */
    public void tick() {
        player().doTick();
    }

    public void logout() {
        players.remove(player());
        channel.finishAndReleaseAll();
        channel = null;
    }

    public List<Optional<UUID>> drainCarrierUpdates() {
        return drain(ConversionCarrierPayload.class).stream().map(ConversionCarrierPayload::holder).toList();
    }

    /** What the server sent him of this kind since the last look. */
    public <T extends CustomPacketPayload> List<T> drain(Class<T> kind) {
        // a server tick holds back what it sends until its end
        channel.flushOutbound();
        List<T> sent = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null;) {
            if (message instanceof ClientboundCustomPayloadPacket custom && kind.isInstance(custom.payload())) {
                sent.add(kind.cast(custom.payload()));
            }
        }
        return sent;
    }

    public ServerPlayer respawn() {
        var dead = player();
        dead.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        var active = player();
        if (active == dead || active.connection.player != active) throw new IllegalStateException("Native respawn did not replace the player");
        return active;
    }

    public void close() {
        if (channel == null) return;
        var current = player();
        try {
            if (current != null) {
                PlayerVessels.binding(current.server, id())
                        .ifPresent(binding -> PlayerVessels.release(current, binding.token(), null));
                var power = StandPower.get(current);
                if (power != null && power.hasPower()) {
                    power.setStand(null);
                }
                players.remove(current);
            }
        }
        finally {
            channel.finishAndReleaseAll();
            channel = null;
        }
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
}
