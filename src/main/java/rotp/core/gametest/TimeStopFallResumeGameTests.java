package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.portal.DimensionTransition;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopLifecycleEvent.RemovalReason;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

/**
 * DECISIONS-ts-move M1: no gravity in stopped time, and once gravity returns a fall counts from the height at that
 * moment. A real player's fall is the server's sum of the client's movement packets, so each way gravity returns is
 * played as a client would: hover in the stop, gravity back, one falling packet per tick, landing.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopFallResumeGameTests {
    private static final PowerSkillUnlocks.Owner UNLOCKS =
            PowerSkillUnlocks.register(JojoMod.resLoc("time_stop_fall_resume_gametest"));
    private static final double DROP = 10.0;
    // what the last airborne packet stays above the floor, so the landing packet adds no height of its own
    private static final double LANDING_GAP = 1.0E-3;
    // ceil(DROP - LANDING_GAP - 3)
    private static final float FALL_DAMAGE = 7.0F;
    // above the cells of the batch's other tests, whose blocks would stop a fall early
    private static final int ABOVE_CELLS = 40;

    private TimeStopFallResumeGameTests() {}

    enum GravityReturn { STOP_END, TEMP_CANCEL, LEAVE_COVERAGE, LOSE_PERMISSION, FOREIGN_STOP_END, DIMENSION_CHANGE }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP, timeoutTicks = 100)
    public static void aFallAfterGravityReturnsCountsFromThatHeight(GameTestHelper helper) {
        for (GravityReturn way : GravityReturn.values()) {
            fallAfter(helper, way);
        }
        helper.succeed();
    }

    /**
     * Pass 4d C11: The World summoned, its user's own stop ended over a 10-block drop, no fall damage. The fall is
     * counted in full there too; the Stand's leap takes (leap + 5) * 3 blocks off any fall while it is out, with no
     * stop at all, and only once it is recalled does the same drop hurt.
     */
    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP, timeoutTicks = 100)
    public static void aSummonedStandsLeapTakesTheSameFallWithOrWithoutAStop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos cell = new ChunkPos(helper.absolutePos(new BlockPos(1, 1, 1)));
        Vec3 at = new Vec3(cell.getMiddleBlockX() + 0.5, 0, cell.getMiddleBlockZ() + 0.5);
        BlockPos floor = BlockPos.containing(at.x, helper.absolutePos(BlockPos.ZERO).getY() + ABOVE_CELLS, at.z);
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        StandType theWorld = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
        helper.assertTrue(theWorld != null, "Missing The World");
        try (PacketMover mover = new PacketMover(helper, at.add(0, floor.getY() + 1 + DROP, 0))) {
            StandPower power = PowerClass.STAND.attachGet(mover.player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(theWorld)).status()
                    == StandPowerTransitions.Status.APPLIED, "Fixture could not give The World");
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(theWorld.summon(mover.player, power) && power.isLeapUnlocked(),
                    "Fixture: The World is not out with its leap");
            try {
                startOwnStop(helper, state, mover.player);
                mover.hover();
                state.removeInstance(mover.player.getId());
                float counted = mover.fallTo(floor.getY() + 1);
                helper.assertTrue(Math.abs(counted - (DROP - LANDING_GAP)) < 1.0E-3,
                        "The fall after the stop was not counted from the resume height: " + counted);
                helper.assertTrue(mover.damageTaken() == 0, "Fixture: the summoned Stand's leap did not cover the drop");

                mover.reset(at.add(0, floor.getY() + 1 + DROP, 0));
                mover.fallTo(floor.getY() + 1);
                helper.assertTrue(mover.damageTaken() == 0, "With no stop the same drop hurt a user whose Stand is out");
            }
            finally {
                state.removeInstance(mover.player.getId());
                if (power.isSummoned()) {
                    theWorld.forceUnsummon(mover.player, power);
                }
            }
            mover.reset(at.add(0, floor.getY() + 1 + DROP, 0));
            mover.fallTo(floor.getY() + 1);
            helper.assertTrue(mover.damageTaken() == FALL_DAMAGE,
                    "With The World recalled the same drop took " + mover.damageTaken() + ", not " + FALL_DAMAGE);
        }
        finally {
            level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    private static void fallAfter(GameTestHelper helper, GravityReturn way) {
        ServerLevel level = helper.getLevel();
        ChunkPos cell = new ChunkPos(helper.absolutePos(new BlockPos(1, 1, 1)));
        // to leave a one-chunk stop the mover steers 0.4 east across its edge before gravity returns
        double x = way == GravityReturn.LEAVE_COVERAGE ? cell.getMaxBlockX() + 0.85 : cell.getMiddleBlockX() + 0.5;
        double landX = way == GravityReturn.LEAVE_COVERAGE ? x + 0.4 : x;
        double z = cell.getMiddleBlockZ() + 0.5;
        ServerLevel fallLevel = way == GravityReturn.DIMENSION_CHANGE ? level.getServer().getLevel(Level.NETHER) : level;
        helper.assertTrue(fallLevel != null, "Fixture needs the Nether");
        int floorY = way == GravityReturn.DIMENSION_CHANGE ? 60 : helper.absolutePos(BlockPos.ZERO).getY() + ABOVE_CELLS;
        BlockPos floor = BlockPos.containing(landX, floorY, z);
        double top = floorY + 1;
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        List<BlockPos> cleared = clearColumn(fallLevel, floor, (int) Math.ceil(DROP) + 3);
        GameTestTimeStops.Held foreign = null;
        PacketMover mover = new PacketMover(helper,
                new Vec3(x, (way == GravityReturn.DIMENSION_CHANGE ? helper.absolutePos(BlockPos.ZERO).getY() + ABOVE_CELLS + 1 : top) + DROP, z));
        try {
            if (way == GravityReturn.FOREIGN_STOP_END) {
                grantTimeStopPower(helper, mover.player);
                foreign = GameTestTimeStops.hold(helper, mover.player.chunkPosition(), 1, 100);
                mover.player.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false));
            }
            else {
                startOwnStop(helper, state, mover.player);
            }
            helper.assertTrue(TimeStopTravel.gravityOff(mover.player), way + ": fixture has no stopped-time gravity");
            mover.player.fallDistance = 4.0F;
            mover.hover();
            helper.assertTrue(mover.player.fallDistance == 0, way + ": stopped time kept a fall distance");

            switch (way) {
                case STOP_END -> state.removeInstance(mover.player.getId());
                case TEMP_CANCEL -> state.removeInstance(mover.player.getId(), RemovalReason.SUSPENDED);
                case LEAVE_COVERAGE -> {
                    mover.moveTo(mover.player.position().add(0.2, 0, 0), false);
                    mover.moveTo(mover.player.position().add(0.2, 0, 0), false);
                    helper.assertTrue(Math.abs(mover.player.getX() - landX) < 1.0E-6
                                    && mover.player.chunkPosition().x != cell.x,
                            "Fixture: the mover did not steer out of the stop");
                }
                case LOSE_PERMISSION -> {
                    // in the stop with no permission he is one of its frozen: time, and gravity, resume for him with it
                    mover.player.removeEffect(ModStatusEffects.TIME_STOP);
                    helper.assertTrue(TimeStopState.shouldFreezeOnServer(mover.player),
                            "Fixture: losing the permission inside the stop did not freeze the mover");
                    state.removeInstance(mover.player.getId());
                }
                case FOREIGN_STOP_END -> foreign.release();
                case DIMENSION_CHANGE -> {
                    Vec3 arrival = new Vec3(x, top + DROP, z);
                    helper.assertTrue(mover.player.changeDimension(new DimensionTransition(fallLevel, arrival, Vec3.ZERO,
                                    0, 0, DimensionTransition.DO_NOTHING)) == mover.player && mover.player.level() == fallLevel,
                            "Fixture: the mover did not arrive in the Nether");
                    mover.acceptTeleport();
                }
            }
            helper.assertTrue(!TimeStopTravel.gravityOff(mover.player), way + ": gravity did not return");
            double resumeHeight = mover.player.getY();
            float counted = mover.fallTo(top);
            double expected = resumeHeight - top - LANDING_GAP;
            helper.assertTrue(Math.abs(counted - expected) < 1.0E-3,
                    way + ": the fall counted " + counted + " blocks, not the " + expected + " from where gravity returned "
                            + mover.trace);
            helper.assertTrue(mover.damageTaken() == FALL_DAMAGE,
                    way + ": the landing took " + mover.damageTaken() + " damage, not " + FALL_DAMAGE);
        }
        finally {
            state.removeInstance(mover.player.getId());
            mover.close();
            if (foreign != null) {
                foreign.release();
            }
            for (BlockPos pos : cleared) {
                fallLevel.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
        }
    }

    // the Nether's terrain is wherever the seed put it: an open shaft with a stone floor
    private static List<BlockPos> clearColumn(ServerLevel level, BlockPos floor, int height) {
        List<BlockPos> touched = new ArrayList<>();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        touched.add(floor);
        for (int dy = 1; dy <= height; dy++) {
            BlockPos pos = floor.above(dy);
            if (!level.getBlockState(pos).isAir()) {
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            touched.add(pos);
        }
        return touched;
    }

    private static void startOwnStop(GameTestHelper helper, TimeStopState state, ServerPlayer user) {
        user.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false));
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(user.getId(), 100, 100,
                user.chunkPosition(), 1, user.getId(), "time_stop_fall_resume_gametest")), "Fixture: could not stop time");
    }

    private static void grantTimeStopPower(GameTestHelper helper, ServerPlayer player) {
        StandPower power = PowerClass.STAND.attachGet(player);
        StandType stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
        helper.assertTrue(stand != null && StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                == StandPowerTransitions.Status.APPLIED, "Fixture could not give Star Platinum");
        power.setResolveLevel(4);
        UNLOCKS.forceUnlock(power, "time_stop");
    }

    /** A real server player moved only by its client's packets, as a connected player is. */
    private static final class PacketMover implements AutoCloseable {
        final ServerPlayer player;
        final List<Packet<?>> outbound = new ArrayList<>();
        private final EmbeddedChannel channel;
        private float healthBefore;

        PacketMover(GameTestHelper helper, Vec3 start) {
            ServerLevel level = helper.getLevel();
            GameProfile profile = new GameProfile(UUID.randomUUID(), "ts-fall-mock");
            player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {
                    outbound.add(packet);
                }
            };
            player.setPos(start);
            helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the falling player");
            player.setGameMode(GameType.SURVIVAL);
            reset(start);
        }

        void reset(Vec3 start) {
            player.setPos(start);
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.setHealth(player.getMaxHealth());
            player.invulnerableTime = 0;
            liftJoinProtection();
            player.connection.resetPosition();
            healthBefore = player.getHealth();
        }

        // a real player loses this join protection in its connection's first ticks
        private void liftJoinProtection() {
            try {
                Field spawnProtection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
                spawnProtection.setAccessible(true);
                spawnProtection.setInt(player, 0);
            }
            catch (ReflectiveOperationException error) {
                throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
            }
        }

        void moveTo(Vec3 target, boolean onGround) {
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(target.x, target.y, target.z, onGround));
        }

        void hover() {
            moveTo(player.position(), false);
            player.connection.tick();
        }

        /** Falls as a client does, one packet a tick, and lands; returns the fall the server had counted. */
        final List<String> trace = new ArrayList<>();

        float fallTo(double floorTop) {
            trace.clear();
            healthBefore = player.getHealth();
            player.invulnerableTime = 0;
            double y = player.getY();
            double velocity = 0;
            float counted = 0;
            for (int tick = 0; tick < 200; tick++) {
                velocity = (velocity - 0.08) * 0.98;
                y = Math.max(y + velocity, floorTop + LANDING_GAP);
                moveTo(new Vec3(player.getX(), y, player.getZ()), false);
                float afterPacket = player.fallDistance;
                player.connection.tick();
                counted = player.fallDistance;
                trace.add(String.format("y=%.3f pkt=%.3f tick=%.3f off=%s pos=%.3f", y, afterPacket, counted,
                        TimeStopTravel.gravityOff(player), player.getY()));
                if (y <= floorTop + LANDING_GAP) {
                    break;
                }
            }
            moveTo(new Vec3(player.getX(), floorTop, player.getZ()), true);
            return counted;
        }

        float damageTaken() {
            return healthBefore - player.getHealth();
        }

        void acceptTeleport() {
            for (int i = outbound.size() - 1; i >= 0; --i) {
                if (outbound.get(i) instanceof ClientboundPlayerPositionPacket packet) {
                    player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(packet.getId()));
                    liftJoinProtection();
                    return;
                }
            }
            throw new IllegalStateException("The dimension change sent no native teleport");
        }

        @Override public void close() {
            player.level().getData(ModDataAttachmentTypes.TIME_STOP.get()).removeInstance(player.getId());
            StandPower power = StandPower.get(player);
            if (power != null && power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            player.discard();
            channel.finishAndReleaseAll();
        }
    }
}
