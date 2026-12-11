package rotp.addons.twoh;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.worldrules.TwohWorldRules;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRealmBridgeGameTests {
    private TwohWorldRealmBridgeGameTests() {}

    @GameTest(template = "empty", batch = "twohWorldRealmBridge", timeoutTicks = 200)
    public static void worldRealmBridgeCreatesAndClearsItsDefaultProtectionZones(GameTestHelper helper) {
        var source = helper.getLevel();
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setNoGravity(true);
        source.addNewPlayer(player);
        try {
            TwohSoulEnergy.set(player, 100);
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45), "The realm bridge fixture could not open a session");
            var session = TwohRealm.ownSessionId(player).orElseThrow();
            var level = player.serverLevel();
            var zonePaths = TwohWorldRules.zones(level).stream()
                    .filter(zone -> session.equals(zone.realm()))
                    .map(zone -> zone.rule().getPath())
                    .collect(Collectors.toSet());
            helper.assertValueEqual(zonePaths, Set.of("no_block_break", "no_block_place", "no_explosion_grief"),
                    "The realm bridge did not install the three session protections");
            helper.assertTrue(TwohSoulEnergy.get(player) == 100, "The free realm rules charged their caster");
            helper.assertTrue(RealmService.back(player) && player.serverLevel() == source,
                    "The realm bridge fixture could not return the participant");
            helper.assertTrue(TwohWorldRules.zones(level).stream().noneMatch(zone -> session.equals(zone.realm())),
                    "Closing the session left a realm-scoped rule behind");
        } finally {
            if (player.serverLevel() != source) {
                RealmService.back(player);
            }
        }
        helper.succeed();
    }
}
