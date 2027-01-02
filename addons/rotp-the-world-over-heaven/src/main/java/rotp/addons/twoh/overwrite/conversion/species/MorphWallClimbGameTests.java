package rotp.addons.twoh.overwrite.conversion.species;

import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.gametest.GameTestPlayers;

/** A real server player in a climbing form, whose client moves by the game's own physics and sends each place. */
@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphWallClimbGameTests {
    private static final int HEIGHT = 14;
    private static final int TICKS_AT_MOST = 400;

    private MorphWallClimbGameTests() {}

    /*
     * The server never sees that a player touches the wall, so for it the form does not climb. The way down does no harm all the
     * same: whoever presses against the wall rises, and the game ends a fall at every step up a player's client sends.
     */
    @GameTest(template = "empty", batch = "morph_species")
    public static void aSpidersFormHoldsItselfOnTheWayDownAndOnlyARealFallHurts(GameTestHelper helper) {
        float caught = descend(helper, tick -> tick % 9 >= 7);
        helper.assertTrue(caught == 0, "Down the wall, holding on now and then, the form took " + caught);
        float fallen = descend(helper, tick -> false);
        helper.assertTrue(fallen > 0, "A fall along the whole wall did not hurt");
        helper.succeed();
    }

    /** @return the health lost on the way down a wall, pressing against it in the ticks {@code presses} names */
    private static float descend(GameTestHelper helper, IntPredicate presses) {
        // above the barriers around the plot, on a floor of its own
        BlockPos foot = new BlockPos(2, 8, 3);
        build(helper, foot, Blocks.STONE);
        BlockPos wall = helper.absolutePos(foot);
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "SpiderForm",
                new Vec3(wall.getX() + 0.5, wall.getY() + HEIGHT, wall.getZ() - 2), packet -> {});
        try {
            helper.assertTrue(ConversionMorphs.apply(user, EntityType.SPIDER, false), "fixture: the spider's form was refused");
            // nothing hurts a player in the first three seconds in the world
            for (int tick = 0; tick < 60; tick++) {
                user.tick();
            }
            Vec3 at = new Vec3(user.getX(), user.getY(), wall.getZ() - user.getBbWidth() / 2.0);
            user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(at.x, at.y, at.z, false));
            helper.assertTrue(user.position().distanceTo(at) < 1.0E-6, "fixture: the form is not at the wall");
            float before = user.getHealth();
            Client client = new Client(at, Vec3.ZERO, false, false, 0);
            for (int tick = 0; tick < TICKS_AT_MOST && !client.onGround; tick++) {
                user.connection.tick();
                client = client.tick(user, presses.test(tick));
                user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                        client.at.x, client.at.y, client.at.z, client.onGround));
            }
            helper.assertTrue(client.onGround && user.getY() < wall.getY() + 1.0E-3,
                    "fixture: the form did not come down, it is " + (user.getY() - wall.getY()) + " above the foot");
            return before - user.getHealth();
        }
        finally {
            ConversionMorphs.clear(user);
            user.discard();
            build(helper, foot, Blocks.AIR);
        }
    }

    private static void build(GameTestHelper helper, BlockPos foot, Block block) {
        for (int y = 0; y < HEIGHT + 3; y++) {
            helper.setBlock(foot.above(y), block);
        }
        for (BlockPos floor : BlockPos.betweenClosed(foot.offset(-2, -1, -3), foot.offset(2, -1, -1))) {
            helper.setBlock(floor, block);
        }
    }

    /** What the player's client holds of its own player, beside the server's; the form climbs by the same rule on both. */
    private record Client(Vec3 at, Vec3 motion, boolean onGround, boolean touchesWall, float fallDistance) {
        Client tick(ServerPlayer user, boolean pressesWall) {
            Client server = of(user);
            putOn(user);
            user.travel(pressesWall ? new Vec3(0, 0, 1) : Vec3.ZERO);
            Client next = of(user);
            server.putOn(user);
            return next;
        }

        private static Client of(ServerPlayer user) {
            return new Client(user.position(), user.getDeltaMovement(), user.onGround(), user.horizontalCollision, user.fallDistance);
        }

        private void putOn(ServerPlayer user) {
            user.setPos(at);
            user.setDeltaMovement(motion);
            user.setOnGround(onGround);
            user.horizontalCollision = touchesWall;
            user.fallDistance = fallDistance;
        }
    }
}
