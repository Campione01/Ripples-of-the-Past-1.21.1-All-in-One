package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.network.AbsorbedCorpsePartsPayload;

/**
 * Another mod's fake player (a machine acting as a player) has a connection without a network channel. The absorbed
 * corpse sync on login, respawn and dimension change, and the per-tick mark sync, skip it instead of throwing; a
 * player with a client still gets the sync.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CChannellessPlayerGameTests {
    private D4CChannellessPlayerGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_channelless_player")
    public static void corpseSyncSkipsAFakePlayerWithoutAChannel(GameTestHelper helper) {
        FakePlayer machine = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "d4c-channelless-machine"));
        helper.assertTrue(machine.connection != null && machine.connection.getConnection().channel() == null,
                "fixture: the fake player has a network channel");
        List<String> thrown = new ArrayList<>();
        run(thrown, "login", () -> D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(machine)));
        run(thrown, "respawn", () -> D4CCorpseEvents.onRespawn(new PlayerEvent.PlayerRespawnEvent(machine, false)));
        run(thrown, "dimension change", () -> D4CCorpseEvents.onChangedDimension(
                new PlayerEvent.PlayerChangedDimensionEvent(machine, Level.OVERWORLD, Level.NETHER)));
        run(thrown, "mark sync", () -> D4CPhase2BService.syncMarkToClient(machine));
        helper.assertTrue(thrown.isEmpty(), "The sync threw for a fake player without a channel: " + thrown);

        try (var client = new D4CRecordingServerPlayer(helper, "d4c-channel-client", helper.absoluteVec(new Vec3(1.5, 2, 1.5)))) {
            client.clear();
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(client.player));
            D4CCorpseEvents.onChangedDimension(
                    new PlayerEvent.PlayerChangedDimensionEvent(client.player, Level.OVERWORLD, Level.NETHER));
            int sent = client.payloads(AbsorbedCorpsePartsPayload.class).size();
            helper.assertTrue(sent == 2, "A player with a client got " + sent + " absorbed corpse syncs for login and"
                    + " a dimension change, not 2");
        }
        helper.succeed();
    }

    private static void run(List<String> thrown, String trigger, Runnable sync) {
        try {
            sync.run();
        }
        catch (RuntimeException error) {
            thrown.add(trigger + ": " + error);
        }
    }
}
