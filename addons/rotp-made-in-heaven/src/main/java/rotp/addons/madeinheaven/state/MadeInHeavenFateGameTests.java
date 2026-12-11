package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.fate.MihFateService;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;

/**
 * The visions of fate on King Crimson's FateVisions (DESIGN D.2-D.3). King Crimson is optional, so this class is neither
 * an event subscriber nor a GameTestHolder: MadeInHeavenUniverseGameTests registers it only with King Crimson loaded,
 * and nothing reflects on it, and so on FateVisions, without it.
 */
@PrefixGameTestTemplate(false)
public final class MadeInHeavenFateGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;

    private MadeInHeavenFateGameTests() {}

    // DESIGN D.2-D.3 on King Crimson's FateVisions: a vision per group, none in a cinematic, none for the dead.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFateClusters", timeoutTicks = 200)
    public static void eachGroupOfSurvivorsIsShownItsOwnVisionAndNoneDuringTheCinematic(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner;
        ServerPlayer near;
        ServerPlayer far;
        ServerPlayer dead;
        long firstAt;
        try {
            MadeInHeavenServerConfig.overrideFate(MadeInHeavenServerConfig.Fate.DEFAULTS.withSchedule(1, 30, 6));
            owner = scene.madeInHeaven("mih-fate-owner");
            near = scene.player("mih-fate-near", new Vec3(4.5D, 2.0D, 1.5D), true);
            far = scene.player("mih-fate-far", new Vec3(1.5D, 2.0D, 17.5D), true);
            dead = scene.player("mih-fate-dead", new Vec3(4.5D, 2.0D, 4.5D), true);
            scene.runToCut(owner, 240_000L, Set.of(dead.getUUID()));
            // the arrival took the survivors to their respawn points: the groups are made here
            beside(near, owner, 3.0D, 0.0D);
            beside(far, owner, 0.0D, 16.0D);
            MihFateService.tick(scene.server);
            helper.assertTrue(FateVisions.running().isEmpty(), "No vision while the cinematic plays");
            scene.endCinematic();
            UniverseResetService.tick(scene.server);
            MihFateService.tick(scene.server);
            List<FateVisions.Vision> running = FateVisions.running();
            helper.assertTrue(running.size() == 1 && Set.copyOf(running.get(0).players()).equals(Set.of(owner, near)),
                    "The first group, the user and his neighbour, is shown one vision: " + visions(scene.server));
            FateVisions.Vision vision = running.get(0);
            helper.assertTrue(FateVisions.isExempt(owner) && vision.exempts(owner) && !vision.walks(owner)
                            && vision.walks(near),
                    "The user is free until the completion; his neighbour is walked: " + visions(scene.server));
            firstAt = scene.level.getGameTime();
            helper.assertTrue(MihFateService.nextVisionAt(owner.getUUID()) == firstAt + 600L
                            && MihFateService.nextVisionAt(near.getUUID()) == firstAt + 600L
                            && MihFateService.nextVisionAt(far.getUUID()) == -1L,
                    "The group's next vision is due an interval later; the far survivor waits for his own");
            boolean foreseen = vision.foreseen();
            MihFateService.tick(scene.server);
            List<FateVisions.Vision> after = FateVisions.running();
            helper.assertTrue(foreseen
                            ? after.size() == 2 && after.stream().anyMatch(other -> other.players().equals(List.of(far)))
                            : after.size() == 1,
                    "The next group's vision begins only once the running one has lived its lead (foreseen "
                            + foreseen + "): " + visions(scene.server));
        }
        catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
        helper.runAfterDelay(60, () -> {
            try {
                long farAt = MihFateService.nextVisionAt(far.getUUID());
                helper.assertTrue(farAt >= firstAt + 600L && farAt <= firstAt + 660L,
                        "The far survivor's group had a vision of its own once the first had lived its lead: next at "
                                + farAt + ", the first group's at " + (firstAt + 600L));
                helper.assertTrue(MihFateService.nextVisionAt(owner.getUUID()) == firstAt + 600L
                                && MihFateService.nextVisionAt(dead.getUUID()) == -1L,
                        "His vision was not the first group's, and the dead are shown none");
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFateCompletion", timeoutTicks = 40)
    public static void fromTheCompletionTheUserIsWalkedAndTheRebornAreShownNone(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            MadeInHeavenServerConfig.overrideFate(MadeInHeavenServerConfig.Fate.DEFAULTS.withSchedule(1, 30, 6));
            ServerPlayer owner = scene.madeInHeaven("mih-fate-done-owner");
            ServerPlayer near = scene.player("mih-fate-done-near", new Vec3(4.5D, 2.0D, 1.5D), true);
            ServerPlayer dead = scene.player("mih-fate-done-dead", new Vec3(4.5D, 2.0D, 4.5D), true);
            scene.runToCatchUp(owner, 2_000L, Set.of(dead.getUUID()));
            beside(near, owner, 3.0D, 0.0D);
            MihFateService.tick(scene.server);
            helper.assertTrue(FateVisions.isExempt(owner) && FateVisions.running().size() == 1,
                    "Setup: a vision in the catch-up, the user free: " + visions(scene.server));
            FateVisions.endAll(MadeInHeavenAddon.id("test"));
            MihFateService.forgetSchedule();
            for (int tick = 0; tick < 1000 && scene.data.stage() != UniverseStage.COMPLETE; tick++) {
                UniverseResetService.tick(scene.server);
            }
            helper.assertTrue(scene.data.stage() == UniverseStage.COMPLETE, "Setup: the catch-up completes");
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            helper.assertTrue(reborn != null && reborn != dead, "Setup: the dead are reborn");
            scene.track(reborn);
            beside(reborn, owner, 0.0D, 2.0D);
            MihFateService.tick(scene.server);
            List<FateVisions.Vision> running = FateVisions.running();
            helper.assertTrue(!FateVisions.isExempt(owner) && running.size() == 1
                            && Set.copyOf(running.get(0).players()).equals(Set.of(owner, near))
                            && running.get(0).walks(owner) && running.get(0).walks(near),
                    "From the completion fate is fixed for the user too, and the reborn beside them see none; got "
                            + visions(scene.server));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFateSecondReset", timeoutTicks = 40)
    public static void aSecondResetEndsEveryVisionAndNoneBeginsAfterIt(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            MadeInHeavenServerConfig.overrideFate(MadeInHeavenServerConfig.Fate.DEFAULTS.withSchedule(1, 30, 6));
            ServerPlayer owner = scene.madeInHeaven("mih-fate-second-owner");
            ServerPlayer near = scene.player("mih-fate-second-near", new Vec3(4.5D, 2.0D, 1.5D), true);
            scene.runToCatchUp(owner, 240_000L, Set.of());
            beside(near, owner, 3.0D, 0.0D);
            MihFateService.tick(scene.server);
            List<FateVisions.Vision> running = FateVisions.running();
            helper.assertTrue(running.size() == 1 && running.get(0).walks(near),
                    "Setup: a vision walks the neighbour: " + visions(scene.server));
            owner.kill();
            helper.assertTrue(scene.data.stage() == UniverseStage.SECOND_RESET && !running.get(0).running()
                            && FateVisions.running().isEmpty() && !FateVisions.isWalked(near),
                    "The user's death before T0 voids every vision at once");
            MihFateService.forgetSchedule();
            MihFateService.tick(scene.server);
            helper.assertTrue(FateVisions.running().isEmpty(), "and fate is never fixed: no vision after it");
        }
        helper.succeed();
    }

    private static void beside(ServerPlayer player, ServerPlayer other, double dx, double dz) {
        player.teleportTo(other.getX() + dx, other.getY(), other.getZ() + dz);
    }

    // What the visions are now, and who is on the server, for a failure's message.
    private static String visions(MinecraftServer server) {
        StringBuilder text = new StringBuilder("visions [");
        for (FateVisions.Vision vision : FateVisions.running()) {
            text.append('{');
            for (ServerPlayer player : vision.players()) {
                text.append(player.getGameProfile().getName()).append(vision.walks(player) ? " walked" : "")
                        .append(vision.exempts(player) ? " free" : "").append(", ");
            }
            text.append("foreseen ").append(vision.foreseen()).append("} ");
        }
        text.append("] online [");
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            text.append(player.getGameProfile().getName()).append(' ');
        }
        return text.append(']').toString();
    }
}
