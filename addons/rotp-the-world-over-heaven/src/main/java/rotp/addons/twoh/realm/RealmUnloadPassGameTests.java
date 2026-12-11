package rotp.addons.twoh.realm;

import java.util.Queue;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.realm.mixin.ChunkMapUnloadAccess;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealmUnloadPassGameTests {
    private static final int RUNAWAY_CAP = 5_000;

    private RealmUnloadPassGameTests() {}

    /**
     * A holder revived after its unload was queued, and referenced by generation again, leaves a vanilla task that
     * queues itself on every run. A pass that never runs out of time must still end after one run of each task.
     */
    @GameTest(template = "empty", batch = "twoh_unload_pass")
    public static void unloadPassRunsAQueuedTaskOnlyOnce(GameTestHelper helper) {
        var map = helper.getLevel().getChunkSource().chunkMap;
        var access = (ChunkMapUnloadAccess) map;
        Queue<Runnable> queue = access.twoh$unloadQueue();
        int[] ordinary = {0};
        int[] requeued = {0};
        Runnable[] stale = new Runnable[1];
        stale[0] = () -> {
            if (++requeued[0] < RUNAWAY_CAP) queue.add(stale[0]);
        };
        queue.add(stale[0]);
        queue.add(() -> ordinary[0]++);
        int staleRuns;
        int ordinaryRuns;
        try {
            access.twoh$tick(() -> true);
        } finally {
            staleRuns = requeued[0];
            ordinaryRuns = ordinary[0];
            requeued[0] = RUNAWAY_CAP;
            while (queue.remove(stale[0])) {
                // The copy the last run queued must not outlive the test.
            }
        }
        helper.assertTrue(staleRuns == 1, "UNLOAD_PASS_RAN_A_REQUEUED_TASK_" + staleRuns + "_TIMES");
        helper.assertTrue(ordinaryRuns == 1, "UNLOAD_PASS_DID_NOT_RUN_AN_ORDINARY_TASK_" + ordinaryRuns);
        helper.succeed();
    }
}
