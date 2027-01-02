package rotp.addons.echoes.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.init.EchoesStands;
import rotp.addons.echoes.state.EchoesGravityService;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesFlightRewindGameTests {
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", batch = "echoes_flight_rewind", timeoutTicks = 40)
    public static void unwindingAFreezeReturnsFlightOnce(GameTestHelper helper) {
        var user = EchoesPilotGameTests.connectedFreezer(helper, "Act3Freezer");
        var target = GameTestPlayers.addServerPlayer(helper, "Act3Flight", user.position().add(0, 0, 2), packet -> {});
        try {
            var power = PowerClass.STAND.attachGet(user);
            power.setStand(EchoesStands.ECHOES_ACT3.get());
            power.setStamina(power.getMaxStamina());
            target.setGameMode(GameType.CREATIVE);
            helper.assertTrue(target.getAbilities().mayfly, "The creative player could not fly before the freeze");
            var before = EntityStateRestore.capture(target);
            EchoesGravityService.freezeFinisherTarget(user, target);
            helper.assertTrue(EchoesGravityService.isFrozenByAnother(target) && !target.getAbilities().mayfly,
                    "ACT3 did not take flight");
            rewind(target, before);
            helper.assertTrue(!EchoesGravityService.isFrozenByAnother(target) && target.getAbilities().mayfly,
                    "ACT3 still held the creative player's flight");
            target.getAbilities().mayfly = false;
            EchoesGravityService.releaseFrozenTarget(target);
            EventHooks.onStartEntityTracking(target, target);
            helper.assertTrue(!target.getAbilities().mayfly, "The ended freeze gave flight a second time");

            target.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(!target.isCreative() && !target.isSpectator(), "The player did not leave creative mode");
            target.getAbilities().mayfly = true;
            var borrowed = EntityStateRestore.capture(target);
            EchoesGravityService.freezeFinisherTarget(user, target);
            helper.assertTrue(EchoesGravityService.isFrozenByAnother(target) && !target.getAbilities().mayfly,
                    "ACT3 did not suppress borrowed flight");
            // The lender's grant has expired while ACT3 already has flight off.
            rewind(target, borrowed);
            helper.assertTrue(!EchoesGravityService.isFrozenByAnother(target) && !target.getAbilities().mayfly,
                    "ACT3 gave back expired flight in survival");
        } finally {
            GameTestPlayers.discardAfterFailedSetup(target);
            EchoesPilotGameTests.disconnect(user);
        }
        helper.succeed();
    }

    private static void rewind(ServerPlayer target, EntityStateRestore.Snapshot before) {
        // Mandom loads the old attachments with the player's present abilities, then replays self tracking.
        target.getAbilities().addSaveData(before.tag());
        EntityStateRestore.restore(target, before, ProofItems.STAY);
        EventHooks.onStartEntityTracking(target, target);
    }
}
