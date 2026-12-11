package rotp.addons.madeinheaven.fate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.addons.madeinheaven.state.UniverseStage;

/**
 * When and for whom the new universe's visions of fate run (DESIGN D.2-D.3, DECISIONS rounds 2, 3 and 5), as pure
 * rules: survivors only, the reborn never; from the arrival through the running catch-up, and for the set minutes after
 * the new universe caught up; never during a cinematic; the user free until the completion. Survivors close to one
 * another share one vision. Plain arithmetic, so the contract runs it.
 */
public final class MihFateRules {
    public static final int TICKS_PER_SECOND = 20;
    public static final int TICKS_PER_MINUTE = 1200;
    public static final int LEAST_LEAD_SECONDS = 1;
    public static final int MOST_LEAD_SECONDS = 30;
    /** A cluster whose vision could not begin (its players held by another prediction) is asked again this soon. */
    public static final int RETRY_TICKS = 100;

    /** A player where he stands; {@code level} tells levels apart, and only players of one level share a vision. */
    public record Point(String level, double x, double y, double z) {}

    private MihFateRules() {}

    /**
     * Whether visions run now: while the catch-up runs (the cinematic is over, the user free), or after the completion
     * for {@code minutesAfterCompletion} (0: until the next reset). Not while a stopped catch-up waits, not in any
     * cinematic, not after a second reset.
     */
    public static boolean visionsRun(boolean enabled, UniverseStage stage, boolean catchUpRunning, boolean cinematic,
            long gameTime, long completedGameTime, int minutesAfterCompletion) {
        if (!enabled || cinematic) {
            return false;
        }
        if (stage == UniverseStage.CATCH_UP) {
            return catchUpRunning;
        }
        if (stage != UniverseStage.COMPLETE || completedGameTime < 0L) {
            return false;
        }
        return minutesAfterCompletion <= 0
                || gameTime - completedGameTime < (long) minutesAfterCompletion * TICKS_PER_MINUTE;
    }

    /** The user is free until the new universe reaches the original moment; from then fate is fixed for him too. */
    public static boolean userExempt(UniverseStage stage) {
        return stage == UniverseStage.CATCH_UP;
    }

    /** Who lived the cycle and so may be shown his fate: a survivor, alive, not watching, not reborn as a new person. */
    public static boolean eligible(boolean survivor, boolean reborn, boolean alive, boolean spectator) {
        return survivor && !reborn && alive && !spectator;
    }

    public static int leadTicks(int leadSeconds) {
        return Math.max(LEAST_LEAD_SECONDS, Math.min(MOST_LEAD_SECONDS, leadSeconds)) * TICKS_PER_SECOND;
    }

    /** Epitaph's own choice: the bodies slow only for a player alone on the server; with others there they are bound. */
    public static boolean slowed(int playersOnline) {
        return playersOnline == 1;
    }

    public static long nextDue(long now, int intervalSeconds) {
        return now + (long) Math.max(1, intervalSeconds) * TICKS_PER_SECOND;
    }

    /**
     * Groups players of one level who stand within {@code radius} of one another, directly or through others, as the
     * room of one vision; each group lists its players' indices in their order, the groups in the order of their first.
     */
    public static List<List<Integer>> clusters(List<Point> points, double radius) {
        int count = points.size();
        int[] parent = new int[count];
        for (int i = 0; i < count; i++) {
            parent[i] = i;
        }
        double reach = radius * radius;
        for (int i = 0; i < count; i++) {
            Point a = points.get(i);
            for (int j = i + 1; j < count; j++) {
                Point b = points.get(j);
                if (!a.level().equals(b.level())) {
                    continue;
                }
                double dx = a.x() - b.x();
                double dy = a.y() - b.y();
                double dz = a.z() - b.z();
                if (dx * dx + dy * dy + dz * dz <= reach) {
                    union(parent, i, j);
                }
            }
        }
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            groups.computeIfAbsent(find(parent, i), root -> new ArrayList<>()).add(i);
        }
        return List.copyOf(groups.values().stream().map(List::copyOf).toList());
    }

    /** The group whose vision is due first, -1 when none is due: a group is due once any of its players is. */
    public static int firstDue(List<List<Integer>> groups, long[] dueAt, long now) {
        int first = -1;
        long earliest = Long.MAX_VALUE;
        for (int group = 0; group < groups.size(); group++) {
            for (int index : groups.get(group)) {
                if (dueAt[index] <= now && dueAt[index] < earliest) {
                    earliest = dueAt[index];
                    first = group;
                }
            }
        }
        return first;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int rootA = find(parent, a);
        int rootB = find(parent, b);
        if (rootA != rootB) {
            parent[Math.max(rootA, rootB)] = Math.min(rootA, rootB);
        }
    }
}
