package rotp.addons.diverdown.ability;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.diverdown.DiverDownAddon;
import rotp.addons.diverdown.ability.WallGlideAbility.WallGlideAction;
import rotp.addons.diverdown.entity.DiverDownStandEntity;
import rotp.addons.diverdown.state.DiverDownAuthority;
import rotp.core.gametest.GameTestClientLevel;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Moves that a player's own client makes, as in 1.16: the glide on a wall and the throw of the spring legs. What the server
 * sent instead came a tick late, with its own gravity in it.
 */
@GameTestHolder("rotp_dd_review_fixes")
@PrefixGameTestTemplate(false)
public final class DiverDownOwnClientGameTests {
    private static final short KEY = 31;
    private static final int WALL_HEIGHT = 6;
    private static final int TICKS = 6;
    // what a client's own gravity has left on a body that stood still
    private static final Vec3 FALLING = new Vec3(0, -0.0784, 0);

    private DiverDownOwnClientGameTests() {}

    /* Hanging still sank by a block and a half a second, and a third of the look up came out as a quarter. */
    @GameTest(template = "empty", templateNamespace = "rotp_dd_review_fixes")
    public static void aPlayersOwnClientGlidesAndHangsStill(GameTestHelper helper) {
        BlockPos foot = new BlockPos(2, 1, 3);
        for (int y = 0; y < WALL_HEIGHT; y++) {
            helper.setBlock(foot.above(y), Blocks.STONE);
        }
        BlockPos wall = helper.absolutePos(foot);
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "DiverGlider",
                new Vec3(wall.getX() + 0.5, wall.getY(), wall.getZ() - 1), packet -> {});
        try {
            var slot = LivingComponentAction.getComponent(summon(helper, user));
            Vec3 atWall = new Vec3(user.getX(), user.getY(), wall.getZ() - user.getBbWidth() / 2.0);
            clientMoves(user, atWall, true);
            helper.assertTrue(!user.horizontalCollision && user.position().distanceTo(atWall) < 1.0E-6,
                    "fixture: the player does not stand at the wall as after a client's packet");
            user.setXRot(-90);
            StandPower power = StandPower.get(user);
            power.recomputeAvailableMoves();
            GameTestClientPackets.press(user, KEY, power.getAbility(DiverDownAddon.WALL_GLIDE_NAME), InputEventType.PRESS_HOLD);
            helper.assertTrue(slot.getAction() instanceof WallGlideAction, "The press at the wall was refused");
            var glide = (WallGlideAction) slot.getAction();
            // the clip has begun: a server has no client's sounds
            glide.soundPlayed = true;

            var client = new GameTestClientLevel(helper.getLevel());
            for (int tick = 1; tick <= TICKS; tick++) {
                Vec3 motion = playTick(helper, client, user, slot, glide, tick);
                helper.assertTrue(motion.distanceTo(new Vec3(0, 1.0 / 3.0, 0)) < 1.0E-6,
                        "The client moves its player by " + motion + " in tick " + tick + ", not by a third of the look");
            }
            user.setShiftKeyDown(true);
            user.connection.tick();
            helper.assertTrue(user.isCrouching(), "fixture: the player does not sneak");
            for (int tick = 1; tick <= TICKS; tick++) {
                Vec3 motion = playTick(helper, client, user, slot, glide, tick);
                helper.assertTrue(motion.equals(Vec3.ZERO), "Sneaking at the wall, the player moves by " + motion);
            }

            clientMoves(user, user.position().add(0, 0, -0.5), false);
            helper.assertTrue(playTick(helper, client, user, slot, glide, 0).equals(FALLING),
                    "Off the wall the glide still carries its user");
        }
        finally {
            leave(user);
            for (int y = 0; y < WALL_HEIGHT; y++) {
                helper.setBlock(foot.above(y), Blocks.AIR);
            }
        }
        helper.succeed();
    }

    /*
     * The server threw a player again in each tick in which a packet from before the throw still said "on the ground", lower
     * than the original did, and made the fall longer each time.
     */
    @GameTest(template = "empty", templateNamespace = "rotp_dd_review_fixes")
    public static void springLegsThrowAPlayerByTheirOwnClient(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x, 1, 2), Blocks.STONE);
        }
        Vec3 ground = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        ServerPlayer user = GameTestPlayers.addServerPlayer(helper, "SpringOwner", ground.add(0, 0, 1.5), packet -> {});
        ServerPlayer victim = GameTestPlayers.addServerPlayer(helper, "SpringVictim", ground, packet -> {});
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            helper.assertTrue(DiverDownAuthority.bindEffect(victim, summon(helper, user), DiverDownAuthority.EffectKind.SPRING_LEGS,
                    SpringLegsAbility.DURATION_TICKS, SpringLegsAbility.AMPLIFIER), "fixture: the spring legs were not bound");

            for (int tick = 1; tick <= 3; tick++) {
                clientMoves(victim, ground.add(0.2 * tick, 0, 0), true);
                helper.getLevel().tickNonPassenger(victim);
                helper.assertTrue(!victim.hurtMarked && victim.fallDistance == 0,
                        "The server throws the player as well, in tick " + tick + " of their walk, fall distance " + victim.fallDistance);
            }

            var client = new GameTestClientLevel(helper.getLevel());
            Vec3 walk = new Vec3(0.2, 0, 0);
            victim.setDeltaMovement(walk);
            client.play(() -> EventHooks.fireEntityTickPost(victim), victim);
            Vec3 thrown = new Vec3(0, (SpringLegsAbility.AMPLIFIER + 1) / 2.0, 0);
            helper.assertTrue(victim.getDeltaMovement().equals(thrown),
                    "On the ground the client throws its player by " + victim.getDeltaMovement() + ", not by " + thrown);
            victim.setOnGround(false);
            victim.setDeltaMovement(walk);
            client.play(() -> EventHooks.fireEntityTickPost(victim), victim);
            helper.assertTrue(victim.getDeltaMovement().equals(walk), "The client throws its player in the air");
        }
        finally {
            server.setPvpAllowed(pvp);
            leave(user);
            victim.discard();
            for (int x = 1; x <= 3; x++) {
                helper.setBlock(new BlockPos(x, 1, 2), Blocks.AIR);
            }
        }
        helper.succeed();
    }

    private static DiverDownStandEntity summon(GameTestHelper helper, ServerPlayer user) {
        var power = PowerClass.STAND.attachGet(user);
        var type = DiverDownAddon.DIVER_DOWN.get();
        power.setStand(type);
        power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(type.summon(user, power), "Could not summon Diver Down");
        DiverDownStandEntity stand = DiverDownAddon.activeStand(user);
        stand.summonLockTicks = 0;
        return stand;
    }

    private static void leave(ServerPlayer user) {
        StandPower power = StandPower.get(user);
        if (power != null && power.isSummoned()) {
            power.getPowerType().forceUnsummon(user, power);
        }
        user.discard();
    }

    /** One tick of the server and one of the player's own client, whose place then arrives at the server. */
    private static Vec3 playTick(GameTestHelper helper, GameTestClientLevel client, ServerPlayer user,
            LivingComponentAction slot, WallGlideAction glide, int tick) {
        slot.tick();
        user.connection.tick();
        helper.assertTrue(slot.getAction() == glide && glide.getPhase() == ActionPhase.PERFORM, "The glide ended in tick " + tick);
        helper.assertTrue(!user.hurtMarked, "The server sends the gliding player its own motion as well");
        user.setDeltaMovement(FALLING);
        client.play(glide::actionTick, user, glide.getPerformer());
        Vec3 motion = user.getDeltaMovement();
        clientMoves(user, user.position().add(motion), false);
        return motion;
    }

    private static void clientMoves(ServerPlayer user, Vec3 to, boolean onGround) {
        user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, onGround));
    }
}
