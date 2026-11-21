package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopVehicles;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopMovementPacketGameTests {
    private TimeStopMovementPacketGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void frozenPlayerPacketsCannotMoveThePlayerBeforeThaw(GameTestHelper helper) {
        TimeStopState state = state(helper);
        try (PacketPlayer caster = new PacketPlayer(helper, 1);
                PacketPlayer observer = new PacketPlayer(helper, 1)) {
            observer.player.setPos(caster.player.position().add(0, 2, 0));
            observer.player.connection.resetPosition();
            start(helper, state, caster.player);
            try {
                helper.assertTrue(state.interruptTickEarly(observer.player), "Fixture: observer must be frozen");
                Vec3 anchor = observer.player.position();
                Vec3 knownMovement = observer.player.getKnownMovement();
                Vec3 target = anchor.add(0, 0.25, 0);
                observer.moveTo(target);
                helper.assertTrue(observer.player.position().equals(anchor)
                                && observer.player.getKnownMovement().equals(knownMovement),
                        "The native player handler accepted motion for a frozen observer");

                state.removeInstance(caster.player.getId());
                helper.assertTrue(observer.player.position().equals(anchor), "Frozen packets changed the thaw anchor");
                observer.moveTo(target);
                helper.assertTrue(observer.player.position().equals(target),
                        "The observer could not use native player movement again after thaw");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void ordinaryAirPacketsShareOneDisplacementBudget(GameTestHelper helper) {
        TimeStopState state = state(helper);
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            start(helper, state, caster.player);
            try {
                Vec3 initial = caster.player.position();
                Vec3 legal = initial.add(0.04, 0.25, 0);
                caster.moveTo(initial.add(0, 0.125, 0));
                caster.moveTo(legal);
                helper.assertTrue(caster.player.position().equals(legal),
                        "Legal ascent and horizontal steering did not reach the native handler");

                caster.outbound.clear();
                caster.moveTo(legal.add(0, 0.125, 0));
                helper.assertTrue(caster.player.position().equals(legal)
                                && caster.outbound.stream().anyMatch(ClientboundPlayerPositionPacket.class::isInstance),
                        "The native player handler accepted total ascent above the stopped-time budget");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void flyingCheckResumesOnStopExitWithoutAnotherMovePacket(GameTestHelper helper) {
        TimeStopState state = state(helper);
        helper.assertFalse(helper.getLevel().getServer().isFlightAllowed(), "Fixture: the server must forbid flight");
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            start(helper, state, caster.player);
            try {
                Vec3 target = caster.player.position().add(0, 0.25, 0);
                caster.moveTo(target);
                helper.assertTrue(caster.player.position().equals(target), "Fixture: the legal rise was refused");
                caster.player.connection.tick();
                helper.assertTrue(caster.floatingTicks() == 0, "The active segment counted legal hover as flight");

                state.removeInstance(caster.player.getId());
                caster.player.connection.tick();
                helper.assertTrue(caster.floatingTicks() == 1,
                        "Native flight checking did not restart with fresh grace after the last stop ended");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void vehiclePacketsRespectDefaultAndOptInVehicleModes(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<TimeStopVehicles.Mode> setting = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Time Stop", "ownerVehicleMode"));
        TimeStopVehicles.Mode previous = setting.get();
        ServerLevel level = helper.getLevel();
        TimeStopState state = state(helper);
        Boat boat = EntityType.BOAT.create(level);
        ServerPlayer rider = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "TimeBoatMock"),
                ClientInformation.createDefault());
        try (PacketPlayer driver = new PacketPlayer(helper, 1, rider)) {
            boat.setPos(driver.player.position());
            helper.assertTrue(level.addFreshEntity(boat), "Fixture: could not add the boat");
            helper.assertTrue(driver.player.startRiding(boat, true) && boat.getControllingPassenger() == driver.player,
                    "Fixture: passenger must directly control the boat");
            driver.acknowledgeTeleport();
            driver.player.connection.tick();
            setting.set(TimeStopVehicles.Mode.DONOR_SPECIALS);
            start(helper, state, driver.player);
            try {
                helper.assertTrue(state.interruptTickEarly(boat), "Fixture: the default boat must be frozen");
                Vec3 anchor = boat.position();
                Vec3 riderPosition = driver.player.position();
                Vec3 target = anchor.add(0.25, 0, 0);
                ServerboundMoveVehiclePacket move = vehicleMove(target);
                driver.outbound.clear();
                driver.player.connection.handleMoveVehicle(move);
                helper.assertTrue(boat.position().equals(anchor) && driver.player.position().equals(riderPosition)
                                && driver.outbound.stream().anyMatch(ClientboundMoveVehiclePacket.class::isInstance),
                        "The native vehicle handler failed to hold and correct the frozen boat");

                setting.set(TimeStopVehicles.Mode.CONTROLLED_MOUNTS);
                helper.assertFalse(state.shouldFreeze(boat), "Fixture: the opt-in boat must be mobile");
                driver.player.connection.handleMoveVehicle(move);
                helper.assertTrue(boat.position().equals(target) && driver.player.getX() > riderPosition.x,
                        "Opt-in control did not restore native vehicle and rider movement");
            }
            finally {
                state.removeInstance(driver.player.getId());
            }
        }
        finally {
            setting.set(previous);
            boat.discard();
        }
        helper.succeed();
    }

    private static ServerboundMoveVehiclePacket vehicleMove(Vec3 target) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeDouble(target.x);
            buf.writeDouble(target.y);
            buf.writeDouble(target.z);
            buf.writeFloat(0);
            buf.writeFloat(0);
            return ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buf);
        }
        finally {
            buf.release();
        }
    }

    private static TimeStopState state(GameTestHelper helper) {
        return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
    }

    private static void start(GameTestHelper helper, TimeStopState state, ServerPlayer user) {
        user.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false));
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(user.getId(), 100, 100,
                user.chunkPosition(), 1, user.getId(), "time_stop_packet_gametest")), "Fixture: could not stop time");
    }

    private static final class PacketPlayer implements AutoCloseable {
        final ServerPlayer player;
        final List<Packet<?>> outbound = new ArrayList<>();
        private final EmbeddedChannel channel;

        PacketPlayer(GameTestHelper helper, int x) {
            this(helper, x, new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TimePacketMock")));
        }

        PacketPlayer(GameTestHelper helper, int x, ServerPlayer player) {
            ServerLevel level = helper.getLevel();
            this.player = player;
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 6, 1))));
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {
                    outbound.add(packet);
                }
            };
            helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the packet player");
        }

        void moveTo(Vec3 target) {
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(target.x, target.y, target.z, false));
        }

        void acknowledgeTeleport() {
            for (int i = outbound.size() - 1; i >= 0; --i) {
                if (outbound.get(i) instanceof ClientboundPlayerPositionPacket packet) {
                    player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(packet.getId()));
                    return;
                }
            }
            throw new IllegalStateException("Mounting did not send a native teleport");
        }

        int floatingTicks() {
            try {
                var field = ServerGamePacketListenerImpl.class.getDeclaredField("aboveGroundTickCount");
                field.setAccessible(true);
                return field.getInt(player.connection);
            }
            catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not inspect the native flight counter", exception);
            }
        }

        @Override public void close() {
            player.discard();
            channel.finishAndReleaseAll();
        }
    }
}
