package rotp.addons.twoh.timeflow;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Predicate;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.time.TimeFlowFields;

/**
 * The time-flow scopes went from TWOH's own lambdas to the core's regions so a client can draw their real shape
 * (coordinator 2026-12-13). The server must count the same chunks as inside: for an area, a dimension, the universe
 * and the realm, the old scope (kept here as it was) and TwohTimeFlow.scope answer alike in the field's own level and
 * another, under a policy that admits every dimension and one that admits only the field's, on both sides of every
 * edge and corner, across chunk boundaries and out at the world's edge. The realm is compared on the cells its arenas
 * really take, at every radius the settings allow. A real session, its arena and its close are
 * TwohOverwriteRuntimeGameTests' A62_REALM checks.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowScopeGameTests {
    private static final String BATCH = "twoh_time_flow_scope";
    private static final int WORLD_EDGE_CHUNK = 1_875_000;

    private TimeFlowScopeGameTests() {}

    /**
     * field()'s scope before 2026-12-13: every boundary behind the policy's dimension gate, the realm opaque. The realm
     * also asked TwohRealm.isSessionLive, which holds for as long as the field is mounted: the session's close removes
     * its fields before the session leaves the live ones (RealmService.finish, TwohWorldRuleConnections).
     */
    private static TimeFlowFields.Scope before(Scope kind, ServerLevel origin, ChunkPos center, int radiusChunks,
            @Nullable TwohRealm.ArenaGeometry arena, Predicate<ServerLevel> allowed) {
        ResourceKey<Level> dimension = origin.dimension();
        TimeFlowFields.Scope boundary = switch (kind) {
            case AREA -> TimeFlowFields.Scope.area(dimension, center, radiusChunks);
            case DIMENSION -> TimeFlowFields.Scope.dimension(dimension);
            case UNIVERSE -> TimeFlowFields.Scope.universe();
            case REALM -> (level, x, z) -> level == origin && intersects(arena, x, z);
            case SERVER -> null;
        };
        return (level, x, z) -> allowed.test(level) && boundary.covers(level, x, z);
    }

    private static boolean intersects(TwohRealm.ArenaGeometry arena, int x, int z) {
        double minX = x * 16.0;
        double minZ = z * 16.0;
        double dx = Math.clamp(arena.centre().x, minX, minX + 16) - arena.centre().x;
        double dz = Math.clamp(arena.centre().z, minZ, minZ + 16) - arena.centre().z;
        return dx * dx + dz * dz <= arena.radius() * arena.radius();
    }

    /** Counts what both scopes answer over the chunks given, and the first chunk where they part. */
    private static final class Tally {
        int compared;
        int inside;
        @Nullable
        String parted;

        /** In the field's own level a bounded scope must have chunks on both sides of its edge among those compared. */
        void compare(String label, TimeFlowFields.Scope old, TimeFlowFields.Scope now, ServerLevel level,
                TreeSet<Integer> xs, TreeSet<Integer> zs, boolean crossesEdge) {
            int in = 0;
            int out = 0;
            for (int x : xs) {
                for (int z : zs) {
                    boolean was = old.covers(level, x, z);
                    boolean is = now.covers(level, x, z);
                    compared++;
                    if (is) {
                        inside++;
                        in++;
                    }
                    else {
                        out++;
                    }
                    if (was != is && parted == null) {
                        parted = label + " in " + level.dimension().location() + " at chunk " + x + "," + z + ": was "
                                + was + ", now " + is;
                    }
                }
            }
            if (parted == null && crossesEdge && (in == 0 || out == 0)) {
                parted = label + " never crosses its boundary in the chunks compared";
            }
        }
    }

    /** Chunks two either side of each edge and around the middle, without wrapping past the int range. */
    private static TreeSet<Integer> around(long first, long last) {
        var out = new TreeSet<Integer>();
        long middle = Math.floorDiv(first + last, 2);
        for (long edge : new long[] {first, last, middle}) {
            for (long d = -2; d <= 2; d++) {
                out.add((int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, edge + d)));
            }
        }
        return out;
    }

    /** Every chunk from two before the first to two past the last. */
    private static TreeSet<Integer> span(long first, long last) {
        var out = new TreeSet<Integer>();
        for (long c = first - 2; c <= last + 2; c++) {
            out.add((int) c);
        }
        return out;
    }

    private static ServerLevel otherLevel(ServerLevel origin) {
        ServerLevel nether = origin.getServer().getLevel(Level.NETHER);
        if (nether != null && nether != origin) return nether;
        for (ServerLevel level : origin.getServer().getAllLevels()) {
            if (level != origin) return level;
        }
        throw new IllegalStateException("The GameTest server has a single level");
    }

    private static List<Predicate<ServerLevel>> policies(ServerLevel origin) {
        ResourceKey<Level> own = origin.dimension();
        return List.of(level -> true, level -> level.dimension().equals(own));
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowRegionsCountTheChunksTheGateCounted(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerLevel other = otherLevel(origin);
        var tally = new Tally();
        List<ChunkPos> centres = List.of(new ChunkPos(0, 0), new ChunkPos(-1, -1), new ChunkPos(5, -3),
                new ChunkPos(-WORLD_EDGE_CHUNK, WORLD_EDGE_CHUNK - 1), new ChunkPos(WORLD_EDGE_CHUNK - 1, -WORLD_EDGE_CHUNK));
        int[] radii = {0, 1, 7, 24, 4096, TimeFlowSpec.MAX_RADIUS_CHUNKS};
        for (Predicate<ServerLevel> allowed : policies(origin)) {
            for (ChunkPos centre : centres) {
                for (int radius : radii) {
                    var old = before(Scope.AREA, origin, centre, radius, null, allowed);
                    var now = TwohTimeFlow.scope(Scope.AREA, origin.dimension(), centre, radius, null, allowed);
                    long firstX = (long) centre.x - radius;
                    long lastX = (long) centre.x + radius;
                    long firstZ = (long) centre.z - radius;
                    long lastZ = (long) centre.z + radius;
                    var xs = radius <= 24 ? span(firstX, lastX) : around(firstX, lastX);
                    var zs = radius <= 24 ? span(firstZ, lastZ) : around(firstZ, lastZ);
                    String label = "area r" + radius + " at " + centre;
                    tally.compare(label, old, now, origin, xs, zs, true);
                    tally.compare(label, old, now, other, xs, zs, false);
                }
            }
            var xs = around(-WORLD_EDGE_CHUNK, WORLD_EDGE_CHUNK);
            xs.addAll(List.of(Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE));
            for (Scope kind : List.of(Scope.DIMENSION, Scope.UNIVERSE)) {
                var old = before(kind, origin, ChunkPos.ZERO, 0, null, allowed);
                var now = TwohTimeFlow.scope(kind, origin.dimension(), ChunkPos.ZERO, 0, null, allowed);
                tally.compare(kind.name(), old, now, origin, xs, xs, false);
                tally.compare(kind.name(), old, now, other, xs, xs, false);
            }
        }
        helper.assertTrue(tally.parted == null, "TIME_FLOW_REGION_MEMBERSHIP_CHANGED: " + tally.parted);
        helper.assertTrue(tally.compared > 50_000 && tally.inside > 10_000,
                "TIME_FLOW_REGION_MEMBERSHIP_TOO_FEW: " + tally.compared + " compared, " + tally.inside + " inside");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowRealmCircleCountsTheArenaChunks(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerLevel other = otherLevel(origin);
        var arenas = new ArrayList<TwohRealm.ArenaGeometry>();
        // A session's arena is centred on a cell, k * 1024 + 8.5 on each axis with k below 28000
        // (RealmService.centreForSlot), and its radius is the settings' arena radius, 1 to 256 (TwohRealm.Settings).
        double lastCell = 27_999 * 1024 + 8.5;
        List<Vec3> cells = List.of(new Vec3(8.5, 65, 8.5), new Vec3(lastCell, 65, 8.5), new Vec3(8.5, 65, lastCell),
                new Vec3(5 * 1024 + 8.5, 65, lastCell), new Vec3(lastCell, 65, lastCell));
        var radii = new ArrayList<Double>(List.of(1.5, 7.5, 7.999, 8.0001, 15.5, 100.25, 255.75,
                TwohRealm.settings().arenaRadius()));
        for (int radius = 1; radius <= 256; radius++) {
            radii.add((double) radius);
        }
        for (Vec3 cell : cells) {
            for (double radius : radii) {
                arenas.add(new TwohRealm.ArenaGeometry(cell, radius));
            }
        }
        // Off the cells, the hard cases: a circle touching chunk edges exactly, centred on a chunk corner, of no radius,
        // and on negative coordinates out at the world's edge.
        arenas.addAll(List.of(new TwohRealm.ArenaGeometry(new Vec3(8, 65, 8), 8),
                new TwohRealm.ArenaGeometry(new Vec3(16, 65, 16), 16), new TwohRealm.ArenaGeometry(new Vec3(0, 65, 0), 0),
                new TwohRealm.ArenaGeometry(new Vec3(8.5, 65, 8.5), 0),
                new TwohRealm.ArenaGeometry(new Vec3(-0.5, 65, 31.5), 47.5),
                new TwohRealm.ArenaGeometry(new Vec3(-8.5, 65, -8.5), 23.999),
                new TwohRealm.ArenaGeometry(new Vec3(-29_999_991.5, 65, 29_999_991.5), 100.25)));
        var tally = new Tally();
        for (Predicate<ServerLevel> allowed : policies(origin)) {
            for (var arena : arenas) {
                var old = before(Scope.REALM, origin, ChunkPos.ZERO, 0, arena, allowed);
                var now = TwohTimeFlow.scope(Scope.REALM, origin.dimension(), ChunkPos.ZERO, 0, arena, allowed);
                var xs = span(Math.floorDiv((long) Math.floor(arena.centre().x - arena.radius()), 16),
                        Math.floorDiv((long) Math.floor(arena.centre().x + arena.radius()), 16));
                var zs = span(Math.floorDiv((long) Math.floor(arena.centre().z - arena.radius()), 16),
                        Math.floorDiv((long) Math.floor(arena.centre().z + arena.radius()), 16));
                String label = "realm r" + arena.radius() + " at " + arena.centre();
                tally.compare(label, old, now, origin, xs, zs, true);
                tally.compare(label, old, now, other, xs, zs, false);
            }
        }
        helper.assertTrue(tally.parted == null, "TIME_FLOW_REALM_MEMBERSHIP_CHANGED: " + tally.parted);
        helper.assertTrue(tally.compared > 1_000_000 && tally.inside > 300_000,
                "TIME_FLOW_REALM_MEMBERSHIP_TOO_FEW: " + tally.compared + " compared, " + tally.inside + " inside");
        helper.succeed();
    }
}
