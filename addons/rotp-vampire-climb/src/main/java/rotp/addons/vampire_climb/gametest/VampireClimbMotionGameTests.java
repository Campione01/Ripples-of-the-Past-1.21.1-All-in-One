package rotp.addons.vampire_climb.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.vampire_climb.VampireClimbAddon;
import rotp.addons.vampire_climb.ability.VampireWallClimbAbility;
import rotp.addons.vampire_climb.ability.VampireWallClimbAbility.WallClimbInstance;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder(VampireClimbAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VampireClimbMotionGameTests {
    private static final short KEY = 31;
    private static final int WALL_HEIGHT = 6;
    private static final int TICKS = 6;
    private static final float BLOOD = 100;
    // what a client's own gravity has left on a body that stood still
    private static final Vec3 FALLING = new Vec3(0, -0.0784, 0);

    private VampireClimbMotionGameTests() {}

    /*
     * The server alone moved the player: its motion reached the client a tick late, with the server's gravity in it, so that a
     * quarter of the look up came out as a sixth and a level look sank. 1.16's client moved its player and was sent nothing.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void aPlayerClimbsByTheirOwnClient(GameTestHelper helper) {
        BlockPos foot = new BlockPos(2, 1, 3);
        for (int y = 0; y < WALL_HEIGHT; y++) {
            helper.setBlock(foot.above(y), Blocks.STONE);
        }
        BlockPos wall = helper.absolutePos(foot);
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "VampireClimber",
                new Vec3(wall.getX() + 0.5, wall.getY(), wall.getZ() - 1), packet -> {});
        try {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            VampirismData data = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
            data.setVampireFullPower(true, user);
            VampirismState.get(user).blood().setCurrent(BLOOD);
            data.setBloodLevel(BLOOD);
            LivingComponentAction slot = LivingComponentAction.getComponent(user);

            Vec3 atWall = new Vec3(user.getX(), user.getY(), wall.getZ() - user.getBbWidth() / 2.0);
            clientMoves(user, atWall, true);
            user.setXRot(-90);
            power.recomputeAvailableMoves();
            GameTestClientPackets.press(user, KEY, power.getAbility("vampirism_wall_climb"), InputEventType.PRESS_HOLD);
            helper.assertTrue(slot.getAction() instanceof WallClimbInstance, "The press at the wall was refused");
            var climb = (WallClimbInstance) slot.getAction();

            var client = new GameTestClientLevel(helper.getLevel());
            for (int tick = 1; tick <= TICKS; tick++) {
                if (tick == TICKS / 2) {
                    user.setXRot(0);
                }
                Vec3 motion = playTick(helper, client, user, slot, climb, tick);
                Vec3 climbed = VampireWallClimbAbility.climbVelocity(user.getLookAngle());
                helper.assertTrue(motion.distanceTo(climbed) < 1.0E-6,
                        "The client moves its player by " + motion + " in tick " + tick + ", not by " + climbed);
            }
            helper.assertTrue(VampirismState.get(user).blood().current() == BLOOD - TICKS * VampireWallClimbAbility.BLOOD_COST_PER_TICK,
                    "The climb took " + (BLOOD - VampirismState.get(user).blood().current()) + " blood in " + TICKS + " ticks");

            user.setPos(user.position().add(0, 0, -0.5));
            user.setDeltaMovement(FALLING);
            client.play(climb::actionTick, user);
            helper.assertTrue(user.getDeltaMovement().equals(FALLING), "Off the wall the client still carries its player");
            slot.tick();
            helper.assertTrue(slot.getAction() == null, "The climb goes on off the wall");
        }
        finally {
            user.discard();
            for (int y = 0; y < WALL_HEIGHT; y++) {
                helper.setBlock(foot.above(y), Blocks.AIR);
            }
        }
        helper.succeed();
    }

    /**
     * One tick of the climb on the server (not of the body, whose blood falls by itself) and one on the player's own client,
     * whose place then arrives at the server.
     */
    private static Vec3 playTick(GameTestHelper helper, GameTestClientLevel client, ServerPlayer user,
            LivingComponentAction slot, WallClimbInstance climb, int tick) {
        slot.tick();
        helper.assertTrue(slot.getAction() == climb && climb.getPhase() == ActionPhase.PERFORM, "The climb ended in tick " + tick);
        helper.assertTrue(!user.hurtMarked, "The server sends the climbing player its own motion as well");
        user.setDeltaMovement(FALLING);
        client.play(climb::actionTick, user);
        Vec3 motion = user.getDeltaMovement();
        // the wall stops what goes into it
        Vec3 to = user.position().add(motion.x, motion.y, 0);
        clientMoves(user, to, false);
        return motion;
    }

    private static void clientMoves(ServerPlayer user, Vec3 to, boolean onGround) {
        user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, onGround));
    }
}
