package rotp.addons.stickyfingers.state;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.entity.StickyFingersExtendedPunchEntity;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestPlayers;

@GameTestHolder(StickyFingersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StickyFingersPunchPullGameTests {
    private static final int FLIGHT_TICKS_AT_MOST = 20;

    private StickyFingersPunchPullGameTests() {}

    /*
     * The server alone drew the catch in: its motion reached a player's client a tick late, a tenth slower, and what was left of
     * it carried them on when the arm let go. 1.16 drew on both sides, sent nothing and took the last motion back.
     */
    @GameTest(template = "empty")
    public static void theArmDrawsAPlayerInByTheirOwnClient(GameTestHelper helper) {
        // above the barriers around the plot
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
        var puncher = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(puncher != null, "fixture: no puncher");
        puncher.setNoAi(true);
        puncher.moveTo(at.x, at.y, at.z, 0, 0);
        ServerPlayer caught = GameTestPlayers.addServerPlayer(helper, "PunchedPlayer", at.add(0, 0, 4), packet -> {});
        var arm = new StickyFingersExtendedPunchEntity(puncher, helper.getLevel());
        arm.setPullTargets(true);
        try {
            helper.assertTrue(helper.getLevel().addFreshEntity(puncher) && helper.getLevel().addFreshEntity(arm),
                    "fixture: could not add the puncher and the arm");
            for (int tick = 0; tick < FLIGHT_TICKS_AT_MOST && arm.getEntityAttachedTo() != caught; tick++) {
                arm.tick();
            }
            helper.assertTrue(arm.getEntityAttachedTo() == caught, "fixture: the arm caught nobody");

            Vec3 pull = puncher.position().subtract(caught.position()).normalize();
            caught.hurtMarked = false;
            caught.setDeltaMovement(Vec3.ZERO);
            arm.tick();
            helper.assertTrue(caught.getDeltaMovement().distanceTo(pull) < 1.0E-6,
                    "fixture: the arm pulls by " + caught.getDeltaMovement() + " on the server, not by " + pull);
            helper.assertTrue(!caught.hurtMarked, "The server sends the caught player the pull as well");
            caught.setDeltaMovement(Vec3.ZERO);
            new GameTestClientLevel(helper.getLevel()).play(arm::tick, arm, caught);
            helper.assertTrue(caught.getDeltaMovement().distanceTo(pull) < 1.0E-6,
                    "The arm pulls the player by " + caught.getDeltaMovement() + " on their client, not by " + pull);
            // as a client takes an entity out of its level
            arm.setRemoved(Entity.RemovalReason.DISCARDED);
            helper.assertTrue(caught.getDeltaMovement().equals(Vec3.ZERO),
                    "The arm is gone and the player flies on by " + caught.getDeltaMovement());
        }
        finally {
            arm.discard();
            puncher.discard();
            caught.discard();
        }
        helper.succeed();
    }
}
