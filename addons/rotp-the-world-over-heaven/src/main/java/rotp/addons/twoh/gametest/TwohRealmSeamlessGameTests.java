package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import rotp.addons.twoh.net.RealmFxPayload.CopyFrame;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.net.RealmSeamlessPayload.Before;
import rotp.addons.twoh.net.RealmSeamlessPayload.Ready;
import rotp.addons.twoh.realm.RealmRadius;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmSeamlessGameTests {
    private static final int TIMEOUT = 380;
    private static final int D17_CANCEL_OBSERVATION_TICKS = 201;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Vec3 ENTRY_MOTION = new Vec3(0.25, -0.125, 0.375);
    private static final Vec3 RETURN_MOTION = new Vec3(-0.375, 0.25, -0.125);

    private TwohRealmSeamlessGameTests() {}

    @GameTest(template = "empty", batch = "twoh_a63_copy_before_travel", timeoutTicks = TIMEOUT)
    public static void a63RealityCopyFinishesBeforeNativeTravel(GameTestHelper helper) throws IOException {
        var scene = new CopyScene(helper);
        var upperMarker = new BlockPos(0, 6, 3);
        var upperLight = new BlockPos(0, 6, 0);
        scene.setSource(upperMarker, Blocks.COPPER_BLOCK.defaultBlockState());
        scene.setSource(upperLight, Blocks.AIR.defaultBlockState());
        var caster = scene.caster;
        var pig = scene.groupPig();
        var origin = caster.position();
        var start = scene.start();
        var expectedArrival = Vec3.atLowerCornerOf(start.arenaCenter())
                .add(origin.subtract(Vec3.atLowerCornerOf(start.sourceCenter())));
        var travelChecks = new ArrayList<CopyTravel>();
        scene.watch(event -> {
            if (event.getEntity() != caster || !event.getDimension().equals(scene.heaven.dimension())) return;
            var marker = scene.heaven.getBlockState(start.arenaCenter().offset(upperMarker));
            var lightPos = start.arenaCenter().offset(upperLight);
            var light = scene.heaven.getBlockState(lightPos);
            var frame = TwohRealm.realityCopyProgress(caster).orElse(null);
            travelChecks.add(new CopyTravel(caster.level() == scene.source, pig.position().subtract(caster.position()),
                    frame, marker, light,
                    light.getLightEmission(scene.heaven, lightPos)));
        });
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(caster.level() == scene.heaven, "A63_COPY_NEVER_TRANSFERRED"))
                .thenExecute(() -> {
                    helper.assertValueEqual(travelChecks.size(), 1, "A63_COPY_NATIVE_TRAVEL_COUNT");
                    var travel = travelChecks.getFirst();
                    helper.assertTrue(travel.atSource(), "A63_COPY_TRAVEL_WITNESS_WRONG_LEVEL");
                    var frame = travel.frame();
                    helper.assertTrue(frame != null && frame.sessionId().equals(start.sessionId())
                                    && frame.phase() == CopyPhase.COMPLETE && frame.processed() == start.total()
                                    && frame.total() == start.total() && frame.openedTicks() == -1,
                            "A63_COPY_INCOMPLETE_AT_NATIVE_TRAVEL " + frame);
                    helper.assertValueEqual(travel.marker(), Blocks.COPPER_BLOCK.defaultBlockState(),
                            "A63_COPY_UPPER_GEOMETRY_AT_NATIVE_TRAVEL");
                    helper.assertTrue(travel.light().is(Blocks.LIGHT) && travel.light().getValue(LightBlock.LEVEL) == 12
                                    && travel.emission() == 12, "A63_COPY_UPPER_LIGHT_AT_NATIVE_TRAVEL " + travel.light());
                    assertVec(helper, caster.position(), expectedArrival, "A63_COPY_FRACTIONAL_ARRIVAL");
                    helper.assertValueEqual(scene.pigJoins.size(), 1, "A63_COPY_GROUP_NATIVE_JOIN_COUNT");
                    var pigArrival = scene.pigJoins.getFirst();
                    helper.assertTrue(pigArrival.entity().level() == scene.heaven && pigArrival.entity().isAddedToLevel()
                                    && pig.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                            "A63_COPY_GROUP_PIG_DID_NOT_CHANGE_DIMENSION");
                    assertVec(helper, pigArrival.position(), expectedArrival.add(travel.pigOffset()),
                            "A63_COPY_GROUP_RELATIVE_ARRIVAL");
                    helper.assertTrue(RealmService.back(caster), "A63_COPY_COULD_NOT_RETURN");
                    helper.assertTrue(caster.level() == scene.source, "A63_COPY_RETURN_WRONG_LEVEL");
                    assertVec(helper, caster.position(), origin, "A63_COPY_FRACTIONAL_RETURN");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_living_motion", timeoutTicks = TIMEOUT)
    public static void a63LivingRoundTripPreservesPoseAndVelocity(GameTestHelper helper) throws IOException {
        var source = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(source);
        var caster = new TwohMockPlayer(helper);
        caster.setPos(origin(helper));
        caster.setNoGravity(true);
        source.addNewPlayer(caster);
        var pigPosition = new Vec3(2.375, 6.625, -1.125);
        source.getChunkAt(BlockPos.containing(helper.absoluteVec(pigPosition)));
        var original = helper.spawnWithNoFreeWill(EntityType.PIG, pigPosition);
        original.setNoGravity(true);
        Vec3 origin = original.position();
        List<Entity> representations = new ArrayList<>();
        representations.add(original);
        Consumer<EntityJoinLevelEvent> witness = event -> {
            if (original.getUUID().equals(event.getEntity().getUUID())) representations.add(event.getEntity());
        };
        NeoForge.EVENT_BUS.addListener(witness);
        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 30) && caster.level() == heaven,
                    "A63_LIVING_COULD_NOT_OPEN_REALM");
            Vec3 destination = caster.position().add(2.25, 3.375, -1.5);
            original.setYRot(61);
            original.setXRot(-23);
            original.setDeltaMovement(ENTRY_MOTION);
            var arrived = RealmService.admitSummonedTrace(caster, original, destination);
            helper.assertTrue(arrived instanceof Pig && arrived.level() == heaven && arrived.isAddedToLevel()
                            && arrived.getUUID().equals(original.getUUID()) && original.isRemoved(),
                    "A63_LIVING_ENTER_DID_NOT_RECREATE_NATIVE_PIG");
            assertMotion(helper, arrived, destination, 61, -23, ENTRY_MOTION, "A63_LIVING_ENTER");

            arrived.setYRot(-77);
            arrived.setXRot(32);
            arrived.setDeltaMovement(RETURN_MOTION);
            helper.assertTrue(RealmService.back(caster), "A63_LIVING_COULD_NOT_RETURN");
            helper.assertValueEqual(representations.size(), 3, "A63_LIVING_DIMENSION_JOIN_COUNT");
            var returned = representations.getLast();
            helper.assertTrue(returned instanceof Pig && returned.level() == source && returned.isAddedToLevel()
                            && arrived.isRemoved(), "A63_LIVING_RETURN_DID_NOT_RECREATE_NATIVE_PIG");
            assertMotion(helper, returned, origin, -77, 32, RETURN_MOTION, "A63_LIVING_RETURN");
        } finally {
            try {
                if (caster.level() == heaven) RealmService.back(caster);
            } finally {
                NeoForge.EVENT_BUS.unregister(witness);
                representations.stream().filter(entity -> !entity.isRemoved()).forEach(Entity::discard);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_native_wire", timeoutTicks = TIMEOUT)
    public static void a63NativeRealmWireSendsNearChunksBeforeReady(GameTestHelper helper) throws IOException {
        verifyNativeWire(helper, true);
    }

    @GameTest(template = "empty", batch = "twoh_a63_partial_negotiation", timeoutTicks = TIMEOUT)
    public static void a63NativeRealmWireWithOnlyBeforeChannel(GameTestHelper helper) throws IOException {
        verifyNativeWire(helper, false);
    }

    @GameTest(template = "empty", batch = "twoh_a63_return_commands", timeoutTicks = 20000)
    public static void a63CommandsStillResolveThePlayerAfterReturn(GameTestHelper helper) throws IOException {
        var origin = helper.getLevel();
        var server = origin.getServer();
        var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        var heaven = TwohRealmGameTests.heavenLevel(origin);
        var wire = new NativePlayer(helper, true);
        var player = wire.player;
        helper.assertTrue(RealmRadius.setPreference(player, RealmRadius.snapshot(player).minRadius()),
                "A63_COMMAND_FIXTURE_RADIUS");
        Vec3 position = player.position();
        verifyCommands(helper, player, origin, "login");
        helper.assertTrue(player.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 96, 0.5),
                Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == player, "A63_COMMAND_VANILLA_OUTBOUND");
        verifyCommands(helper, player, nether, "ordinary outbound");
        helper.assertTrue(player.changeDimension(new DimensionTransition(origin, position, Vec3.ZERO, 0, 0,
                DimensionTransition.DO_NOTHING)) == player, "A63_COMMAND_VANILLA_RETURN");
        verifyCommands(helper, player, origin, "ordinary return");
        wire.resetTrace();

        var sequence = helper.startSequence()
                .thenExecute(() -> helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 30), "A63_COMMAND_OPEN"))
                .thenWaitUntil(() -> wire.awaitLanding(heaven))
                .thenExecute(() -> {
                    verifyCommands(helper, player, heaven, "A63 outbound");
                    wire.resetTrace();
                    helper.assertTrue(RealmService.back(player), "A63_COMMAND_RETURN");
                })
                .thenWaitUntil(() -> wire.awaitLanding(origin))
                .thenExecute(() -> verifyCommands(helper, player, origin, "A63 return"));

        for (String target : List.of("@s", player.getGameProfile().getName())) {
            sequence.thenExecute(() -> {
                wire.resetTrace();
                RealmArrivalFixtures.warmNextCast(player);
                helper.assertTrue(runPlayerCommand(helper, player, "twoh realm send " + target + " 30") == 1,
                        "A63_COMMAND_REALM_SEND " + target);
            }).thenWaitUntil(() -> helper.assertTrue(player.serverLevel() == heaven, "A63_COMMAND_SEND_PENDING " + target))
                    .thenExecute(() -> {
                wire.resetTrace();
                helper.assertTrue(runPlayerCommand(helper, player, "twoh realm back " + target) == 1
                        && player.level() == origin, "A63_COMMAND_REALM_BACK " + target);
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_h1d17_command", timeoutTicks = 3000)
    public static void h1d17RealmCommandDefersColdPreparation(GameTestHelper helper) throws IOException {
        var source = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(source);
        var wire = new NativePlayer(helper, true);
        var player = wire.player;
        helper.assertTrue(RealmRadius.setPreference(player, RealmRadius.snapshot(player).minRadius()),
                "H1-D17_FIXTURE_RADIUS");
        var samples = new ArrayList<RealmCommandTiming>();
        var centers = new HashSet<ChunkPos>();
        var server = source.getServer();

        Consumer<PlayerChangedDimensionEvent> moved = event -> {
            if (event.getEntity() == player && event.getTo().equals(heaven.dimension()) && !samples.isEmpty()) {
                samples.getLast().moved = ServerStamp.now(server);
            }
        };
        NeoForge.EVENT_BUS.addListener(moved);
        wire.atCleanup(() -> NeoForge.EVENT_BUS.unregister(moved));
        wire.channel.pipeline().addFirst(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet && !samples.isEmpty()) {
                    samples.getLast().observeOutbound(heaven, packet);
                }
                super.write(context, message, promise);
            }
        });

        var sequence = helper.startSequence().thenExecute(() -> {
            var started = ServerStamp.now(server);
            // These are the flags used by MinecraftServer.tickServer for periodic autosaves.
            boolean saved = server.saveEverything(true, false, false);
            var finished = ServerStamp.now(server);
            LOGGER.info("H1-D17 phase=autosave-control start_tick={} elapsed_ms={} elapsed_ticks={} saved={}",
                    started.tick(), finished.msSince(started), finished.tick() - started.tick(), saved);
        });
        for (int ordinal = 1; ordinal <= 3; ordinal++) {
            var timing = new RealmCommandTiming(ordinal);
            sequence.thenIdle(1).thenExecute(() -> {
                samples.add(timing);
                timing.send(helper, wire, heaven);
            }).thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven))).thenExecute(() -> {
                var center = timing.reportArrival(helper, wire, heaven);
                helper.assertTrue(centers.add(center), "H1-D17_REUSED_ARRIVAL_CELL sample=" + timing.ordinal);
                wire.resetTrace();
                var started = ServerStamp.now(server);
                int returned = runPlayerCommand(helper, player, "twoh realm back @s");
                var finished = ServerStamp.now(server);
                LOGGER.info("H1-D17 phase=back-callback sample={} start_tick={} elapsed_ms={} elapsed_ticks={} result={}",
                        timing.ordinal, started.tick(), finished.msSince(started), finished.tick() - started.tick(), returned);
                helper.assertTrue(returned == 1 && player.serverLevel() == source, "H1-D17_COMMAND_BACK");
            }).thenWaitUntil(() -> wire.awaitTransfer(source));
        }

        sequence.thenExecute(() -> {
            // Let the baseline finish every sample and the save control before rejecting its synchronous move.
            for (var timing : samples) timing.verifyDeferred(helper);
            wire.resetTrace();
            int accepted = runPlayerCommand(helper, player, "twoh realm send @s 30");
            int canceled = runPlayerCommand(helper, player, "twoh realm back @s");
            helper.assertTrue(accepted == 1 && canceled == 1 && player.serverLevel() == source,
                    "H1-D17_CANCEL_PENDING_COMMAND");
            helper.assertTrue(runPlayerCommand(helper, player, "twoh realm back @s") == 0,
                    "H1-D17_CANCELED_COMMAND_STILL_PENDING");
        }).thenIdle(1).thenExecuteFor(D17_CANCEL_OBSERVATION_TICKS, () -> {
            wire.drain();
            helper.assertTrue(player.serverLevel() == source && RealmService.ownSessionId(player).isEmpty(),
                    "H1-D17_CANCELED_COMMAND_MOVED");
        }).thenExecute(() -> {
            helper.assertTrue(wire.events(Before.class).isEmpty() && wire.events(Ready.class).isEmpty()
                            && wire.events(ClientboundRespawnPacket.class).isEmpty(),
                    "H1-D17_CANCELED_COMMAND_SENT_TRANSFER_PACKETS");
            LOGGER.info("H1-D17 phase=cancel-observation ticks={} transfer_packets=0", D17_CANCEL_OBSERVATION_TICKS);
        }).thenSucceed();
    }

    private static void verifyCommands(GameTestHelper helper, ServerPlayer player, ServerLevel world, String phase) {
        var list = world.getServer().getPlayerList();
        String name = player.getGameProfile().getName();
        var source = player.createCommandSourceStack();
        helper.assertTrue(list.getPlayer(player.getUUID()) == player && list.getPlayerByName(name) == player
                        && list.getPlayers().stream().filter(entry -> entry.getUUID().equals(player.getUUID())).count() == 1
                        && world.players().contains(player) && source.getEntity() == player && source.getLevel() == world,
                "A63_COMMAND_PLAYER_LOOKUP " + phase);
        for (String target : List.of("@s", name)) {
            long expectedBalance = TwohSoulEnergy.get(player) + 1;
            helper.assertTrue(runPlayerCommand(helper, player, "twoh soul set " + target + " " + expectedBalance) == 1
                            && TwohSoulEnergy.get(player) == expectedBalance,
                    "A63_COMMAND_PLAYER_ARGUMENT " + phase + " " + target);
            helper.assertTrue(runPlayerCommand(helper, player, "teleport " + target + " ~ ~ ~") == 1,
                    "A63_COMMAND_VANILLA_ARGUMENT " + phase + " " + target);
        }
        runPlayerCommand(helper, player, "time query gametime");
    }

    private static int runPlayerCommand(GameTestHelper helper, ServerPlayer player, String command) {
        var dispatcher = player.server.getCommands().getDispatcher();
        try {
            return dispatcher.execute(command, player.createCommandSourceStack().withPermission(2).withSuppressedOutput());
        } catch (CommandSyntaxException error) {
            helper.fail("A63_COMMAND_PARSE " + command + " at " + error.getCursor() + ": " + error.getMessage());
            return 0;
        }
    }
    @GameTest(template = "empty", batch = "twoh_a63_return_timeout", timeoutTicks = TIMEOUT)
    public static void a63TimedOutReturnKeepsThePlayerAndContinuesVanillaDelivery(GameTestHelper helper) throws IOException {
        var origin = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(origin);
        var wire = new NativePlayer(helper, true);
        var player = wire.player;
        helper.assertTrue(RealmRadius.setPreference(player, RealmRadius.snapshot(player).minRadius()),
                "A63_COMMAND_FIXTURE_RADIUS");
        var floor = BlockPos.containing(player.position()).below();
        var previous = origin.getBlockState(floor);
        origin.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        wire.atCleanup(() -> origin.setBlockAndUpdate(floor, previous));
        Vec3 home = new Vec3(player.getX(), floor.getY() + 1, player.getZ());
        player.connection.teleport(home.x, home.y, home.z, 0, 0);

        var unblock = new CompletableFuture<Void>();
        wire.atCleanup(() -> unblock.complete(null));
        helper.startSequence().thenExecute(() -> openArrival(helper, wire))
                .thenWaitUntil(() -> wire.awaitLanding(heaven)).thenExecute(() -> {
                    wire.resetTrace();
                    helper.assertTrue(RealmService.back(player) && player.serverLevel() == origin,
                            "A63_COMMAND_FALLBACK_RETURN");
                    var center = new ChunkPos(BlockPos.containing(home));
                    for (var holder : origin.getChunkSource().chunkMap.getChunks()) {
                        if (holder.getPos().equals(center)) {
                            holder.addSendDependency(unblock);
                            return;
                        }
                    }
                    helper.fail("A63_COMMAND_FALLBACK_HOME_HOLDER");
                }).thenWaitUntil(() -> wire.awaitReturnTimeout(origin))
                .thenExecute(() -> {
                    verifySafeHome(helper, player, origin, home, floor);
                    unblock.complete(null);
                }).thenWaitUntil(() -> wire.awaitLanding(origin))
                .thenExecute(() -> {
                    verifySafeHome(helper, player, origin, home, floor);
                    var transferId = wire.events(Before.class).getFirst().transferId();
                    helper.assertValueEqual(wire.events(Ready.class).stream()
                            .filter(ready -> ready.transferId().equals(transferId)).count(), 1L,
                            "A63_COMMAND_FALLBACK_DUPLICATE_TERMINAL");
                    verifyCommands(helper, player, origin, "A63 safe fallback");
                }).thenSucceed();
    }

    private static void verifySafeHome(GameTestHelper helper, ServerPlayer player, ServerLevel origin,
            Vec3 home, BlockPos floor) {
        helper.assertTrue(player.isAlive() && player.isAddedToLevel() && player.serverLevel() == origin
                        && origin.getChunkSource().getChunkNow(floor.getX() >> 4, floor.getZ() >> 4) != null
                        && origin.getBlockState(floor).is(Blocks.STONE)
                        && TwohRealm.ownSessionId(player).isEmpty(), "A63_COMMAND_FALLBACK_UNSAFE_HOME");
        assertVec(helper, player.position(), home, "A63_COMMAND_FALLBACK_HOME_POSITION");
    }

    @GameTest(template = "empty", batch = "twoh_a63_return_warms_chunks", timeoutTicks = TIMEOUT)
    public static void a63NormalReturnWaitsForPreparedChunks(GameTestHelper helper) throws IOException {
        var origin = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(origin);
        var wire = new NativePlayer(helper, true);
        var player = wire.player;
        var home = player.chunkPosition();
        var unblock = new CompletableFuture<Void>();
        wire.atCleanup(() -> unblock.complete(null));

        helper.startSequence().thenExecute(() -> openArrival(helper, wire))
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven))).thenExecute(() -> {
                    wire.verifyTransfer(heaven, true, Vec3.ZERO);
                    wire.resetTrace();
                    for (var holder : origin.getChunkSource().chunkMap.getChunks()) {
                        if (holder.getPos().equals(home)) {
                            holder.addSendDependency(unblock);
                            helper.assertTrue(RealmService.toggle(player), "A63_RETURN_PREP_START_CLOSE");
                            return;
                        }
                    }
                    helper.fail("A63_RETURN_PREP_NO_HOME_HOLDER");
                }).thenExecuteAfter(RealmService.END_TICKS + 3, () -> {
                    wire.drain();
                    helper.assertTrue(player.level() == heaven && wire.events(Before.class).isEmpty(),
                            "A63_RETURN_PREP_MOVED_BEFORE_HOME_READY");
                    unblock.complete(null);
                }).thenWaitUntil(() -> wire.awaitTransfer(origin))
                .thenExecute(() -> wire.verifyTransfer(origin, false, Vec3.ZERO))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_missing_pending", timeoutTicks = TIMEOUT)
    public static void a63ArrivalRestoresMissingNativeChunk(GameTestHelper helper) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var wire = new NativePlayer(helper, true);
        boolean[] dropped = {false};
        Consumer<ChunkWatchEvent.Watch> watch = event -> {
            if (arrivalCenter(event, wire, heaven) && !dropped[0]) {
                dropped[0] = true;
                wire.player.connection.chunkSender.dropChunk(wire.player, event.getPos());
            }
        };
        NeoForge.EVENT_BUS.addListener(watch);
        wire.atCleanup(() -> NeoForge.EVENT_BUS.unregister(watch));
        helper.startSequence().thenExecute(() -> openArrival(helper, wire))
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven))).thenExecute(() -> {
                    helper.assertTrue(dropped[0], "A63_PROBE_PENDING_CENTER_WAS_NOT_DROPPED");
                    wire.verifyTransfer(heaven, true, Vec3.ZERO);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_empty_pending", timeoutTicks = TIMEOUT)
    public static void a63ArrivalRestoresHeadOfEmptyNativeQueue(GameTestHelper helper) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var wire = new NativePlayer(helper, true);
        boolean[] dropped = {false};
        // Vanilla skips its collector while its queue is empty. With every destination chunk dropped as it is queued,
        // only the arrival's own head restore can start a batch.
        Consumer<ChunkWatchEvent.Watch> watch = event -> {
            if (event.getPlayer() == wire.player && event.getLevel() == heaven) {
                dropped[0] |= event.getPos().equals(wire.player.chunkPosition());
                wire.player.connection.chunkSender.dropChunk(wire.player, event.getPos());
            }
        };
        NeoForge.EVENT_BUS.addListener(watch);
        wire.atCleanup(() -> NeoForge.EVENT_BUS.unregister(watch));
        helper.startSequence().thenExecute(() -> openArrival(helper, wire))
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven))).thenExecute(() -> {
                    var ready = wire.events(Ready.class).getFirst();
                    helper.assertTrue(ready.complete(), "A63_PROBE_EMPTY_QUEUE_TIMED_OUT " + ready);
                    helper.assertTrue(dropped[0], "A63_PROBE_QUEUED_CENTER_WAS_NOT_DROPPED");
                    wire.verifyTransfer(heaven, true, Vec3.ZERO);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_forgotten_chunk", timeoutTicks = TIMEOUT)
    public static void a63ArrivalWaitsAfterNativeForget(GameTestHelper helper) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var wire = new NativePlayer(helper, true);
        boolean[] forgotten = {false};
        Consumer<ChunkWatchEvent.Sent> watch = event -> {
            if (arrivalCenter(event, wire, heaven) && !forgotten[0]) {
                forgotten[0] = true;
                wire.player.connection.chunkSender.dropChunk(wire.player, event.getPos());
            }
        };
        NeoForge.EVENT_BUS.addListener(watch);
        wire.atCleanup(() -> NeoForge.EVENT_BUS.unregister(watch));
        helper.startSequence().thenExecute(() -> openArrival(helper, wire))
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven))).thenExecute(() -> {
                    // A terminal that is not complete is the timeout; the center then may never have been sent to forget.
                    var ready = wire.events(Ready.class).getFirst();
                    helper.assertTrue(ready.complete(), "A63_PROBE_ARRIVAL_TIMED_OUT " + ready);
                    helper.assertTrue(forgotten[0], "A63_PROBE_CENTER_WAS_NOT_FORGOTTEN");
                    wire.verifyForgottenCenter(heaven);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a63_cold_chunk", timeoutTicks = TIMEOUT)
    public static void a63ArrivalWaitsPastOldDeadlineForColdChunk(GameTestHelper helper) throws IOException {
        verifyBlockedArrival(helper, false);
    }

    @GameTest(template = "empty", batch = "twoh_a63_bounded_arrival", timeoutTicks = TIMEOUT)
    public static void a63ArrivalTimeoutReleasesVanillaSender(GameTestHelper helper) throws IOException {
        verifyBlockedArrival(helper, true);
    }

    private static void verifyBlockedArrival(GameTestHelper helper, boolean timeout) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var wire = new NativePlayer(helper, true);
        var unblock = new CompletableFuture<Void>();
        wire.atCleanup(() -> unblock.complete(null));
        var sequence = helper.startSequence().thenExecute(() -> {
            openArrival(helper, wire);
            var center = wire.player.chunkPosition();
            for (var holder : heaven.getChunkSource().chunkMap.getChunks()) {
                if (holder.getPos().equals(center)) {
                    holder.addSendDependency(unblock);
                    return;
                }
            }
            helper.fail("A63_PROBE_NO_CENTER_HOLDER");
        }).thenExecuteFor(timeout ? 185 : 100, () -> {
            // A live client confirms each batch at once and a live server spends the rest of the tick on chunk work.
            wire.drain();
            RealmArrivalFixtures.paceTick(heaven);
        }).thenExecute(() -> {
            wire.drain();
            helper.assertTrue(!wire.events(ChunkPos.class).contains(wire.player.chunkPosition()),
                    "A63_PROBE_SENT_BLOCKED_CENTER");
            var ready = wire.events(Ready.class);
            if (timeout) {
                helper.assertTrue(ready.size() == 1 && !ready.getFirst().complete(),
                        "A63_PROBE_TIMEOUT_MUST_RELEASE " + ready);
                helper.assertValueEqual(ready.getFirst().transferId(), wire.events(Before.class).getFirst().transferId(),
                        "A63_PROBE_TIMEOUT_WRONG_TRANSFER");
            } else {
                helper.assertTrue(ready.isEmpty(), "A63_PROBE_PREMATURE_TERMINAL " + ready);
            }
            unblock.complete(null);
        });
        if (timeout) {
            sequence.thenWaitUntil(() -> {
                wire.drain();
                helper.assertTrue(wire.events(ChunkPos.class).contains(wire.player.chunkPosition()),
                        "A63_PROBE_VANILLA_SENDER_STAYED_BLOCKED");
            }).thenExecute(() -> helper.assertValueEqual(wire.events(Ready.class).size(), 1,
                    "A63_PROBE_TIMEOUT_SENT_TWO_TERMINALS")).thenSucceed();
        } else {
            // A failed check does not stop the tick's later steps, and the last failure of a tick is the one reported.
            sequence.thenIdle(1).thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven)))
                    .thenExecute(() -> wire.verifyTransfer(heaven, true, Vec3.ZERO)).thenSucceed();
        }
    }

    private static void openArrival(GameTestHelper helper, NativePlayer wire) {
        wire.resetTrace();
        wire.player.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(wire.player), 30), "A63_PROBE_COULD_NOT_OPEN");
    }

    private static boolean arrivalCenter(ChunkWatchEvent event, NativePlayer wire, ServerLevel destination) {
        return event.getPlayer() == wire.player && event.getLevel() == destination
                && event.getPos().equals(wire.player.chunkPosition());
    }

    private static void verifyNativeWire(GameTestHelper helper, boolean negotiated) throws IOException {
        var source = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(source);
        var wire = new NativePlayer(helper, negotiated);
        var player = wire.player;
        var origin = player.position();
        var entry = new ArrayList<UUID>();
        helper.startSequence().thenExecute(() -> {
                    wire.resetTrace();
                    player.setYRot(61);
                    player.setXRot(-23);
                    player.setDeltaMovement(ENTRY_MOTION);
                    helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 30), "A63_WIRE_COULD_NOT_OPEN_REALM");
                }).thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(heaven, () -> wire.awaitTransfer(heaven)))
                .thenExecute(() -> {
                    helper.assertTrue(player.level() == heaven, "A63_WIRE_ENTRY_WRONG_LEVEL");
                    if (negotiated) {
                        entry.add(wire.verifyTransfer(heaven, true, ENTRY_MOTION));
                    } else {
                        wire.verifyVanillaTransfer(heaven);
                    }
                    wire.resetTrace();
                    player.setYRot(-77);
                    player.setXRot(32);
                    player.setDeltaMovement(RETURN_MOTION);
                    helper.assertTrue(RealmService.back(player), "A63_WIRE_COULD_NOT_RETURN");
                    assertMotion(helper, player, origin, -77, 32, RETURN_MOTION, "A63_WIRE_RETURN");
                }).thenWaitUntil(() -> wire.awaitTransfer(source))
                .thenExecute(() -> {
                    helper.assertTrue(player.level() == source, "A63_WIRE_RETURN_WRONG_LEVEL");
                    if (negotiated) {
                        var returned = wire.verifyTransfer(source, false, RETURN_MOTION);
                        helper.assertTrue(!entry.getFirst().equals(returned), "A63_WIRE_REUSED_TRANSFER_ID");
                    } else {
                        wire.verifyVanillaTransfer(source);
                    }
                }).thenSucceed();
    }

    private static Vec3 origin(GameTestHelper helper) {
        return helper.absoluteVec(new Vec3(0.3125, 6.375, 0.6875));
    }

    private static void assertVec(GameTestHelper helper, Vec3 actual, Vec3 expected, String label) {
        helper.assertTrue(actual.distanceToSqr(expected) < 1e-10,
                label + " expected " + expected + " but got " + actual);
    }

    private static void assertMotion(GameTestHelper helper, Entity entity, Vec3 pos, float yaw, float pitch,
            Vec3 velocity, String label) {
        assertVec(helper, entity.position(), pos, label + "_POSITION");
        helper.assertValueEqual(entity.getYRot(), yaw, label + "_YAW");
        helper.assertValueEqual(entity.getXRot(), pitch, label + "_PITCH");
        assertVec(helper, entity.getDeltaMovement(), velocity, label + "_VELOCITY");
    }

    private record ServerStamp(long nanos, int tick) {
        static ServerStamp now(MinecraftServer server) {
            return new ServerStamp(System.nanoTime(), server.getTickCount());
        }

        double msSince(ServerStamp earlier) {
            return (nanos - earlier.nanos()) / 1_000_000.0;
        }
    }

    private static final class RealmCommandTiming {
        private final int ordinal;
        private final Set<ChunkPos> fullBeforeCommand = new HashSet<>();
        private ServerStamp started;
        private ServerStamp before;
        private ServerStamp moved;
        private ServerStamp ready;
        private boolean stayedAtSource;
        private int fullAtRequest;
        private int sendableAtBefore;

        RealmCommandTiming(int ordinal) {
            this.ordinal = ordinal;
        }

        void send(GameTestHelper helper, NativePlayer wire, ServerLevel heaven) {
            wire.resetTrace();
            // Inspect existing holders before measuring the command. No lookup requests a chunk.
            for (var holder : heaven.getChunkSource().chunkMap.getChunks()) {
                if (holder.getChunkIfPresent(ChunkStatus.FULL) != null) fullBeforeCommand.add(holder.getPos());
            }
            var player = wire.player;
            started = ServerStamp.now(player.server);
            int accepted = runPlayerCommand(helper, player, "twoh realm send @s 30");
            var returned = ServerStamp.now(player.server);
            stayedAtSource = player.serverLevel() == helper.getLevel();
            LOGGER.info("H1-D17 phase=send-callback sample={} start_tick={} elapsed_ms={} elapsed_ticks={} "
                            + "result={} stayed_at_source={}",
                    ordinal, started.tick(), returned.msSince(started), returned.tick() - started.tick(),
                    accepted, stayedAtSource);
            helper.assertValueEqual(accepted, 1, "H1-D17_COMMAND_SEND sample=" + ordinal);
        }

        void observeOutbound(ServerLevel heaven, ClientboundCustomPayloadPacket packet) {
            // Measure the outbound write. The fixture still drains and acknowledges the native packets later.
            if (packet.payload() instanceof Before announcement && announcement.entering()) {
                before = ServerStamp.now(heaven.getServer());
                var center = announcement.center();
                var chunks = heaven.getChunkSource().chunkMap;
                for (int x = center.x - 1; x <= center.x + 1; x++) {
                    for (int z = center.z - 1; z <= center.z + 1; z++) {
                        var pos = new ChunkPos(x, z);
                        if (fullBeforeCommand.contains(pos)) fullAtRequest++;
                        if (chunks.getChunkToSend(pos.toLong()) != null) sendableAtBefore++;
                    }
                }
                fullBeforeCommand.clear();
            } else if (packet.payload() instanceof Ready terminal && terminal.dimension().equals(heaven.dimension().location())) {
                ready = ServerStamp.now(heaven.getServer());
            }
        }

        ChunkPos reportArrival(GameTestHelper helper, NativePlayer wire, ServerLevel heaven) {
            helper.assertTrue(before != null && moved != null && ready != null,
                    "H1-D17_MISSING_TIMING_WITNESS sample=" + ordinal);
            var announcements = wire.events(Before.class);
            var terminals = wire.events(Ready.class);
            helper.assertTrue(announcements.size() == 1 && terminals.size() == 1,
                    "H1-D17_TRANSFER_PACKET_COUNT sample=" + ordinal);
            var announcement = announcements.getFirst();
            var terminal = terminals.getFirst();
            var center = announcement.center();
            LOGGER.info("H1-D17 phase=arrival sample={} center={} full_at_request={} sendable_at_before={} "
                            + "before_ms={} before_ticks={} move_ms={} move_ticks={} ready_ms={} ready_ticks={} "
                            + "before_to_move_ms={} move_to_ready_ms={} ready_complete={}",
                    ordinal, center, fullAtRequest, sendableAtBefore,
                    before.msSince(started), before.tick() - started.tick(),
                    moved.msSince(started), moved.tick() - started.tick(),
                    ready.msSince(started), ready.tick() - started.tick(),
                    moved.msSince(before), ready.msSince(moved), terminal.complete());
            var spawn = wire.respawn(heaven);
            helper.assertTrue(announcement.entering() && terminal.complete()
                            && terminal.transferId().equals(announcement.transferId())
                            && announcement.dimension().equals(heaven.dimension().location())
                            && terminal.dimension().equals(announcement.dimension())
                            && terminal.center().equals(center) && wire.player.chunkPosition().equals(center)
                            && wire.trace.indexOf(announcement) < wire.trace.indexOf(spawn)
                            && wire.trace.indexOf(spawn) < wire.trace.indexOf(terminal),
                    "H1-D17_INCOMPLETE_NATIVE_ARRIVAL sample=" + ordinal);
            return center;
        }

        void verifyDeferred(GameTestHelper helper) {
            helper.assertTrue(stayedAtSource && before.tick() > started.tick() && moved.tick() > started.tick(),
                    "H1-D17_COMMAND_MOVED_SYNCHRONOUSLY sample=" + ordinal);
            helper.assertTrue(fullAtRequest == 0, "H1-D17_ARRIVAL_NOT_COLD sample=" + ordinal);
            helper.assertValueEqual(sendableAtBefore, 9, "H1-D17_RING_NOT_SENDABLE sample=" + ordinal);
        }
    }

    private record CopyTravel(boolean atSource, Vec3 pigOffset, CopyFrame frame, BlockState marker, BlockState light,
            int emission) {}

    private record PigJoin(Pig entity, Vec3 position) {}

    private static final class CopyScene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel source;
        private final ServerLevel heaven;
        private final TwohMockPlayer caster;
        private final Map<BlockPos, BlockState> originalBlocks = new LinkedHashMap<>();
        private final List<PigJoin> pigJoins = new ArrayList<>();
        private Pig sourcePig;
        private Supplier<TwohRealm.CopySettings> previousSettings;
        private Consumer<EntityTravelToDimensionEvent> witness;
        private Consumer<EntityJoinLevelEvent> pigWitness;

        CopyScene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            source = helper.getLevel();
            heaven = TwohRealmGameTests.heavenLevel(source);
            helper.testInfo.addListener(this);
            caster = new TwohMockPlayer(helper);
            caster.setPos(origin(helper));
            caster.setNoGravity(true);
            source.addNewPlayer(caster);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(caster);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                            && type.summon(caster, power), "A63_COPY_FIXTURE_COULD_NOT_SUMMON_TWOH");
            power.setStamina(power.getMaxStamina());
        }

        void setSource(BlockPos offset, BlockState state) {
            var pos = caster.blockPosition().offset(offset);
            var previous = source.getBlockState(pos);
            helper.assertTrue(!previous.hasBlockEntity(), "A63_COPY_FIXTURE_SOURCE_BLOCK_ENTITY " + pos);
            originalBlocks.putIfAbsent(pos, previous);
            source.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            helper.assertValueEqual(source.getBlockState(pos), state, "A63_COPY_FIXTURE_SOURCE_STATE");
        }

        Pig groupPig() {
            Vec3 pos = caster.position().add(1.1875, 2.25, -1.1875);
            var feet = BlockPos.containing(pos);
            source.getChunkAt(feet);
            var offset = feet.subtract(caster.blockPosition());
            setSource(offset, Blocks.AIR.defaultBlockState());
            setSource(offset.above(), Blocks.AIR.defaultBlockState());
            sourcePig = helper.spawnWithNoFreeWill(EntityType.PIG, helper.relativeVec(pos));
            sourcePig.setNoGravity(true);
            var id = sourcePig.getUUID();
            pigWitness = event -> {
                if (event.getEntity() instanceof Pig pig && id.equals(pig.getUUID())) {
                    pigJoins.add(new PigJoin(pig, pig.position()));
                }
            };
            NeoForge.EVENT_BUS.addListener(pigWitness);
            helper.assertTrue(source.getEntity(id) == sourcePig, "A63_COPY_GROUP_FIXTURE_PIG_UNTRACKED");
            return sourcePig;
        }

        @SuppressWarnings("unchecked")
        CopyFrame start() {
            // Cold chunks can spend fewer wall-clock milliseconds than normal in a GameTest batch.
            warmCopyChunks(source, caster.blockPosition(), 3);
            previousSettings = TwohRealm.configureRealityCopy(() -> new TwohRealm.CopySettings(3, 2, 6, 4, 80));
            var absorbed = NeoForgeRegistries.ATTACHMENT_TYPES.get(
                    ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse"));
            if (absorbed != null) {
                caster.setData((AttachmentType<Set<ResourceLocation>>) absorbed,
                        Set.of(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_heart")));
            }
            TwohSoulEnergy.set(caster, 250);
            var ability = PowerClass.STAND.get(caster).getMoveset().getAbility(TwohRealm.COPY_ABILITY_NAME);
            ability.onKeyPress(source, caster, null, InputMethod.CLICK, 0.0F, BufferingState.clickOnly());
            var progress = TwohRealm.realityCopyProgress(caster);
            helper.assertTrue(progress.isPresent(), "A63_COPY_FIXTURE_DID_NOT_START_COPY");
            var frame = progress.orElseThrow();
            warmCopyChunks(heaven, frame.arenaCenter(), frame.radius());
            return frame;
        }

        private static void warmCopyChunks(ServerLevel level, BlockPos center, int radius) {
            for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
                for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                    level.getChunk(x, z);
                }
            }
        }

        void watch(Consumer<EntityTravelToDimensionEvent> listener) {
            witness = listener;
            NeoForge.EVENT_BUS.addListener(witness);
        }

        private void close() {
            if (witness != null) NeoForge.EVENT_BUS.unregister(witness);
            try {
                if (caster.level() == heaven) RealmService.back(caster);
                originalBlocks.forEach((pos, state) ->
                        source.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            } finally {
                if (pigWitness != null) NeoForge.EVENT_BUS.unregister(pigWitness);
                if (sourcePig != null && !sourcePig.isRemoved()) sourcePig.discard();
                for (var join : pigJoins) {
                    if (!join.entity().isRemoved()) join.entity().discard();
                }
                if (previousSettings != null) TwohRealm.configureRealityCopy(previousSettings);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }

    private static final class NativePlayer implements GameTestListener {
        private final GameTestHelper helper;
        private final boolean negotiated;
        private final ServerPlayer player;
        private final EmbeddedChannel channel;
        private final List<Object> trace = new ArrayList<>();
        private final List<Runnable> cleanup = new ArrayList<>();
        private boolean closed;

        NativePlayer(GameTestHelper helper, boolean negotiated) {
            this.helper = helper;
            this.negotiated = negotiated;
            var source = helper.getLevel();
            var server = source.getServer();
            var id = UUID.randomUUID();
            var profile = new GameProfile(id, "a63" + id.toString().substring(0, 8));
            var info = ClientInformation.createDefault();
            player = new ServerPlayer(server, source, profile, info);
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            helper.testInfo.addListener(this);
            NetworkRegistry.configureMockConnection(transport);
            if (!negotiated) {
                var channels = new HashMap<>(ChannelAttributes.getPayloadSetup(transport).channels());
                var play = new HashMap<>(channels.get(ConnectionProtocol.PLAY));
                play.remove(Ready.TYPE.id());
                channels.put(ConnectionProtocol.PLAY, play);
                ChannelAttributes.setPayloadSetup(transport, new NetworkPayloadSetup(channels));
            }
            server.getPlayerList().placeNewPlayer(transport, player,
                    new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
            TwohTestIsolation.of(helper).guard(player);
            var pos = origin(helper);
            player.connection.teleport(pos.x, pos.y, pos.z, 0, 0);
            player.setNoGravity(true);
            helper.assertTrue(player.connection.hasChannel(Before.TYPE)
                            && player.connection.hasChannel(Ready.TYPE) == negotiated, "A63_WIRE_NEGOTIATION_FIXTURE");
            resetTrace();
        }

        void resetTrace() {
            drain();
            trace.clear();
        }

        void awaitTransfer(ServerLevel destination) {
            drain();
            // MinecraftServer ticks the sender for every PlayerList entry, including this fixture.
            helper.assertTrue(player.level() == destination, "A63_WIRE_WAITING_FOR_DESTINATION " + destination.dimension());
            if (negotiated) {
                helper.assertTrue(!events(Ready.class).isEmpty(), "A63_WIRE_WAITING_FOR_READY " + destination.dimension());
            } else {
                var center = player.chunkPosition();
                helper.assertTrue(events(ChunkPos.class).contains(center), "A63_WIRE_WAITING_FOR_VANILLA_CENTER " + center);
            }
        }

        void awaitLanding(ServerLevel destination) {
            drain();
            helper.assertTrue(player.serverLevel() == destination, "A63_COMMAND_WAITING_FOR_LEVEL");
            var before = events(Before.class);
            helper.assertValueEqual(before.size(), 1, "A63_COMMAND_BEFORE_COUNT");
            var respawn = respawn(destination);
            int start = trace.indexOf(respawn);
            var center = player.chunkPosition();
            helper.assertTrue(before.getFirst().dimension().equals(destination.dimension().location())
                            && before.getFirst().center().equals(center) && trace.indexOf(before.getFirst()) < start,
                    "A63_COMMAND_NATIVE_TRAVEL_ORDER");
            var arrival = trace.subList(start + 1, trace.size());
            int chunkIndex = arrival.indexOf(center);
            helper.assertTrue(chunkIndex >= 0 && arrival.subList(chunkIndex + 1, arrival.size()).stream()
                            .anyMatch(ClientboundChunkBatchFinishedPacket.class::isInstance),
                    "A63_COMMAND_WAITING_FOR_NATIVE_CENTER");
        }

        void awaitReturnTimeout(ServerLevel destination) {
            drain();
            var announcements = events(Before.class);
            helper.assertValueEqual(announcements.size(), 1, "A63_COMMAND_FALLBACK_WAITING_FOR_BEFORE");
            var before = announcements.getFirst();
            var terminals = events(Ready.class).stream().filter(ready -> ready.transferId().equals(before.transferId()))
                    .toList();
            helper.assertValueEqual(terminals.size(), 1, "A63_COMMAND_FALLBACK_WAITING_FOR_TIMEOUT");
            var terminal = terminals.getFirst();
            var respawn = respawn(destination);
            helper.assertTrue(!before.entering() && !terminal.complete()
                            && terminal.dimension().equals(destination.dimension().location())
                            && terminal.center().equals(before.center())
                            && trace.indexOf(respawn) < trace.indexOf(terminal)
                            && trace.subList(trace.indexOf(respawn) + 1, trace.size()).stream()
                                    .noneMatch(terminal.center()::equals),
                    "A63_COMMAND_FALLBACK_EXPECTED_UNSENT_HOME " + terminal);
        }

        private void drain() {
            channel.runPendingTasks();
            Object packet;
            while ((packet = channel.readOutbound()) != null) {
                record(packet);
            }
        }

        private void record(Object packet) {
            if (packet instanceof BundlePacket<?> bundle) {
                // NeoForge bundles each chunk with its auxiliary light data before encoding.
                bundle.subPackets().forEach(this::record);
            } else if (packet instanceof ClientboundCustomPayloadPacket custom
                    && (custom.payload() instanceof Before || custom.payload() instanceof Ready)) {
                trace.add(custom.payload());
            } else if (packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundSetEntityMotionPacket
                    || packet instanceof ClientboundForgetLevelChunkPacket) {
                trace.add(packet);
            } else if (packet instanceof ClientboundLevelChunkWithLightPacket chunk) {
                trace.add(new ChunkPos(chunk.getX(), chunk.getZ()));
            } else if (packet instanceof ClientboundChunkBatchFinishedPacket finish) {
                trace.add(finish);
                player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(9));
            } else if (packet instanceof ClientboundPlayerPositionPacket pos) {
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(pos.getId()));
            }
        }

        private <T> List<T> events(Class<T> type) {
            return trace.stream().filter(type::isInstance).map(type::cast).toList();
        }

        UUID verifyTransfer(ServerLevel destination, boolean entering, Vec3 velocity) {
            var beforePackets = events(Before.class);
            var readyPackets = events(Ready.class);
            helper.assertValueEqual(beforePackets.size(), 1, "A63_WIRE_BEFORE_COUNT");
            helper.assertValueEqual(readyPackets.size(), 1, "A63_WIRE_READY_COUNT");
            var before = beforePackets.getFirst();
            var ready = readyPackets.getFirst();
            var respawn = respawn(destination);
            int beforeIndex = trace.indexOf(before);
            int respawnIndex = trace.indexOf(respawn);
            int readyIndex = trace.indexOf(ready);
            var center = player.chunkPosition();
            helper.assertTrue(before.entering() == entering && before.dimension().equals(destination.dimension().location())
                            && before.center().equals(center), "A63_WIRE_BEFORE_DESTINATION " + before);
            assertVec(helper, before.velocity(), velocity, "A63_WIRE_BEFORE_MOTION");
            helper.assertTrue(ready.complete() && ready.transferId().equals(before.transferId())
                            && ready.dimension().equals(before.dimension()) && ready.center().equals(center),
                    "A63_WIRE_READY_DESTINATION " + ready);
            helper.assertTrue(beforeIndex < respawnIndex && respawnIndex < readyIndex
                            && trace.subList(beforeIndex + 1, respawnIndex).stream().noneMatch(ChunkPos.class::isInstance),
                    "A63_WIRE_BEFORE_RESPAWN_CHUNK_ORDER " + trace);
            var arrivalPackets = trace.subList(respawnIndex + 1, readyIndex);
            var firstChunks = arrivalPackets.stream().filter(ChunkPos.class::isInstance)
                    .map(ChunkPos.class::cast).limit(9).toList();
            Set<ChunkPos> ring = new HashSet<>();
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) ring.add(new ChunkPos(center.x + x, center.z + z));
            }
            helper.assertTrue(firstChunks.size() == ring.size() && Set.copyOf(firstChunks).equals(ring),
                    "A63_WIRE_FIRST_CHUNKS_MUST_BE_ARRIVAL_RING " + firstChunks);
            helper.assertValueEqual(firstChunks.stream().map(center::distanceSquared).toList(),
                    List.of(0, 1, 1, 1, 1, 2, 2, 2, 2), "A63_WIRE_NEAREST_FIRST");
            int lastChunk = arrivalPackets.indexOf(firstChunks.getLast());
            helper.assertTrue(arrivalPackets.subList(lastChunk + 1, arrivalPackets.size()).stream()
                            .anyMatch(ClientboundChunkBatchFinishedPacket.class::isInstance),
                    "A63_WIRE_READY_BEFORE_NATIVE_BATCH_FINISH");
            helper.assertTrue(arrivalPackets.stream().filter(ClientboundSetEntityMotionPacket.class::isInstance)
                            .map(ClientboundSetEntityMotionPacket.class::cast)
                            .anyMatch(motion -> motion.getId() == player.getId()
                                    && new Vec3(motion.getXa(), motion.getYa(), motion.getZa()).equals(velocity)),
                    "A63_WIRE_NATIVE_VELOCITY_SYNC_MISSING");
            return before.transferId();
        }

        void atCleanup(Runnable action) {
            cleanup.add(action);
        }

        void verifyForgottenCenter(ServerLevel destination) {
            var respawn = respawn(destination);
            helper.assertValueEqual(events(Ready.class).size(), 1, "A63_PROBE_EXPECTED_ONE_TERMINAL");
            var ready = events(Ready.class).getFirst();
            helper.assertTrue(ready.complete() && ready.transferId().equals(events(Before.class).getFirst().transferId()),
                    "A63_PROBE_EXPECTED_SUCCESS " + ready);
            var center = ready.center();
            Set<ChunkPos> resident = new HashSet<>();
            boolean forgot = false;
            int centerSends = 0;
            int lastRingChunk = -1;
            int batchFinish = -1;
            for (int i = trace.indexOf(respawn) + 1; i < trace.indexOf(ready); i++) {
                Object event = trace.get(i);
                if (event instanceof ChunkPos pos) {
                    resident.add(pos);
                    if (pos.equals(center)) centerSends++;
                    if (Math.abs(pos.x - center.x) <= 1 && Math.abs(pos.z - center.z) <= 1) lastRingChunk = i;
                } else if (event instanceof ClientboundForgetLevelChunkPacket forget) {
                    resident.remove(forget.pos());
                    forgot |= forget.pos().equals(center);
                } else if (event instanceof ClientboundChunkBatchFinishedPacket) {
                    batchFinish = i;
                }
            }
            helper.assertTrue(forgot && centerSends >= 2, "A63_PROBE_READY_BEFORE_FORGOTTEN_CENTER_RESEND");
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    helper.assertTrue(resident.contains(new ChunkPos(center.x + x, center.z + z)),
                            "A63_PROBE_READY_BEFORE_COMPLETE_RING");
                }
            }
            helper.assertTrue(lastRingChunk >= 0 && batchFinish > lastRingChunk, "A63_PROBE_READY_BEFORE_BATCH_FINISH");
        }

        void verifyVanillaTransfer(ServerLevel destination) {
            var respawn = respawn(destination);
            helper.assertTrue(events(Before.class).isEmpty() && events(Ready.class).isEmpty(),
                    "A63_WIRE_PARTIAL_NEGOTIATION_SENT_TRANSFER_CUE");
            helper.assertTrue(trace.indexOf(player.chunkPosition()) > trace.indexOf(respawn),
                    "A63_WIRE_VANILLA_CENTER_BEFORE_RESPAWN");
        }

        private ClientboundRespawnPacket respawn(ServerLevel destination) {
            var packets = events(ClientboundRespawnPacket.class);
            helper.assertValueEqual(packets.size(), 1, "A63_WIRE_NATIVE_RESPAWN_COUNT");
            var respawn = packets.getFirst();
            helper.assertValueEqual(respawn.commonPlayerSpawnInfo().dimension(), destination.dimension(),
                    "A63_WIRE_NATIVE_RESPAWN_DIMENSION");
            return respawn;
        }

        private void close() {
            if (closed) return;
            closed = true;
            try {
                cleanup.forEach(Runnable::run);
                var players = player.server.getPlayerList();
                if (players.getPlayer(player.getUUID()) == player) {
                    if (player.level().dimension().equals(TwohRealm.DIMENSION)) RealmService.back(player);
                    players.remove(player);
                }
            } finally {
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
