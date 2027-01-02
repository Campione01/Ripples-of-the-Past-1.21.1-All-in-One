package rotp.addons.kingcrimson.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.subsystems.movement_input_sync.ClPlayerMovementInputPacket;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonTimeSkipLandingGameTests {
    private KingCrimsonTimeSkipLandingGameTests() {}

    @GameTest(template = "empty", batch = "kc_skip_edge")
    public static void aGroundedSkipCrossesAGapAndStopsOnTheLastLedge(GameTestHelper helper) {
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "Setup: the End is missing");
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        KingCrimsonChunkTickets tickets = new KingCrimsonChunkTickets(end);
        BlockPos feet = new BlockPos(280, 128, 8);
        Vec3 start = Vec3.atBottomCenterOf(feet);
        try {
            for (int x = 0; x <= 32; x += 16) {
                tickets.force(start.add(x, 0, 0));
            }
            // A broken lip of End stone over the void between the central island and the outer islands.
            for (int x : new int[] {0, 1, 3, 4}) {
                BlockPos floor = feet.east(x).below();
                var before = end.getBlockState(floor);
                fixture.onClose(() -> end.setBlock(floor, before, 2));
                end.setBlock(floor, Blocks.END_STONE.defaultBlockState(), 2);
            }
            ServerPlayer user = fixture.playerOnHeldGround(end, "kc-skip-edge", start, false);
            fixture.kingCrimson(user, 4);
            user.setOnGround(true);
            PlayerMovementInputData.handleServerboundPacket(
                    new ClPlayerMovementInputPacket(user.getId(), 0, 1, false, false, false), user);
            float health = user.getHealth();
            skip(helper, fixture, user);
            var below = user.getBoundingBox().move(0, -0.01D, 0);
            helper.assertTrue(user.position().distanceToSqr(start.add(4.5D, 0, 0)) < 1.0E-6D
                            && !end.noBlockCollision(user, below) && end.noBlockCollision(user, below.move(0.5D, 0, 0))
                            && end.noCollision(user, user.getBoundingBox()) && user.getHealth() == health,
                    "The grounded skip missed the last supported half-step, got " + user.position());

            Vec3 inAir = start.add(0, 3, 0);
            ServerPlayer jumper = fixture.playerOnHeldGround(end, "kc-skip-air", inAir, false);
            fixture.kingCrimson(jumper, 4);
            jumper.setOnGround(false);
            float airborneHealth = jumper.getHealth();
            skip(helper, fixture, jumper);
            helper.assertTrue(jumper.position().distanceToSqr(inAir.add(32, 0, 0)) < 1.0E-6D
                            && jumper.getHealth() == airborneHealth,
                    "An airborne skip still follows the look across the void, got " + jumper.position());

            Vec3 shallows = start.add(0, 0, 2);
            ServerPlayer wader = fixture.playerOnHeldGround(end, "kc-skip-wade", shallows, false);
            fixture.kingCrimson(wader, 4);
            for (int x = 0; x <= 32; x++) {
                BlockPos water = feet.south(2).east(x);
                var oldFloor = end.getBlockState(water.below());
                var oldWater = end.getBlockState(water);
                fixture.onClose(() -> {
                    end.setBlock(water, oldWater, 2);
                    end.setBlock(water.below(), oldFloor, 2);
                });
                end.setBlock(water.below(), Blocks.END_STONE.defaultBlockState(), 2);
                end.setBlock(water, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 4), 2);
            }
            wader.setOnGround(true);
            PlayerMovementInputData.handleServerboundPacket(
                    new ClPlayerMovementInputPacket(wader.getId(), 0, 1, false, false, false), wader);
            float wadingHealth = wader.getHealth();
            skip(helper, fixture, wader);
            helper.assertTrue(wader.position().distanceToSqr(shallows.add(32, 0, 0)) < 1.0E-6D
                            && end.containsAnyLiquid(wader.getBoundingBox()) && wader.getHealth() == wadingHealth,
                    "Shallow water stopped a grounded skip at " + wader.position());
        } finally {
            try {
                fixture.close();
            } finally {
                tickets.release();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_skip_downhill")
    public static void aGroundedSkipStepsDownOntoThePlain(GameTestHelper helper) {
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "Setup: the End is missing");
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        KingCrimsonChunkTickets tickets = new KingCrimsonChunkTickets(end);
        BlockPos feet = new BlockPos(280, 128, 12);
        Vec3 start = Vec3.atBottomCenterOf(feet);
        try {
            for (int x = 0; x <= 32; x += 16) {
                tickets.force(start.add(x, 0, 0));
            }
            for (int x = 0; x <= 32; x++) {
                BlockPos floor = feet.east(x).below(x == 0 ? 1 : 2);
                var before = end.getBlockState(floor);
                fixture.onClose(() -> end.setBlock(floor, before, 2));
                end.setBlock(floor, Blocks.END_STONE.defaultBlockState(), 2);
            }
            ServerPlayer user = fixture.playerOnHeldGround(end, "kc-downhill", start, false);
            fixture.kingCrimson(user, 4);
            user.setOnGround(true);
            PlayerMovementInputData.handleServerboundPacket(
                    new ClPlayerMovementInputPacket(user.getId(), 0, 1, false, false, false), user);
            float health = user.getHealth();
            skip(helper, fixture, user);
            helper.assertTrue(user.position().distanceToSqr(start.add(32, -1, 0)) < 1.0E-6D
                            && !end.noBlockCollision(user, user.getBoundingBox().move(0, -0.01D, 0))
                            && end.noCollision(user, user.getBoundingBox()) && user.getHealth() == health,
                    "The skip should land on the lower plain 32 blocks ahead, got " + user.position());
        } finally {
            try {
                fixture.close();
            } finally {
                tickets.release();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_skip_seabed")
    public static void aGroundedSkipTravelsAlongTheBottomOfDeepWater(GameTestHelper helper) {
        skipThroughWater(helper, false);
    }

    @GameTest(template = "empty", batch = "kc_skip_shore")
    public static void aGroundedSkipLeavesTheShoreOverDeepWater(GameTestHelper helper) {
        skipThroughWater(helper, true);
    }

    private static void skipThroughWater(GameTestHelper helper, boolean shore) {
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "Setup: the End is missing");
        var fixture = new KingCrimsonEraseFixture(helper);
        var tickets = new KingCrimsonChunkTickets(end);
        BlockPos feet = new BlockPos(280, 128, 8);
        Vec3 start = Vec3.atBottomCenterOf(feet);
        try {
            for (int x = 0; x <= 32; x += 16) {
                tickets.force(start.add(x, 0, 0));
            }
            var user = fixture.playerOnHeldGround(end, shore ? "kc-shore" : "kc-seabed", start, false);
            fixture.kingCrimson(user, 4);
            for (int x = 0; x <= 32; x++) {
                boolean bank = shore && x == 0;
                int floor = shore && !bank ? -7 : -1;
                int top = shore ? (bank ? -1 : -2) : 2;
                for (int y = floor; y <= top; y++) {
                    BlockPos pos = feet.offset(x, y, 0);
                    var before = end.getBlockState(pos);
                    fixture.onClose(() -> end.setBlock(pos, before, 2));
                    end.setBlock(pos, (y == floor ? Blocks.END_STONE : Blocks.WATER).defaultBlockState(), 2);
                }
            }
            user.setOnGround(true);
            PlayerMovementInputData.handleServerboundPacket(
                    new ClPlayerMovementInputPacket(user.getId(), 0, 1, false, false, false), user);
            float health = user.getHealth();
            skip(helper, fixture, user);
            helper.assertTrue(user.position().distanceToSqr(start.add(32, 0, 0)) < 1.0E-6D
                            && end.noCollision(user, user.getBoundingBox()) && user.getHealth() == health,
                    "The skip stopped short or changed height at " + user.position());
            if (shore) {
                helper.assertTrue(!end.containsAnyLiquid(user.getBoundingBox())
                                && end.containsAnyLiquid(user.getBoundingBox().move(0, -2, 0))
                                && end.noBlockCollision(user, user.getBoundingBox().expandTowards(0, -3, 0)),
                        "The skip should leave a clear drop into deep water");
            } else {
                helper.assertTrue(end.getBlockState(BlockPos.containing(user.getEyePosition())).is(Blocks.WATER)
                                && !end.noBlockCollision(user, user.getBoundingBox().move(0, -0.01D, 0)),
                        "The skip should end on the bottom with the user's eyes still underwater");
            }
        } finally {
            try {
                fixture.close();
            } finally {
                tickets.release();
            }
        }
        helper.succeed();
    }

    private static void skip(GameTestHelper helper, KingCrimsonEraseFixture fixture, ServerPlayer user) {
        helper.assertTrue(fixture.press(user, "kingcrimson_timeskip", KingCrimsonEraseFixture.OTHER_KEY,
                        InputMethod.CLICK, false).isActionSuccess
                        && KingCrimsonEraseFixture.state(user).isSkipping(user.level().getGameTime()),
                "The ordinary Time Skip press did not start a skip");
    }
}
