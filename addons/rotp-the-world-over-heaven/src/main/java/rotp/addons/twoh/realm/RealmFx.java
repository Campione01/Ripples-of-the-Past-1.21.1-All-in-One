package rotp.addons.twoh.realm;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.net.RealmFxPayload;

/** Server-side delivery of realm cues. The session supplies the participants and retains the rift opening cue. */
public final class RealmFx {
    // The origin effects use the same 96-block viewing distance as the rift renderer.
    private static final double ORIGIN_RANGE = 96.0;

    private RealmFx() {}

    public static void send(ServerPlayer player, RealmFxPayload cue) {
        if (player.connection != null && player.connection.hasChannel(RealmFxPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, cue);
        }
    }

    public static void trackingCaster(Entity caster, RealmFxPayload cue) {
        if (caster.level() instanceof ServerLevel level) {
            participants(level.getChunkSource().chunkMap.getPlayersWatching(caster), cue);
            if (caster instanceof ServerPlayer player) {
                send(player, cue);
            }
        }
    }

    public static void participants(Iterable<? extends ServerPlayer> players, RealmFxPayload cue) {
        for (ServerPlayer player : players) {
            send(player, cue);
        }
    }

    /** Capture the origin world's opening time once; reuse the result when a new player starts watching. */
    public static RealmFxPayload riftCue(ServerLevel origin, Vec3 at, float radius, long session) {
        return RealmFxPayload.rift(at, radius, session, origin.getGameTime());
    }

    public static List<ServerPlayer> originWatchers(ServerLevel origin, Vec3 at) {
        var chunk = new ChunkPos(BlockPos.containing(at));
        return origin.getChunkSource().chunkMap.getPlayers(chunk, false).stream()
                .filter(player -> player.connection != null
                        && player.distanceToSqr(at) <= ORIGIN_RANGE * ORIGIN_RANGE)
                .toList();
    }

    public static void trackingOrigin(ServerLevel origin, Vec3 at, RealmFxPayload cue) {
        participants(originWatchers(origin, at), cue);
    }
}
