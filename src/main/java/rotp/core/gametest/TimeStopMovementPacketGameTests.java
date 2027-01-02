package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.subsystems.timestop.TimeStopTravel.LandingCollisionAccess;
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
                Vec3 legal = initial.add(0.04, 0.50, 0);
                caster.moveTo(initial.add(0, 0.125, 0));
                caster.moveTo(initial.add(0.04, 0.25, 0));
                caster.moveTo(initial.add(0.04, 0.375, 0));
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
    public static void ordinaryAirPredictionBatchesAcceptTwoStepsAndRejectMore(GameTestHelper helper) {
        TimeStopState state = state(helper);
        for (double verticalStep : new double[] { 0.25, -0.25 }) {
            try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
                start(helper, state, caster.player);
                try {
                    Vec3 initial = caster.player.position();
                    Vec3 first = initial.add(0.04, verticalStep, 0);
                    Vec3 second = first.add(0.04, verticalStep, 0);
                    caster.moveTo(first);
                    caster.moveTo(second);
                    helper.assertTrue(caster.player.position().equals(second) && !caster.sentPositionCorrection(),
                            "Two legal prediction steps in one server tick must converge without correction");

                    caster.moveTo(second);
                    caster.moveTo(second.add(0, verticalStep, 0));
                    helper.assertTrue(caster.player.position().equals(second) && caster.sentPositionCorrection(),
                            "Another movement packet must not add to the two-step server allowance");
                }
                finally {
                    state.removeInstance(caster.player.getId());
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void stoppedTimeEndsBetweenBatchedAirPackets(GameTestHelper helper) {
        TimeStopState state = state(helper);
        helper.assertFalse(helper.getLevel().getServer().isFlightAllowed(), "Fixture: the server must forbid flight");
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            start(helper, state, caster.player);
            try {
                Vec3 first = caster.player.position().add(0, 0.25, 0);
                caster.moveTo(first);
                helper.assertTrue(caster.player.position().equals(first), "Fixture: the stopped-time packet was refused");

                state.removeInstance(caster.player.getId());
                Vec3 ordinary = first.add(0, 0.75, 0);
                caster.moveTo(ordinary);
                helper.assertTrue(caster.player.position().equals(ordinary) && !caster.sentPositionCorrection(),
                        "The stopped-time allowance constrained a packet processed after the stop ended");
                caster.player.connection.tick();
                helper.assertTrue(caster.floatingTicks() == 1,
                        "A later packet in the batch inherited the ended segment's floating exception");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void groundedPacketsCannotSkipTheAirBudget(GameTestHelper helper) {
        BlockPos floor = transitionFloor(helper);
        TimeStopState state = state(helper);
        helper.setBlock(floor, Blocks.STONE);
        try {
            for (Vec3 overLimit : List.of(new Vec3(0, 1, 0), new Vec3(0.25, -1, 0), new Vec3(0.5, 0, 0))) {
                try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
                    Vec3 origin = caster.landOn(helper, floor, 0.65);
                    start(helper, state, caster.player);
                    try {
                        caster.moveTo(origin.add(overLimit), overLimit.y == 0);
                        helper.assertTrue(caster.player.position().equals(origin) && caster.sentPositionCorrection(),
                                "Ground support at the origin admitted an over-limit takeoff or ledge drop");
                    }
                    finally {
                        state.removeInstance(caster.player.getId());
                    }
                }
            }
        }
        finally {
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void groundedStepAndNativeJumpPreserveTheRemainingAirBudget(GameTestHelper helper) {
        BlockPos floor = transitionFloor(helper);
        BlockPos slab = floor.east().above();
        TimeStopState state = state(helper);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(slab.below(), Blocks.STONE);
        helper.setBlock(slab, Blocks.STONE_SLAB);
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            Vec3 origin = caster.landOn(helper, floor, 0);
            start(helper, state, caster.player);
            try {
                Vec3 ground = origin.add(0.2, 0, 0);
                caster.moveTo(ground, true);
                helper.assertTrue(caster.player.position().equals(ground) && caster.player.onGround(),
                        "The grounded movement packet was not accepted with native support");

                Vec3 step = ground.add(0.4, 0.5, 0);
                caster.moveTo(step, true);
                helper.assertTrue(caster.player.position().equals(step) && caster.player.onGround()
                                && caster.player.isSupportedBy(helper.absolutePos(slab)),
                        "The native move handler did not accept the supported slab step");

                double nativeJump = (float) caster.player.getAttributeValue(Attributes.JUMP_STRENGTH);
                Vec3 takeoff = step.add(0, nativeJump, 0);
                caster.moveTo(takeoff);
                helper.assertTrue(caster.player.position().equals(takeoff) && !caster.player.onGround(),
                        "The stopped-time admission check rejected a native jump from support");

                Vec3 hover = takeoff.add(0, 0.25, 0);
                caster.moveTo(hover);
                helper.assertTrue(caster.player.position().equals(hover) && !caster.sentPositionCorrection(),
                        "The native ground-to-air transition did not retain the second prediction step");

                caster.moveTo(hover.add(0, 0.25, 0));
                helper.assertTrue(caster.player.position().equals(hover) && caster.sentPositionCorrection(),
                        "The native takeoff did not spend the stopped-time air allowance");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        finally {
            helper.setBlock(slab, Blocks.AIR);
            helper.setBlock(slab.below(), Blocks.AIR);
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void ordinaryAirLandingStepsConvergeThroughNativePackets(GameTestHelper helper) {
        BlockPos floor = transitionFloor(helper);
        BlockPos step = floor.east().above();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(floor)).add(5.0 / 32, 1 + 1.0 / 64, 0);
        TimeStopState state = state(helper);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(step.below(), Blocks.STONE);
        try {
            for (BlockState surface : List.of(Blocks.STONE_SLAB.defaultBlockState(),
                    Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5),
                    Blocks.WHITE_CARPET.defaultBlockState())) {
                helper.setBlock(step, surface);
                Vec3 landing = predictAirLandingStep(helper, state, origin, step, surface);
                if (surface.is(Blocks.STONE_SLAB)) {
                    assertFreeAirRejectsLandingLift(helper, state, origin, landing.subtract(origin));
                }
                try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
                    caster.player.setPos(origin.add(0, TimeStopTravel.VERTICAL_SPEED, 0));
                    caster.player.connection.resetPosition();
                    start(helper, state, caster.player);
                    try {
                        caster.moveTo(origin);
                        helper.assertTrue(caster.player.position().equals(origin) && !caster.player.onGround()
                                        && !caster.sentPositionCorrection(),
                                "Fixture: the first descent did not reach the unsupported start");
                        caster.moveTo(landing, true);
                        helper.assertTrue(caster.player.position().equals(landing) && !caster.sentPositionCorrection()
                                        && caster.player.onGround() && caster.player.isSupportedBy(helper.absolutePos(step)),
                                "Native packet handling corrected the predicted landing step onto " + surface);
                        if (landing.y - origin.y > TimeStopTravel.VERTICAL_SPEED) {
                            caster.moveTo(landing.add(0, TimeStopTravel.VERTICAL_SPEED, 0));
                            helper.assertTrue(caster.player.position().equals(landing) && caster.sentPositionCorrection(),
                                    "The landing step did not spend its descending air allowance on " + surface);
                        }
                    }
                    finally {
                        state.removeInstance(caster.player.getId());
                    }
                }
            }
        }
        finally {
            helper.setBlock(step, Blocks.AIR);
            helper.setBlock(step.below(), Blocks.AIR);
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    private static Vec3 predictAirLandingStep(GameTestHelper helper, TimeStopState state, Vec3 origin, BlockPos step,
            BlockState surface) {
        Player local = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        local.setPos(origin);
        try {
            start(helper, state, local);
            helper.assertTrue(local.isControlledByLocalInstance() && TimeStopTravel.canHover(local)
                            && TimeStopTravel.gravityOff(local),
                    "Fixture: prediction must start in locally controlled stopped-time air travel");
            local.setShiftKeyDown(true);
            local.setDeltaMovement(0.08, 0, 0);
            local.travel(new Vec3(1, 0, 0));
            double height = surface.is(Blocks.WHITE_CARPET) ? 1.0 / 16 : 0.5;
            helper.assertTrue(local.onGround() && local.isSupportedBy(helper.absolutePos(step)) && local.getX() > origin.x
                            && Math.abs(local.getY() - helper.absolutePos(step).getY() - height) < 1.0E-5,
                    "Fixture: descending native travel did not step onto " + surface);
            return local.position();
        }
        finally {
            state.removeInstance(local.getId());
            local.discard();
        }
    }

    @GameTest(template = "empty")
    public static void landingProbeDoesNotConsumeAnArmedKnockbackImpact(GameTestHelper helper) {
        BlockPos floor = new BlockPos(1, 5, 1);
        helper.setBlock(floor, Blocks.STONE);
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(floor)).add(0, 1.5, 0);
            caster.player.setPos(origin);
            Vec3 request = new Vec3(0, -0.6, 0);
            int[] impacts = {0};
            caster.player.setData(ModDataAttachmentTypes.KB_IMPACT, new KnockbackCollisionImpact(caster.player) {
                @Override
                public boolean collideBreakBlocks(Vec3 requested, Vec3 clipped, Level level) {
                    impacts[0]++;
                    return false;
                }
            }.onPunchSetKnockbackImpact(request, null));
            Vec3 clipped = ((LandingCollisionAccess) caster.player).jojo_ripples$probeLandingCollision(request);
            helper.assertTrue(clipped.y > request.y && caster.player.position().equals(origin),
                    "Fixture did not probe a real supported collision without moving");
            helper.assertTrue(impacts[0] == 0, "An admission-only collision replay invoked the knockback impact hook");
            caster.player.move(MoverType.SELF, request);
            helper.assertTrue(impacts[0] == 1, "Actual native movement did not invoke the knockback impact hook");
        }
        finally {
            helper.setBlock(floor, Blocks.AIR);
        }
        helper.succeed();
    }

    private static void assertFreeAirRejectsLandingLift(GameTestHelper helper, TimeStopState state, Vec3 origin, Vec3 lift) {
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            Vec3 freeAir = origin.add(0, 2, 0);
            caster.player.setPos(freeAir);
            caster.player.connection.resetPosition();
            start(helper, state, caster.player);
            try {
                caster.moveTo(freeAir.add(lift), true);
                helper.assertTrue(caster.player.position().equals(freeAir) && caster.sentPositionCorrection(),
                        "The slab landing's displacement and ground flag were accepted in open air");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void nativeLedgeDeparturePreservesHoverAndAirBudget(GameTestHelper helper) {
        BlockPos floor = transitionFloor(helper);
        TimeStopState state = state(helper);
        helper.setBlock(floor, Blocks.STONE);
        try (PacketPlayer caster = new PacketPlayer(helper, 1)) {
            Vec3 origin = caster.landOn(helper, floor, 0.65);
            start(helper, state, caster.player);
            try {
                Vec3 ledge = origin.add(0.25, -1.0E-6, 0);
                caster.moveTo(ledge);
                helper.assertTrue(caster.player.position().equals(ledge) && !caster.player.onGround(),
                        "A normal movement packet could not leave the ledge at its original height");

                Vec3 hover = ledge.add(0, -0.25, 0);
                caster.moveTo(hover);
                helper.assertTrue(caster.player.position().equals(hover) && !caster.sentPositionCorrection(),
                        "The first hover control packet after walking off a ledge was refused");

                caster.moveTo(hover.add(0, -0.5, 0));
                helper.assertTrue(caster.player.position().equals(hover) && caster.sentPositionCorrection(),
                        "An over-budget drop was accepted after leaving the ledge");
            }
            finally {
                state.removeInstance(caster.player.getId());
            }
        }
        finally {
            helper.setBlock(floor, Blocks.AIR);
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
                driver.outbound.clear();
                driver.player.connection.handleMoveVehicle(vehicleMove(anchor));
                helper.assertTrue(boat.position().equals(anchor)
                                && driver.outbound.stream().noneMatch(ClientboundMoveVehiclePacket.class::isInstance),
                        "A client that has the frozen boat in its place was corrected, and answers each correction with another move");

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

    private static BlockPos transitionFloor(GameTestHelper helper) {
        BlockPos floor = new BlockPos(1, 5, 1);
        // A one-chunk stop must contain both the platform and its east edge.
        return (helper.absolutePos(floor).getX() & 15) == 15 ? floor.west() : floor;
    }

    private static void start(GameTestHelper helper, TimeStopState state, Player user) {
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
            moveTo(target, false);
        }

        void moveTo(Vec3 target, boolean onGround) {
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(target.x, target.y, target.z, onGround));
        }

        Vec3 landOn(GameTestHelper helper, BlockPos floor, double xOffset) {
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(floor)).add(xOffset, 1.25, 0));
            player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
            player.connection.resetPosition();
            helper.assertTrue(player.onGround() && player.isSupportedBy(helper.absolutePos(floor)),
                    "Fixture: native collision did not establish floor support");
            return player.position();
        }

        boolean sentPositionCorrection() {
            return outbound.stream().anyMatch(ClientboundPlayerPositionPacket.class::isInstance);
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
