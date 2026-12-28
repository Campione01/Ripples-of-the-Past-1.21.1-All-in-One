package rotp.addons.twoh.realm;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.addons.twoh.realm.mixin.PlayerDigAccess;
import rotp.addons.twoh.realm.mixin.RealmTicketAccess;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealmArrivalChunkGameTests {
    private RealmArrivalChunkGameTests() {}

    @GameTest(template = "empty", batch = "twoh_cs11_trace_arrival", timeoutTicks = 380)
    public static void cs11ColdTraceWarmsBeforeAdmission(GameTestHelper helper) throws Exception {
        ServerLevel source = helper.getLevel();
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(source);
        TwohMockPlayer caster = player(helper);
        TwohMockPlayer trace = player(helper);
        warmRing(source, caster.position());
        warmRing(heaven, nextArenaCentre(source.getServer()));
        helper.assertTrue(RealmService.send(List.of(caster), 60) && caster.level() == heaven,
                "CS11_TRACE_FIXTURE_OPEN");
        Vec3 destination = caster.position().add(32.0, 6.0, 0.0);
        helper.assertTrue(RealmService.canAdmitSummonedTrace(caster, trace, destination),
                "CS11_TRACE_FIXTURE_ELIGIBLE");
        helper.assertFalse(fullRing(heaven, destination), "CS11_TRACE_FIXTURE_ALREADY_FULL");
        helper.assertTrue(RealmService.admitSummonedTrace(caster, trace, destination) == null
                && trace.level() == source, "CS11_TRACE_COLD_ADMITTED");
        helper.assertFalse(fullRing(heaven, destination), "CS11_TRACE_LOADED_INLINE");
        helper.assertTrue(hasArrivalTicket(heaven, destination)
                && RealmRecovery.get(source.getServer()).returnFor(trace).isEmpty(), "CS11_TRACE_PREPARATION");

        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (!fullRing(heaven, destination)) RealmArrivalFixtures.waitWhileChunksComeIn(heaven);
                    helper.assertTrue(fullRing(heaven, destination), "CS11_TRACE_WAITING_FOR_FULL");
                })
                .thenExecute(() -> {
                    helper.assertTrue(RealmService.admitSummonedTrace(caster, trace, destination) == trace
                            && trace.level() == heaven && trace.position().distanceToSqr(destination) < 0.0001,
                            "CS11_TRACE_WARM_RETRY_NOT_ADMITTED");
                    helper.assertFalse(hasArrivalTicket(heaven, destination), "CS11_TRACE_LEASE_LEFT_AFTER_MOVE");
                    helper.assertTrue(RealmService.escapeFormingRealm(trace).isEmpty() && trace.level() == heaven,
                            "Trace admission must not open a zeroing escape");
                    helper.assertTrue(RealmService.back(caster), "CS11_TRACE_CLOSE");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_cs11_expired_return", timeoutTicks = 380)
    public static void cs11ExpiredReturnKeepsExactHome(GameTestHelper helper) throws Exception {
        ServerLevel source = helper.getLevel();
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(source);
        TwohMockPlayer player = player(helper);
        Vec3 heavenArrival = nextArenaCentre(source.getServer()).add(0, 5, 0);
        warmRing(heaven, heavenArrival);
        helper.assertTrue(player.changeDimension(new DimensionTransition(heaven, heavenArrival, Vec3.ZERO,
                0, 0, DimensionTransition.DO_NOTHING)) == player, "CS11_RETURN_FIXTURE_ENTER");

        Vec3 home = helper.absoluteVec(new Vec3(22400.625, 100.25, -22400.375));
        var recovery = RealmRecovery.get(source.getServer());
        var point = new ReturnPoint(source.dimension(), home, 0, 0);
        recovery.setReturn(player, UUID.randomUUID(), point);
        helper.assertFalse(fullRing(source, home), "CS11_RETURN_FIXTURE_ALREADY_FULL");
        helper.assertTrue(RealmService.back(player) && player.level() == heaven && hasArrivalTicket(source, home),
                "CS11_RETURN_NOT_QUEUED");

        RealmService.expirePendingReturnForTests(player);
        helper.assertTrue(player.level() == heaven && !fullRing(source, home), "CS11_RETURN_TIMEOUT_LOADED_INLINE");
        helper.assertFalse(hasArrivalTicket(source, home), "CS11_RETURN_TIMEOUT_LEASE_LEFT");
        helper.assertValueEqual(recovery.returnFor(player).orElseThrow().point(), point, "CS11_RETURN_POINT_LOST");

        helper.startSequence()
                .thenExecute(() -> warmRing(source, home))
                .thenWaitUntil(() -> helper.assertTrue(player.level() == source, "CS11_RETURN_AWAITING_HOME"))
                .thenExecute(() -> {
                    helper.assertTrue(player.position().distanceToSqr(home) < 0.0001, "CS11_RETURN_WRONG_HOME");
                    helper.assertTrue(recovery.returnFor(player).isEmpty(), "CS11_RETURN_RECORD_LEFT_AFTER_MOVE");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_stray_ground", timeoutTicks = 380)
    public static void noGroundIsMadeWhereHeStoodInTheOtherLevel(GameTestHelper helper) throws Exception {
        ServerLevel source = helper.getLevel();
        ServerLevel heaven = TwohRealmGameTests.heavenLevel(source);
        // The first places can lie where the rooms of the tests stand in the source.
        for (int i = 0; i < 4; i++) RealmRecovery.get(source.getServer()).allocateArenaSlot();
        TwohMockPlayer player = player(helper);
        Vec3 home = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(16384, 100, -16384)));
        warmRing(source, home);
        player.setPos(home);
        standOnABlock(helper, player);
        player.setGameMode(GameType.SURVIVAL);
        digUnderHim(helper, player, Action.START_DESTROY_BLOCK);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 60) && player.level() == heaven, "He did not get in");
        helper.assertFalse(isLoaded(heaven, home), "There is ground at his home's place in the realm before he ticks");
        player.tick();
        player.doTick();
        boolean strayInRealm = isLoaded(heaven, home);

        Vec3 arena = player.position();
        standOnABlock(helper, player);
        digUnderHim(helper, player, Action.START_DESTROY_BLOCK);
        // Let go too early, it goes on by itself.
        digUnderHim(helper, player, Action.STOP_DESTROY_BLOCK);
        warmRing(source, home);
        helper.assertTrue(RealmService.back(player) && player.level() == source, "He did not get back");
        helper.assertFalse(isLoaded(source, arena), "There is ground at the arena's place in the source before he ticks");
        player.tick();
        player.doTick();
        boolean strayAtHome = isLoaded(source, arena);
        helper.assertTrue(!strayInRealm && !strayAtHome,
                "Loaded where he stood in the other level: way in " + strayInRealm + ", way back " + strayAtHome);
        helper.succeed();
    }

    /** As his client's movement has it noted. */
    private static void standOnABlock(GameTestHelper helper, TwohMockPlayer player) {
        BlockPos under = player.blockPosition().below();
        player.serverLevel().setBlockAndUpdate(under, Blocks.STONE.defaultBlockState());
        player.setOnGroundWithMovement(true, Vec3.ZERO);
        helper.assertTrue(player.isSupportedBy(under), "He does not stand on the block at " + under + ": " + player.position());
    }

    private static void digUnderHim(GameTestHelper helper, TwohMockPlayer player, Action action) {
        BlockPos under = player.blockPosition().below();
        player.gameMode.handleBlockBreakAction(under, action, Direction.UP, player.level().getMaxBuildHeight(), 0);
        helper.assertValueEqual(((PlayerDigAccess) player.gameMode).twoh$digPos(), under, "The block he digs at");
        helper.assertFalse(player.level().isEmptyBlock(under), "The block he digs at is gone already");
    }

    private static boolean isLoaded(ServerLevel level, Vec3 position) {
        ChunkPos chunk = new ChunkPos(BlockPos.containing(position));
        return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    private static TwohMockPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    // Use the same next saved slot in the original and repaired source without calling candidate helpers.
    private static Vec3 nextArenaCentre(MinecraftServer server) {
        long slot = RealmRecovery.get(server).save(new CompoundTag(), server.registryAccess()).getLong("next_arena_slot");
        return new Vec3(slot % 28_000 * 1024 + 8.5, 65, slot / 28_000 * 1024 + 8.5);
    }

    private static void warmRing(ServerLevel level, Vec3 position) {
        ChunkPos center = new ChunkPos(BlockPos.containing(position));
        for (int x = center.x - 1; x <= center.x + 1; x++) {
            for (int z = center.z - 1; z <= center.z + 1; z++) level.getChunk(x, z);
        }
    }

    private static boolean fullRing(ServerLevel level, Vec3 position) {
        ChunkPos center = new ChunkPos(BlockPos.containing(position));
        for (int x = center.x - 1; x <= center.x + 1; x++) {
            for (int z = center.z - 1; z <= center.z + 1; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    private static boolean hasArrivalTicket(ServerLevel level, Vec3 position) {
        var distance = (RealmTicketAccess) level.getChunkSource().chunkMap.getDistanceManager();
        long center = new ChunkPos(BlockPos.containing(position)).toLong();
        for (Ticket<?> ticket : distance.twoh$tickets(center)) {
            if (ticket.getType().toString().equals("rotp_twoh_realm_arrival")) return true;
        }
        return false;
    }
}
