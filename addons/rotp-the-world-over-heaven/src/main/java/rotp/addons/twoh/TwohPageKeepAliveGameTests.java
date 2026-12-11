package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * Final acceptance H5-D2: the open Truth Page asks one price every 200 ticks (PageKeepAlive: the first operation on
 * the user, id Integer.MAX_VALUE), and the server's renewal on a request with the page's nonce keeps a read page open:
 * after 60 seconds of only these it is still the player's session, each was answered under its own id, and once they
 * stop the page closes 600 ticks after the last.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPageKeepAliveGameTests {
    private static final int KEEP_ALIVE_ID = Integer.MAX_VALUE;

    private TwohPageKeepAliveGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_keep_alive")
    public static void emptyQuotesKeepAReadPageOpen(GameTestHelper helper) {
        List<OverwriteQuotes.Reply> replies = new ArrayList<>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteQuotes.Reply reply) {
                replies.add(reply);
            }
        });
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        try {
            var page = openPage(helper, player);
            var keepAlive = new OverwriteQuotes.Request(page.nonce(), KEEP_ALIVE_ID, List.of(new OverwriteQuotes.Selection(
                    new TargetRef(TargetKind.SELF, -1), new Operation(0, TargetMode.SELF, 0, -1, -1, false, null, -1))));
            for (long t = 200; t <= 1_200; t += 200) {
                clock.setGameTime(openedAt + t);
                helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player, keepAlive.nonce()),
                        "H5-D2: the keep-alive at +" + t + " ticks was not admitted");
                TwohOverwriteRuntime.quoteOperations(player, keepAlive);
            }
            clock.setGameTime(openedAt + 1_200 + 599);
            tickPage(player);
            helper.assertTrue(TwohOverwriteRuntime.state(player).session == page && page.alive(player),
                    "H5-D2: a page read for 60 s with keep-alives closed");
            helper.assertTrue(replies.size() == 6 && replies.stream().allMatch(r -> r.requestId() == KEEP_ALIVE_ID
                    && r.quotes().size() == 1 && r.nonce().equals(page.nonce())),
                    "H5-D2: each keep-alive wants one answer under its own id, got " + replies);
            clock.setGameTime(openedAt + 1_800);
            tickPage(player);
            helper.assertTrue(TwohOverwriteRuntime.state(player).session == null,
                    "H5-D2: without keep-alives the page must still close 600 ticks after the last request");
        }
        finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    private static TwohOverwritePage openPage(GameTestHelper helper, TwohMockPlayer player) {
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        // the server answers quotes only on a connection that has both quote channels, as a TWOH client does
        NetworkRegistry.onMinecraftRegister(connection,
                Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
        helper.assertTrue(player.connection.hasChannel(OverwriteQuotes.Reply.TYPE), "The quote reply channel is unavailable");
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
