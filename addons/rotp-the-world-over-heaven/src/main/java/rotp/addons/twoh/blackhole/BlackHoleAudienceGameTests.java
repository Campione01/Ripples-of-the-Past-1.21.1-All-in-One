package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleAudienceGameTests {
    private BlackHoleAudienceGameTests() {}

    @GameTest(template = "empty", batch = "twohLateBlackHoleAudience")
    public static void blackHoleEventsReevaluateTheAudienceDuringCollapse(GameTestHelper helper) {
        var level = helper.getLevel();
        var centre = helper.absoluteVec(new Vec3(1.5, 8.5, 1.5));
        var near = centre.add(0, 32, 0);
        var far = centre.add(0, 80, 0);
        var first = new Viewer(helper, far);
        var second = new Viewer(helper, far);
        var owner = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Late audience fixture stand summon");
        TwohSoulEnergy.set(owner, 2_000);
        helper.assertTrue(BlackHoleRuntime.open(owner, power.getSummonedStandEntity(),
                new BlackHoleAim.Target(centre, false, 10), 23F) == null, "Late audience fixture open");
        var hole = BlackHoleRuntime.find(owner).hole;
        var item = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.STICK));
        item.setNoGravity(true);
        first.move(near);
        level.addFreshEntity(item);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(first.phases(hole).contains("SWALLOW"), "Late viewer missed SWALLOW"))
                .thenExecute(() -> {
                    helper.assertValueEqual(first.phases(hole), List.of("SWALLOW"), "Late viewer replayed OPEN");
                    helper.assertTrue(second.phases(hole).isEmpty(), "Viewer outside 64 blocks received SWALLOW");
                    first.move(far);
                    second.move(near);
                    helper.assertTrue(BlackHoleRuntime.collapse(owner), "Black hole could not collapse");
                    helper.assertValueEqual(hole.collapseLeft(), 4, "Initial synchronized collapse ticks");
                })
                .thenWaitUntil(() -> helper.assertTrue(second.phases(hole).contains("COLLAPSE"),
                        "New viewer missed COLLAPSE"))
                .thenExecute(() -> {
                    helper.assertValueEqual(second.phases(hole), List.of("COLLAPSE"), "New viewer missed COLLAPSE");
                    helper.assertValueEqual(first.phases(hole), List.of("SWALLOW"), "Past viewer received COLLAPSE");
                    first.move(near);
                    second.move(far);
                })
                .thenWaitUntil(() -> helper.assertTrue(hole.collapseLeft() > 0 && hole.collapseLeft() < 4,
                        "Late metadata did not advance during the collapse"))
                .thenWaitUntil(() -> helper.assertTrue(hole.isRemoved() && first.phases(hole).contains("END"),
                        "Black hole did not finish or reentry missed END"))
                .thenExecute(() -> {
                    helper.assertValueEqual(first.phases(hole), List.of("SWALLOW", "END"), "Reentry missed END");
                    helper.assertValueEqual(second.phases(hole), List.of("COLLAPSE"), "Past viewer received END");
                })
                .thenSucceed();
    }

    private static final class Viewer implements GameTestListener {
        final ServerPlayer player;
        final EmbeddedChannel channel;
        final List<BlackHoleFxPayload> cues = new ArrayList<>();

        Viewer(GameTestHelper helper, Vec3 pos) {
            var level = helper.getLevel();
            UUID id = UUID.randomUUID();
            var profile = new GameProfile(id, "bh" + id.toString().substring(0, 8));
            var info = ClientInformation.createDefault();
            player = new ServerPlayer(level.getServer(), level, profile, info);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            helper.testInfo.addListener(this);
            NetworkRegistry.configureMockConnection(transport);
            player.server.getPlayerList().placeNewPlayer(transport, player,
                    new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
            TwohTestIsolation.of(helper).guard(player);
            player.setNoGravity(true);
            move(pos);
        }

        void move(Vec3 pos) {
            player.setPos(pos);
        }

        List<String> phases(BlackHoleEntity hole) {
            channel.runPendingTasks();
            for (Object packet; (packet = channel.readOutbound()) != null;) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof BlackHoleFxPayload cue) cues.add(cue);
            }
            return cues.stream().filter(cue -> cue.holeId() == hole.getId()).map(BlackHoleFxPayload::phase).toList();
        }

        private void close() {
            if (!player.isRemoved()) player.server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
