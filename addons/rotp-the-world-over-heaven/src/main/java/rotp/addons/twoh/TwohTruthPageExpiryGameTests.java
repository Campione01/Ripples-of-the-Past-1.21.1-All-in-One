package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTruthPageExpiryGameTests {
    private TwohTruthPageExpiryGameTests() {}

    @GameTest(template = "empty", batch = "twoh_truth_page_expiry")
    public static void truthPageRenewsForMatchingNonceAndClosesAfterIdle(GameTestHelper helper) {
        List<OverwritePageUpdatePayload> updates = new ArrayList<>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwritePageUpdatePayload update) {
                updates.add(update);
            }
        });
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        try {
            var page = openPage(helper, player);
            var nonce = page.nonce();
            int updateCount = updates.size();
            helper.assertTrue(page.expiresAt() == openedAt + 600, "A new Truth Page must have 600 idle ticks");

            clock.setGameTime(openedAt + 50);
            helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player, nonce), "The live page nonce must be admitted");
            helper.assertTrue(page.expiresAt() == openedAt + 650, "Admission must roll expiry to now plus 600 ticks");
            helper.assertTrue(updates.size() == updateCount, "A 50-tick extension sent an extra page update");

            clock.setGameTime(openedAt + 150);
            var wrongNonce = new SessionNonce(nonce.high() ^ 1L, nonce.low());
            TwohOverwriteRuntime.acceptRequest(player, wrongNonce);
            helper.assertTrue(page.expiresAt() == openedAt + 650 && updates.size() == updateCount,
                    "A mismatched nonce renewed or advertised the page");

            clock.setGameTime(openedAt + 200);
            helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player, nonce), "The live page must still admit requests");
            long renewedExpiry = openedAt + 800;
            helper.assertTrue(page.expiresAt() == renewedExpiry, "The renewal did not set expiry to now plus 600 ticks");
            helper.assertTrue(updates.size() == updateCount + 1, "The eligible renewal must send one page update");
            var update = updates.getLast();
            helper.assertTrue(update.nonce().equals(nonce) && update.expiresAt() == renewedExpiry,
                    "The page update must carry its nonce and exact renewed expiry");

            clock.setGameTime(renewedExpiry - 1);
            helper.assertTrue(page.alive(player), "The page expired before 600 idle ticks");
            clock.setGameTime(renewedExpiry);
            TwohOverwriteRuntime.acceptRequest(player, nonce);
            helper.assertTrue(page.expiresAt() == renewedExpiry && updates.size() == updateCount + 1,
                    "A request at the idle deadline revived or advertised the expired page");
            tickPage(player);
            helper.assertTrue(TwohOverwriteRuntime.state(player).session == null,
                    "The page remained open after 600 idle ticks");
        } finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_truth_page_expiry")
    public static void truthPageClosesAtLifetimeCapDespiteContinuedRequests(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        long cap = openedAt + 6_000;
        try {
            var page = openPage(helper, player);
            var nonce = page.nonce();
            for (long elapsed = 400; elapsed <= 5_600; elapsed += 400) {
                long now = openedAt + elapsed;
                clock.setGameTime(now);
                helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player, nonce),
                        "The active page did not admit the request at elapsed tick " + elapsed);
                helper.assertTrue(page.expiresAt() == Math.min(now + 600, cap),
                        "The page expiry did not roll within its lifetime cap at elapsed tick " + elapsed);
            }

            clock.setGameTime(cap - 1);
            helper.assertTrue(page.alive(player) && TwohOverwriteRuntime.acceptRequest(player, nonce),
                    "The page must still be active one tick before the lifetime cap");
            helper.assertTrue(page.expiresAt() == cap, "Late activity moved expiry beyond the lifetime cap");

            clock.setGameTime(cap);
            tickPage(player);
            helper.assertTrue(TwohOverwriteRuntime.state(player).session == null,
                    "The page remained open at its 6,000-tick lifetime cap");
        } finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    private static TwohOverwritePage openPage(GameTestHelper helper, TwohMockPlayer player) {
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "The test player could not summon The World Over Heaven");
        helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The test player could not open the Truth Page");
        return TwohOverwriteRuntime.state(player).session;
    }

    private static void tickPage(TwohMockPlayer player) {
        player.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }
}
