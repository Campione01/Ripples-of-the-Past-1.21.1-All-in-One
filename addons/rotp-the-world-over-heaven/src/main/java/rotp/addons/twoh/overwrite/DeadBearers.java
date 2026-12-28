package rotp.addons.twoh.overwrite;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.race.RaceArchives;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.history.event.WorldRewindEvent;

/**
 * Ends the rows that the world keeps by a creature's id once the creature is dead. They wait for the server to stop: a
 * rewind can bring it back until then, and none reaches over a restart. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class DeadBearers {
    private static final Set<UUID> DEAD = new HashSet<>();

    private DeadBearers() {}

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity body && !(body instanceof ServerPlayer)
                && body.getRemovalReason() == Entity.RemovalReason.KILLED
                && event.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()
                && bears(level.getServer(), body.getUUID())) {
            DEAD.add(body.getUUID());
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()) {
            DEAD.remove(event.getEntity().getUUID());
        }
    }

    /** Whom it brought back may stand in a chunk that is not loaded, so nobody who died before it counts as dead. */
    @SubscribeEvent
    public static void onRewind(WorldRewindEvent.Post event) {
        DEAD.clear();
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        endAll(event.getServer());
    }

    /** A server that crashed never says it stops, and its world goes on from the last save, where they may be alive. */
    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        DEAD.clear();
    }

    static void endAll(MinecraftServer server) {
        for (UUID being : List.copyOf(DEAD)) {
            if (canReturn(server, being)) continue;
            StandOverwrites.forget(server, being);
            RaceWeaknesses.forget(server, being);
            RaceArchives.get(server).drop(being);
        }
        DEAD.clear();
    }

    private static boolean bears(MinecraftServer server, UUID being) {
        return StandOverwrites.knows(server, being) || RaceWeaknesses.knows(server, being)
                || RaceArchives.get(server).knows(being);
    }

    private static boolean canReturn(MinecraftServer server, UUID being) {
        var revivals = ReviveRecords.get(server);
        return revivals.hasDeadForIdentity(being) || revivals.hasSnapshots(being)
                || DisplacedPlayers.isErased(server, being) || ConversionService.concerns(server, being);
    }
}
