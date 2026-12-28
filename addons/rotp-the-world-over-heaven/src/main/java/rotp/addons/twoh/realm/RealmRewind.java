package rotp.addons.twoh.realm;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * Nobody else turns back an arena that is open, however many parts of the Saint's Corpse they have: its ground stays, whoever is in it
 * stays in there as he is, and no second one of him is put back at home. The rewind of a place by The World Over Heaven itself goes on.
 * One that has ended since is turned back like any other place, and whoever and whatever was in it comes home once more.
 */
public final class RealmRewind {
    private RealmRewind() {}

    static void register() {
        var owner = TheWorldOverHeavenAddon.id("dark_dimension");
        TimeImmunities.registerRewindBlocks(owner, RealmRewind::leavesBlock);
        TimeImmunities.registerRewindEntities(owner, RealmRewind::leavesBeing);
        NeoForge.EVENT_BUS.addListener(WorldRewindEvent.Pre.class,
                event -> RealmService.beforeRewind(event.getServer(), event.getMarkGameTime()));
    }

    /** Whether the block lies in an arena that is open, so that they leave it as it is, whatever moment they go back to. Server side. */
    public static boolean leavesBlock(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
        // Asked for every block of the world that has changed since.
        return level.dimension() == TwohRealm.DIMENSION && RealmService.isGroundInUse(level, pos) && isOfAnother(rewinder);
    }

    private static boolean leavesBeing(ServerLevel level, UUID id, long rewindPoint, Rewinder rewinder) {
        return RealmService.isKeptByArena(level, id, rewindPoint) && isOfAnother(rewinder);
    }

    private static boolean isOfAnother(Rewinder rewinder) {
        return TwohConfig.timeImmunity() && !rewinder.source().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID);
    }
}
