package rotp.addons.twoh.overwrite;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.overwrite.OverwritePosition.Status;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteTraceGameTests {
    private static final Vec3 NETHER = new Vec3(-456.5, 150, 196.5);
    public static final int SOURCE_TIMEOUT_TICKS = 1600;
    private static final int SOURCE_TICKET_DISTANCE = 0;
    private static final TicketType<UUID> SOURCE_TICKET =
            TicketType.create("twoh_trace_fixture", UUID::compareTo, SOURCE_TIMEOUT_TICKS + 60);

    private OverwriteTraceGameTests() {}

    @GameTest(template = "empty", batch = "twohTrace", timeoutTicks = SOURCE_TIMEOUT_TICKS)
    public static void b42NativeTraceCanOnlySummonAtDoublePrice(GameTestHelper helper) {
        withReadyNether(helper, level -> testNativeTrace(helper, level));
    }

    private static void testNativeTrace(GameTestHelper helper, ServerLevel nether) {
        var author = author(helper);
        var marked = helper.spawn(EntityType.COW, new BlockPos(4, 2, 0));
        var unmarked = helper.spawn(EntityType.PIG, new BlockPos(5, 2, 0));
        var floorBefore = new LinkedHashMap<BlockPos, BlockState>();
        try {
            for (int x = 0; x <= 5; x++) {
                var pos = new BlockPos(x, 1, 0);
                floorBefore.put(pos, helper.getBlockState(pos));
                helper.setBlock(pos, Blocks.STONE);
            }
            marked.setCustomName(Component.literal("Trace cow"));
            UUID id = marked.getUUID();
            var origin = author.position();
            helper.assertTrue(OverwriteMarks.contact(author, marked), "B42 contact must originate in the holder's world");
            var liveMark = OverwriteMarks.marks(author).getFirst();
            var local = plan(author, "pos_pull", marked);
            helper.assertValueEqual(local.status(), Status.OK, "B42 local pull fixture");
            var ordinary = local.plan().charges().getFirst();
            var snapshots = ReviveRecords.get(author.server);
            helper.assertTrue(snapshots.live(author.getUUID(), id) == null, "B42 contact registered the target for revival");

            LivingEntity remote = travel(marked, nether, NETHER);
            LivingEntity other = travel(unmarked, nether, NETHER.add(3, 0, 0));
            helper.assertTrue(remote != marked && remote.getUUID().equals(id), "B42 requires vanilla mob replacement");
            helper.assertValueEqual(OverwriteMarks.marks(author), List.of(liveMark), "B42 trace keeps the existing row");
            var trace = Objects.requireNonNull(OverwriteMarks.traceInfo(author, id));
            helper.assertTrue(trace.name().getString().equals("Trace cow") && trace.type().equals(EntityType.getKey(EntityType.COW))
                            && trace.dimension().equals(Level.NETHER.location()) && !trace.player(),
                    "B42 trace metadata must follow the remote mob identity");
            helper.assertTrue(!OverwriteMarks.hasMark(author, remote) && OverwriteMarks.resolve(author, liveMark) == null,
                    "B42 trace cannot enter the ordinary mark resolver");
            helper.assertTrue(OverwriteMarks.resolveTrace(author, id) == remote, "B42 loaded remote entity must resolve");
            helper.assertTrue(snapshots.live(author.getUUID(), id) == null, "B42 trace registered the target for revival");
            helper.assertValueEqual(plan(author, "pos_pull", other).status(), Status.WRONG_TARGET,
                    "B42 unmarked remote entity cannot be pulled");
            helper.assertValueEqual(plan(author, "pos_swap", remote).status(), Status.WRONG_TARGET,
                    "MB53: swap cannot bind a trace");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertValueEqual(plan(author, "pos_pull", remote).status(), Status.CORPSE_PART_REQUIRED,
                        "B42 A53 forbids summons across dimensions until the legs are held");
                giveLegs(author);
            }
            var approved = plan(author, "pos_pull", remote);
            helper.assertValueEqual(approved.status(), Status.OK, "B42 open cross-dimension summon");
            var charged = approved.plan().charges().getFirst();
            helper.assertTrue(charged.target() == remote && charged.baseCost() == ordinary.baseCost()
                            && charged.factor() == 2 * ordinary.factor(), "B42 trace must cost exactly twice a local pull");
            var arrived = OverwritePosition.apply(approved.plan(), 0).targets().getFirst();
            helper.assertTrue(author.level() == helper.getLevel() && author.position().equals(origin)
                            && arrived.level() == helper.getLevel() && arrived.getUUID().equals(id)
                            && arrived.position().distanceToSqr(origin.add(2, 0, 0)) < 1E-8,
                    "B42 moves the original mob identity to the front of the stationary author");
            helper.assertTrue(!OverwriteMarks.isTrace(author, id) && OverwriteMarks.resolve(author, liveMark) == arrived,
                    "B42 native arrival reactivates the local mark");
        } finally {
            discardEverywhere(helper, marked.getUUID());
            discardEverywhere(helper, unmarked.getUUID());
            floorBefore.forEach(helper::setBlock);
        }
    }

    @GameTest(template = "empty", batch = "twohTrace", timeoutTicks = SOURCE_TIMEOUT_TICKS)
    public static void b42RemoteDeathClearsEveryAuthorTrace(GameTestHelper helper) {
        withReadyNether(helper, nether -> {
            var first = author(helper);
            var second = author(helper);
            var marked = helper.spawn(EntityType.COW, new BlockPos(3, 2, 0));
            UUID id = marked.getUUID();
            try {
                helper.assertTrue(OverwriteMarks.contact(first, marked) && OverwriteMarks.contact(second, marked),
                        "Both authors need the same live target");
                OverwriteMarks.onLogout(new PlayerEvent.PlayerLoggedOutEvent(second));
                LivingEntity remote = travel(marked, nether, NETHER);
                helper.assertTrue(OverwriteMarks.isTrace(first, id), "The first author's contact did not become a trace");
                // The second author's saved local mark has not yet rebound to the remote creature.
                OverwriteMarks.onLogin(new PlayerEvent.PlayerLoggedInEvent(second));
                helper.assertTrue(OverwriteMarks.version(second) != 0, "Missing unbound contact after login");
                remote.kill();
                helper.assertTrue(!OverwriteMarks.hasPositionHistoryMark(remote) && !OverwriteMarks.isTrace(first, id)
                                && OverwriteMarks.version(first) == 0 && OverwriteMarks.version(second) == 0,
                        "A remote death kept a trace or a saved contact in the original dimension");
            } finally {
                OverwriteMarks.clear(first);
                OverwriteMarks.clear(second);
                discardEverywhere(helper, id);
            }
        });
    }

    @GameTest(template = "empty", batch = "twohTrace", timeoutTicks = SOURCE_TIMEOUT_TICKS)
    public static void b42TraceGraceKeepsUnloadedRowsAndExpiresAtTheCorpseWindow(GameTestHelper helper) {
        withReadyNether(helper, level -> testTraceGrace(helper, level));
    }

    private static void testTraceGrace(GameTestHelper helper, ServerLevel nether) {
        var author = author(helper);
        var emptyPower = TwohCorpsePower.of(author);
        boolean hasD4c = ModList.get().isLoaded("rotp_d4c");
        boolean defaultScale = emptyPower.scale() == 2.0;
        if (defaultScale) {
            helper.assertValueEqual(emptyPower.traceTicks(), 1200, "B42 no parts give 60 seconds of grace");
        }
        if (hasD4c) giveLegs(author);
        var marked = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 0));
        var ordinary = helper.spawn(EntityType.PIG, new BlockPos(4, 2, 0));
        var clock = author.server.getWorldData().overworldData();
        long start = clock.getGameTime();
        try {
            UUID id = marked.getUUID();
            helper.assertTrue(OverwriteMarks.contact(author, marked) && OverwriteMarks.contact(author, ordinary),
                    "B42 expiry fixture needs two independent live marks");
            ordinary.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.assertTrue(!OverwriteMarks.isTrace(author, ordinary.getUUID()), "B42 an ordinary unload is not a trace");
            LivingEntity remote = travel(marked, nether, NETHER);
            var initial = Objects.requireNonNull(OverwriteMarks.traceInfo(author, id));
            int grace = TwohCorpsePower.of(author).traceTicks();
            long duration = Math.min(grace, OverwriteMarks.durationTicks(author));
            helper.assertValueEqual(initial.expiresAt(), start + duration, "B42 trace ends at the earlier deadline");
            if (defaultScale) {
                helper.assertValueEqual((long) grace, hasD4c ? 1600L : 1200L,
                        "B42 one equipped corpse part adds 20 seconds at the default scale");
            }
            remote.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.assertTrue(OverwriteMarks.resolveTrace(author, id) == null
                            && Objects.equals(OverwriteMarks.traceInfo(author, id), initial),
                    "B42 unload preserves metadata without resolving a target");
            clock.setGameTime(start + duration - 1);
            var tick = new ServerTickEvent.Post(() -> true, author.server);
            OverwriteMarks.onTick(tick);
            helper.assertTrue(OverwriteMarks.isVisible(author, id) && OverwriteMarks.hasPositionHistoryMark(remote),
                    "B42 trace must still be listed at the last tick of its window");
            clock.setGameTime(start + duration);
            OverwriteMarks.onTick(tick);
            helper.assertTrue(!OverwriteMarks.isTrace(author, id) && OverwriteMarks.marks(author).isEmpty()
                            && !OverwriteMarks.hasPositionHistoryMark(remote) && OverwriteMarks.version(author) == 0,
                    "B42 trace and its indexes must be cleared on the exact expiry tick");
        } finally {
            clock.setGameTime(start);
            discardEverywhere(helper, marked.getUUID());
        }
    }

    @GameTest(template = "empty", batch = "twohTrace", timeoutTicks = SOURCE_TIMEOUT_TICKS)
    public static void b42RealmSummonAdmitsGuestAndReturnsToItsOwnOrigin(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        withReadyNether(helper, level -> testRealmSummon(helper, level));
    }

    private static void testRealmSummon(GameTestHelper helper, ServerLevel nether) {
        var author = author(helper);
        if (TwohCorpseLimits.restrictionsEnabled()) giveLegs(author);
        var marked = helper.spawn(EntityType.COW, new BlockPos(3, 2, 0));
        var notPulled = helper.spawn(EntityType.PIG, new BlockPos(5, 2, 0));
        UUID id = marked.getUUID();
        UUID otherId = notPulled.getUUID();
        try {
            helper.assertTrue(OverwriteMarks.contact(author, marked) && OverwriteMarks.contact(author, notPulled),
                    "B42 realm needs prior live marks");
            var remote = travel(marked, nether, NETHER);
            travel(notPulled, nether, NETHER.add(3, 0, 0));
            var otherTrace = Objects.requireNonNull(OverwriteMarks.traceInfo(author, otherId));
            var remoteReturn = RealmRecovery.ReturnPoint.of(remote);
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(author), 60) && TwohRealm.isInOwnRealm(author),
                    "B42 realm fixture must use real owner admission");
            var session = TwohRealm.ownSessionId(author).orElseThrow();
            helper.assertTrue(OverwriteMarks.resolveTrace(author, id) == remote, "B42 the owner's trace survived realm entry");
            var authorOrigin = author.position();
            var approved = plan(author, "pos_pull", remote);
            helper.assertValueEqual(approved.status(), Status.OK, "B42 realm can summon a remote trace");
            var arrival = OverwritePosition.apply(approved.plan(), 0).targets().getFirst();
            var recovery = RealmRecovery.get(author.server);
            helper.assertTrue(RealmService.isInSession(arrival, session) && author.position().equals(authorOrigin)
                            && recovery.returnFor(arrival, session).orElseThrow().equals(remoteReturn),
                    "MB54: summoned entity must be inside the realm with its own remote return point");
            helper.assertTrue(RealmService.back(author), "B42 realm must close through the actual return path");
            var returned = nether.getEntity(id);
            helper.assertTrue(returned != null && RealmRecovery.ReturnPoint.of(returned).equals(remoteReturn)
                            && recovery.returnFor(returned).isEmpty(), "MB54: close must return the same mob to its exact prior world and location");
            helper.assertTrue(Objects.equals(OverwriteMarks.traceInfo(author, otherId), otherTrace),
                    "B42 unused traces survive realm return without resetting their grace");
        } finally {
            if (TwohRealm.isInOwnRealm(author)) RealmService.back(author);
            discardEverywhere(helper, id);
            discardEverywhere(helper, otherId);
        }
    }

    private static TwohMockPlayer author(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        author.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        author.setNoGravity(true);
        author.setYRot(-90);
        helper.getLevel().addNewPlayer(author);
        return author;
    }

    public static void giveLegs(TwohMockPlayer author) {
        author.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(TwohCorpseLimits.part("legs"))));
        author.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
    }

    private static OverwritePosition.Check plan(TwohMockPlayer author, String operation, LivingEntity target) {
        var definition = Objects.requireNonNull(OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(operation)));
        return OverwritePosition.plan(author, definition, List.of(target), PositionInput.Default.INSTANCE);
    }


    private static void withReadyNether(GameTestHelper helper, Consumer<ServerLevel> test) {
        withReadyNether(helper, (level, position) -> test.accept(level));
    }

    public static void withReadyNether(GameTestHelper helper, BiConsumer<ServerLevel, Vec3> test) {
        ServerLevel level = Objects.requireNonNull(helper.getLevel().getServer().getLevel(Level.NETHER));
        BlockPos point = BlockPos.containing(NETHER);
        ChunkPos chunk = new ChunkPos(point);
        UUID ticket = UUID.randomUUID();
        var chunks = level.getChunkSource();
        // FULL starts entity tracking without waiting for the surrounding entity-ticking chunks.
        chunks.addRegionTicket(SOURCE_TICKET, chunk, SOURCE_TICKET_DISTANCE, ticket, false);
        level.getChunkAt(point);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                chunks.getChunkNow(chunk.x, chunk.z) != null && level.areEntitiesLoaded(chunk.toLong()),
                "B42 native fixture is waiting for tracked Nether entities")).thenExecute(() -> {
            try {
                test.accept(level, NETHER);
            } finally {
                chunks.removeRegionTicket(SOURCE_TICKET, chunk, SOURCE_TICKET_DISTANCE, ticket, false);
            }
        }).thenSucceed();
    }

    private static LivingEntity travel(LivingEntity entity, ServerLevel destination, Vec3 point) {
        entity.setNoGravity(true);
        return (LivingEntity) Objects.requireNonNull(entity.changeDimension(new DimensionTransition(destination,
                point, Vec3.ZERO, 0, 0, DimensionTransition.PLACE_PORTAL_TICKET)));
    }

    private static void discardEverywhere(GameTestHelper helper, UUID identity) {
        for (ServerLevel level : helper.getLevel().getServer().getAllLevels()) {
            Entity entity = level.getEntity(identity);
            if (entity != null) entity.discard();
        }
    }
}
