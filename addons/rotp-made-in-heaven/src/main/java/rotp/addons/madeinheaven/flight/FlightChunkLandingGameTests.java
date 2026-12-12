package rotp.addons.madeinheaven.flight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.core.api.world.FlightChunkDemand;
import rotp.core.api.world.FlightChunkDemand.ChunkRequirement;
import rotp.core.api.world.FlightChunkDemand.LandingDemand;
import rotp.core.mixin.timeflow.DistanceManagerFlightTransitAccessor;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class FlightChunkLandingGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final TicketType<Long> OTHER_TICKET = TicketType.create("rotp_mih_test_foreign_landing",
            Comparator.<Long>naturalOrder());

    private FlightChunkLandingGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightRegionPolicies")
    public static void flightRegionVetoIncludesAnIntermediateChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos veto = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        double height = level.getMaxBuildHeight() + 16.0;
        Vec3 west = new Vec3(veto.getMinBlockX() - 7.5, height, veto.getMiddleBlockZ() + 0.5);
        Vec3 east = west.add(32.0, 0.0, 0.0);
        Vec3 inside = west.add(8.0, 0.0, 0.0);
        var provider = new FlightChunkDemand.Provider() {
            @Override
            public boolean allowsTransit(ServerLevel world, ChunkPos chunk, Vec3 from, Vec3 to) {
                return world != level || !veto.equals(chunk);
            }
        };
        try (var registration = FlightChunkDemand.register(id("crossing"), provider)) {
            helper.assertTrue(FlightChunkLanding.allowsSegment(level, west, west), "Allowed admission was refused");
            helper.assertTrue(!FlightChunkLanding.allowsSegment(level, inside, inside), "Admission missed a local veto");
            helper.assertTrue(!FlightChunkLanding.allowsSegment(level, west, east)
                    && !FlightChunkLanding.allowsSegment(level, east, west), "Transit skipped the intermediate veto");
        }
        helper.assertTrue(FlightChunkLanding.allowsSegment(level, west, east), "The removed provider still vetoes transit");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightLanding", timeoutTicks = 240)
    public static void flightKeepsOneColdLandingAndWaitsForItsIndependentSource(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestScope scope = new TestScope(helper);
        double altitude = level.getMaxBuildHeight() + 16.0;
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        Vec3 anchor = new Vec3(origin.getX() + 0.5, altitude, origin.getZ() + 0.5);
        ServerPlayer player = scope.player(anchor);
        ChunkPos anchorChunk = player.chunkPosition();
        ChunkPos target = new ChunkPos(anchorChunk.x + 108, anchorChunk.z + 109);
        Vec3 requestedAim = new Vec3(target.getMiddleBlockX() + 0.5, altitude, target.getMiddleBlockZ() + 0.5);
        Vec3 legalDisplacement = new Vec3(8.0, -1.0, 0.0);
        Vec3 projected = requestedAim.subtract(48.0, 0.0, 0.0);
        ChunkPos unwrittenRoute = new ChunkPos(target.x - 24, target.z);
        ChunkRequirement cold = new ChunkRequirement(unwrittenRoute, ChunkStatus.FULL, FullChunkStatus.ENTITY_TICKING);
        helper.assertTrue(level.getChunkSource().chunkMap.getVisibleChunkIfPresent(target.toLong()) == null,
                "Fixture: the remote landing unexpectedly has a holder");
        helper.assertTrue(!FlightChunkDemand.statusReady(level, cold)
                && level.getChunkSource().chunkMap.getVisibleChunkIfPresent(unwrittenRoute.toLong()) == null,
                "Probing a cold route requested a holder");

        FlightChunkLanding landing = new FlightChunkLanding(player, projected, legalDisplacement, 71L);
        FlightChunkLanding companion = new FlightChunkLanding(player, projected, legalDisplacement, 72L);
        FlightChunkLanding queued = new FlightChunkLanding(player, projected, legalDisplacement, 73L);
        scope.cleanup.add(landing::close);
        scope.cleanup.add(companion::close);
        scope.cleanup.add(queued::close);

        LandingDemand[] demand = { LandingDemand.READY };
        var provider = new FlightChunkDemand.Provider() {
            @Override
            public LandingDemand landingDemand(ServerLevel world, ChunkPos center) {
                return world == level && target.equals(center) ? demand[0] : LandingDemand.READY;
            }
        };
        var registration = FlightChunkDemand.register(id("landing_demand"), provider);
        scope.cleanup.add(registration::close);

        helper.assertTrue(landing.request() && landing.request() && companion.request() && !queued.request(),
                "The per-server budget did not hold exactly two landing requests");
        helper.assertTrue(tickets(level, target, FlightChunkLanding.TICKET) == 2 && landing.readyPosition() == null,
                "The cold legal-speed approach did not retain its one projected target per session");
        demand[0] = new LandingDemand(List.of(), false);
        level.getChunkSource().addRegionTicket(OTHER_TICKET, target, 0, 31L);
        scope.cleanup.add(() -> level.getChunkSource().removeRegionTicket(OTHER_TICKET, target, 0, 31L));
        companion.close();
        companion.close();
        helper.assertTrue(tickets(level, target, FlightChunkLanding.TICKET) == 1
                && tickets(level, target, OTHER_TICKET) == 1 && queued.request(),
                "Closing one request changed another key or failed to return budget");
        queued.close();

        Vec3 advanced = anchor.add(legalDisplacement.scale(3.0));
        player.moveTo(advanced.x, advanced.y, advanced.z);
        helper.assertTrue(landing.request() && tickets(level, target, FlightChunkLanding.TICKET) == 1,
                "Subsequent movement changed the frozen landing request");
        player.moveTo(anchor.x, anchor.y, anchor.z);

        ChunkPos outer = new ChunkPos(target.x + 3, target.z);
        int floorY = level.getMaxBuildHeight() - 3;
        BlockPos unsafe = target.getMiddleBlockPosition(floorY);
        BlockPos safe = unsafe.west();
        Vec3 expected = new Vec3(safe.getX() + 0.5, safe.getY() + 0.5, safe.getZ() + 0.5);
        Vec3[] destination = new Vec3[1];
        ChunkRequirement outerSurface = new ChunkRequirement(outer, ChunkStatus.SURFACE, FullChunkStatus.INACCESSIBLE);
        awaitPrepared(helper, target);
        helper.assertTrue(FlightChunkDemand.statusReady(level, outerSurface), "Setup: the outer surface did not generate");
        helper.startSequence()
                .thenExecute(() -> {
                    helper.assertTrue(landing.readyPosition() == null, "Provider-owned work was still pending");
                    demand[0] = new LandingDemand(List.of(
                            new ChunkRequirement(outer, ChunkStatus.FULL, FullChunkStatus.ENTITY_TICKING)), true);
                    helper.assertTrue(landing.readyPosition() == null, "The declared runtime status was not ready");
                    demand[0] = new LandingDemand(List.of(outerSurface), true);
                    scope.set(unsafe, Blocks.MAGMA_BLOCK.defaultBlockState());
                    scope.set(safe, Blocks.STONE_SLAB.defaultBlockState());
                    destination[0] = landing.readyPosition();
                    helper.assertTrue(expected.equals(destination[0]) && landing.requiredChunks(destination[0]).equals(List.of(target)),
                            "The prepared standing box did not land on the safe half slab: " + destination[0]);
                    scope.set(safe, Blocks.MAGMA_BLOCK.defaultBlockState());
                    helper.assertTrue(!expected.equals(landing.readyPosition()), "Landing reused an unsafe surface");
                    scope.set(safe, Blocks.STONE_SLAB.defaultBlockState());
                    helper.assertTrue(expected.equals(landing.readyPosition()), "A restored surface did not revalidate");
                    helper.assertTrue(!landing.normalSourceReady(player), "The owned ticket counted as the player's source");
                    player.moveTo(expected.x, expected.y, expected.z);
                    helper.assertTrue(!landing.normalSourceReady(player), "Position alone counted as the player's source");
                    level.getChunkSource().move(player);
                })
                .thenWaitUntil(() -> helper.assertTrue(landing.normalSourceReady(player), "Waiting for an independent player ticket"))
                .thenExecute(() -> {
                    landing.close();
                    helper.assertTrue(tickets(level, target, FlightChunkLanding.TICKET) == 0
                            && tickets(level, target, OTHER_TICKET) == 1 && tickets(level, target, TicketType.PLAYER) > 0,
                            "The release changed the independent player or neighbor ticket");
                })
                .thenSucceed();
    }

    /** Give the real chunk workers time in the unpaced GameTest server while the fixture's ticket stays live. */
    public static void awaitPrepared(GameTestHelper helper, ChunkPos center) {
        var level = helper.getLevel();
        var cache = level.getChunkSource();
        long deadline = System.nanoTime() + 30_000_000_000L;
        while (!prepared(level, center)) {
            helper.assertTrue(System.nanoTime() < deadline, "Setup: the real landing holders did not finish: " + center);
            if (!cache.pollTask()) {
                LockSupport.parkNanos(1_000_000L);
            }
        }
    }

    private static boolean prepared(ServerLevel level, ChunkPos center) {
        for (int x = center.x - 1; x <= center.x + 1; x++) {
            for (int z = center.z - 1; z <= center.z + 1; z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                if (FlightChunkDemand.chunkToSend(level, chunk) == null
                        || !FlightChunkDemand.statusReady(level,
                                new ChunkRequirement(chunk, ChunkStatus.FULL, FullChunkStatus.ENTITY_TICKING))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static long tickets(ServerLevel level, ChunkPos chunk, TicketType<?> type) {
        var access = (DistanceManagerFlightTransitAccessor) level.getChunkSource().chunkMap.getDistanceManager();
        var tickets = access.jojo_ripples$flightTickets().get(chunk.toLong());
        return tickets == null ? 0 : tickets.stream().filter(ticket -> ticket.getType() == type).count();
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(NS, name);
    }

    private static final class TestScope implements GameTestListener {
        final List<Runnable> cleanup = new ArrayList<>();
        private final ServerLevel level;

        TestScope(GameTestHelper helper) {
            level = helper.getLevel();
            helper.testInfo.addListener(this);
        }

        ServerPlayer player(Vec3 position) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), "mih-flight-land");
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            // Silent like the other test players here: the connection negotiated no mod payloads, so the one Curios
            // sends on join once a slot exists (D4C's saint_corpse) would be refused.
            new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            player.moveTo(position.x, position.y, position.z);
            player.setNoGravity(true);
            level.addNewPlayer(player);
            cleanup.add(player::discard);
            return player;
        }

        void set(BlockPos pos, BlockState state) {
            int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
            BlockState previous = level.getBlockState(pos);
            cleanup.add(() -> level.setBlock(pos, previous, flags));
            level.setBlock(pos, state, flags);
        }

        private void close() {
            cleanup.reversed().forEach(Runnable::run);
            cleanup.clear();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
    }
}
