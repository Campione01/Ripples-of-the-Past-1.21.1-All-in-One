package rotp.addons.twoh.overwrite.undo;

import java.util.HashSet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.IOUtilities;
import rotp.addons.twoh.overwrite.KeptBodies;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.mixin.DataStorageAccessor;

/** For GameTests that need the files of all ledgers as the next server reads them. */
public final class UndoFixtures {
    private UndoFixtures() {}

    /** The server was stopped and started again. */
    public static void restart(ServerLevel level) {
        var server = level.getServer();
        LedgerData.stopped(server);
        server.getAllLevels().forEach(each -> each.getDataStorage().save());
        crash(level);
    }

    /** The server died: only what had reached the disk is left, here and in the core's files that belong to it. */
    public static void crash(ServerLevel level) {
        IOUtilities.waitUntilIOWorkerComplete();
        KeptBodies.letGo();
        var along = new HashSet<String>();
        for (var each : level.getServer().getAllLevels()) {
            ((DataStorageAccessor) each.getDataStorage()).rotpTwoh$cache().values().removeIf(data -> {
                if (!(data instanceof LedgerData<?> ledger)) return false;
                along.addAll(ledger.writtenAlong());
                return true;
            });
        }
        ((DataStorageAccessor) level.getServer().overworld().getDataStorage()).rotpTwoh$cache().keySet().removeAll(along);
    }

    public static boolean onDisk(ServerLevel level, ChunkPos chunk) {
        return !CoveredCells.unsaved(level, chunk);
    }
}
