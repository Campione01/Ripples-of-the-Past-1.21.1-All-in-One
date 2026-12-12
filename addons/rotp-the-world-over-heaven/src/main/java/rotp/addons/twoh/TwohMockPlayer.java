package rotp.addons.twoh;

import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohMockPlayer extends ServerPlayer implements GameTestListener {
    private final EmbeddedChannel channel;

    public TwohMockPlayer(GameTestHelper helper) {
        this(helper, packet -> {});
    }

    TwohMockPlayer(GameTestHelper helper, Consumer<Packet<?>> recorder) {
        this(helper, new GameProfile(UUID.randomUUID(), "twoh" + UUID.randomUUID().toString().substring(0, 8)), recorder);
    }

    private TwohMockPlayer(GameTestHelper helper, GameProfile profile, Consumer<Packet<?>> recorder) {
        super(helper.getLevel().getServer(), helper.getLevel(), profile, ClientInformation.createDefault());
        var transport = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(transport);
        connection = new ServerGamePacketListenerImpl(server, transport, this,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                recorder.accept(packet);
            }
        };
        setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        helper.testInfo.addListener(this);
    }

    /**
     * Gives a fake player a connection on a channel, released when the test ends. A FakePlayer's own handler has no
     * channel, and a login or a dimension change reaches mods that ask the connection for theirs (D4C's corpse sync).
     */
    public static void connect(GameTestHelper helper, ServerPlayer player) {
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        player.connection = new ServerGamePacketListenerImpl(player.server, transport, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { channel.finishAndReleaseAll(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { channel.finishAndReleaseAll(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    private void close() {
        TwohOverwriteRuntime.clear(this);
        var power = StandPower.get(this);
        if (power != null && power.isSummoned()) {
            power.getPowerType().forceUnsummon(this, power);
        }
        discard();
        channel.finishAndReleaseAll();
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
}
