package rotp.addons.twoh.overwrite.rewind;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohOperatorOverwrites.Query;
import rotp.addons.twoh.TwohOperatorOverwrites.Row;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * Which writes since its moment a Return to Zero has undone before it plans what goes back, so that it may take along what
 * they were made on. It answers for that one rewind and only within its tick. Server thread.
 */
final class ZeroedWrites {
    private final MinecraftServer server;
    private final Rewinder rewinder;
    private final long momentGameTime;
    private final Set<UUID> players;
    private final List<Row> before;
    /** When the undone writes were made, by the beings they were made on. */
    private final Map<UUID, Set<Long>> onBeings = new HashMap<>();
    /** When those were made that name nobody: writes on blocks and things. */
    private final Set<Long> onOthers = new HashSet<>();
    private final Set<UUID> stillWrittenOn = new HashSet<>();
    /** The journal's targets that the undos have touched; null until all is undone. */
    @Nullable
    private Set<?> touched;

    /**
     * Before anything is undone.
     *
     * @param momentGameTime in ticks
     * @param players        those who go back, also who has logged off
     */
    ZeroedWrites(MinecraftServer server, Rewinder rewinder, long momentGameTime, Set<UUID> players) {
        this.server = server;
        this.rewinder = rewinder;
        this.momentGameTime = momentGameTime;
        this.players = players;
        before = writtenSince();
    }

    /**
     * Once all is undone that can be. Until then it answers nobody.
     *
     * @param touched the journal's targets that the undos have touched
     */
    void settle(Set<?> touched) {
        var standing = writtenSince();
        var left = standing.stream().map(Row::id).collect(Collectors.toSet());
        for (Row row : before) {
            if (left.contains(row.id())) continue;
            if (row.beings().isEmpty()) onOthers.add(row.created());
            for (UUID being : row.beings()) onBeings.computeIfAbsent(being, first -> new HashSet<>()).add(row.created());
        }
        for (Row row : standing) {
            // Of two writes in one tick nobody can say which of them has touched a block.
            if (row.beings().isEmpty()) onOthers.remove(row.created());
            stillWrittenOn.addAll(row.beings());
        }
        this.touched = touched;
    }

    private List<Row> writtenSince() {
        return TwohOperatorOverwrites.list(new Query(server, null, null, null)).stream()
                .filter(row -> row.created() > momentGameTime).toList();
    }

    boolean answers(Rewinder asking, long rewindPoint) {
        return touched != null && rewinder.equals(asking) && momentGameTime == rewindPoint;
    }

    /** @param target one of the journal's */
    boolean hasTouched(Object target) {
        return touched != null && touched.contains(target);
    }

    boolean mayTakeBack(UUID writer) {
        return OverwriteRewind.mayZero(rewinder, writer);
    }

    /** Whether this is one of the players who go back. Of one who has logged off there is no body to see it by. */
    boolean isPlayer(UUID being) {
        return players.contains(being);
    }

    /** Whether a write since the moment still stands on this being, whoever made it. */
    boolean isStillWrittenOn(UUID being) {
        return stillWrittenOn.contains(being);
    }

    /**
     * Whether a write of that tick on this target is undone.
     *
     * @param being   null for a block
     * @param unnamed whether a write that names nobody can have been made on it: it is a block or a thing that the undos touched
     */
    boolean undid(@Nullable UUID being, long at, boolean unnamed) {
        return being != null && onBeings.getOrDefault(being, Set.of()).contains(at) || unnamed && onOthers.contains(at);
    }
}
