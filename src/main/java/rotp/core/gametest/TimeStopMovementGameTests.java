package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopMovementGameTests {

    private TimeStopMovementGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void casterHoversRisesDescendsAndSteers(GameTestHelper helper) {
        Player caster = mockPlayer(helper, false);
        TimeStopState state = state(helper);
        beginStop(helper, caster, state);
        try {
            double height = caster.getY();
            caster.setDeltaMovement(0, -0.35, 0);
            step(caster, false, false, Vec3.ZERO);
            helper.assertTrue(Math.abs(caster.getY() - height) < 1.0E-5, "Caster fell while hovering");

            caster.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.16);
            double beforeZ = caster.getZ();
            step(caster, true, false, new Vec3(0, 0, 1));
            helper.assertTrue(caster.getY() > height && Math.abs(caster.getZ() - beforeZ - 0.04) < 1.0E-5,
                    "Jump or the stopped-time lateral acceleration did not match the travel rule");

            double raised = caster.getY();
            step(caster, false, true, Vec3.ZERO);
            helper.assertTrue(caster.getY() < raised, "Sneak did not descend");
        }
        finally {
            state.removeInstance(caster.getId());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void gravityAndFallDamageResumeAfterStopCoverageAndPermissionEnd(GameTestHelper helper) {
        Player caster = mockPlayer(helper, false);
        TimeStopState state = state(helper);
        beginStop(helper, caster, state);
        try {
            Vec3 inside = caster.position();
            caster.fallDistance = 8;
            step(caster, false, true, Vec3.ZERO);
            helper.assertTrue(caster.fallDistance == 0, "Stopped-time descent kept fall distance");
            float health = caster.getHealth();
            caster.causeFallDamage(8, 1, caster.damageSources().fall());
            helper.assertTrue(caster.getHealth() == health, "An eligible caster took fall damage during Time Stop");

            caster.setPos(inside.add(32, 0, 0));
            assertGravity(helper, caster, "leaving coverage");
            caster.setPos(inside);

            caster.removeEffect(ModStatusEffects.TIME_STOP);
            assertGravity(helper, caster, "losing movement permission");
            caster.addEffect(permission());
        }
        finally {
            state.removeInstance(caster.getId());
        }
        assertGravity(helper, caster, "ending the segment");
        float health = caster.getHealth();
        caster.causeFallDamage(8, 1, caster.damageSources().fall());
        helper.assertTrue(caster.getHealth() < health, "Ordinary fall damage stayed disabled");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void anotherStopperKeepsControlButAnObserverDoesNot(GameTestHelper helper) {
        Player first = mockPlayer(helper, false);
        Player second = mockPlayer(helper, false);
        Player observer = mockPlayer(helper, false);
        Player creative = mockPlayer(helper, true);
        TimeStopState state = state(helper);
        beginStop(helper, first, state);
        try {
            beginStop(helper, second, state);
            double height = second.getY();
            step(second, true, false, Vec3.ZERO);
            helper.assertTrue(second.getY() > height, "Other live time stopper could not rise in overlapping coverage");
            assertGravity(helper, observer, "observer eligibility");
            beginStop(helper, creative, state);
            assertGravity(helper, creative, "ordinary creative travel");
        }
        finally {
            state.removeInstance(creative.getId());
            state.removeInstance(second.getId());
            state.removeInstance(first.getId());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void floatingExceptionUsesOnlyTheCurrentActorTickAndSegment(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer caster = packetPlayer(helper, "time-travel-mock");
        ServerPlayer observer = packetPlayer(helper, "time-viewer-mock");
        TimeStopState state = state(helper);
        beginStop(helper, caster, state);
        try {
            TimeStopTravel.MovePermit permit = TimeStopTravel.beginMove(caster);
            helper.assertTrue(permit != null && permit.appliesTo(caster), "Live caster did not get a floating permit");
            helper.assertTrue(!permit.appliesTo(observer) && TimeStopTravel.beginMove(observer) == null,
                    "Frozen observer got the caster's floating permit");
            TimeStopTravel.MovePermit olderTick = new TimeStopTravel.MovePermit(caster, level, permit.tick() - 1, permit.segment());
            helper.assertTrue(!olderTick.appliesTo(caster), "The previous tick's floating permit still works");

            Vec3 observerPosition = observer.position();
            caster.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    caster.getX(), caster.getY() + 0.25, caster.getZ(), false));
            observer.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(
                    observer.getX(), observer.getY() + 0.25, observer.getZ(), false));
            helper.assertTrue(!isFloating(caster) && observer.position().equals(observerPosition),
                    "The caster must bypass the floating check and the frozen observer must stay put");

            TimeStopState.Instance first = state.getInstance(caster.getId()).orElseThrow();
            state.removeInstance(first.id());
            beginStop(helper, caster, state);
            helper.assertTrue(!permit.appliesTo(caster), "A same-tick re-entry reused the previous segment's floating permit");
            TimeStopTravel.MovePermit next = TimeStopTravel.beginMove(caster);
            helper.assertTrue(next != null && next.appliesTo(caster), "New segment has no floating permit");
            caster.removeEffect(ModStatusEffects.TIME_STOP);
            helper.assertTrue(!next.appliesTo(caster), "Permission loss left a live floating permit");
        }
        finally {
            state.removeInstance(caster.getId());
            caster.discard();
            observer.discard();
        }
        helper.succeed();
    }

    private static ServerPlayer packetPlayer(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        BlockPos pos = helper.absolutePos(new BlockPos(1, 6, 1));
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        Connection channel = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(channel);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), channel, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> outgoing, PacketSendListener listener) {}
        };
        helper.assertTrue(level.addFreshEntity(player), "Could not track the motion mock");
        return player;
    }

    private static boolean isFloating(ServerPlayer player) {
        try {
            var field = ServerGamePacketListenerImpl.class.getDeclaredField("clientIsFloating");
            field.setAccessible(true);
            return field.getBoolean(player.connection);
        }
        catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not inspect the native floating probe", exception);
        }
    }

    private static void assertGravity(GameTestHelper helper, Player player, String reason) {
        player.setDeltaMovement(Vec3.ZERO);
        step(player, false, false, Vec3.ZERO);
        helper.assertTrue(player.getDeltaMovement().y < -0.01, "Gravity failed after " + reason);
    }

    private static void step(Player player, boolean jump, boolean sneak, Vec3 input) {
        player.setJumping(jump);
        player.setShiftKeyDown(sneak);
        player.travel(input);
    }

    private static Player mockPlayer(GameTestHelper helper, boolean creative) {
        Player player = new Player(helper.getLevel(), BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "MotionFixture")) {
            @Override public boolean isControlledByLocalInstance() { return true; }
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return creative; }
        };
        BlockPos pos = helper.absolutePos(new BlockPos(1, 6, 1));
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.setOnGround(false);
        return player;
    }

    private static TimeStopState state(GameTestHelper helper) {
        return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
    }

    private static MobEffectInstance permission() {
        return new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false);
    }

    private static void beginStop(GameTestHelper helper, Player user, TimeStopState state) {
        user.addEffect(permission());
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(user.getId(), 100, 100,
                user.chunkPosition(), 1, user.getId(), "time_stop_movement_test")), "Fixture could not add its stop");
    }
}
