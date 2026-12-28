package rotp.addons.twoh.overwrite.conversion;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.entity.PlayerVessels.Binding;
import rotp.core.api.entity.PlayerVessels.Location;
import rotp.core.api.entity.PlayerVessels.Release;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;

/** The record of a form, its thing and the player in it are kept in three places, which a rewind does not take back alike. */
public final class ConversionRewind {
    private ConversionRewind() {}

    /** The thing or the new body of a being that a rewind to this point leaves alone. */
    public static boolean leaves(ServerLevel level, UUID thing, long rewindPoint, Rewinder rewinder) {
        Entry entry = ConversionLedger.get(level.getServer()).body(thing);
        return entry != null && !entry.subject.equals(thing) && leaves(level.getServer(), entry, rewindPoint, rewinder);
    }

    public static boolean leaves(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
        MinecraftServer server = level.getServer();
        Entry entry = ConversionLedger.get(server).block(level, pos);
        if (entry != null && leaves(server, entry, rewindPoint, rewinder)) return true;
        // Which being stands as a block where is in our records, and only a rewind of the whole world takes those back too.
        return !OverwriteRewind.takesRecordsBack(server, rewinder)
                && (entry != null && entry.walks() || ConversionSettling.hasLeftSince(level, pos, rewindPoint));
    }

    private static boolean leaves(MinecraftServer server, Entry entry, long rewindPoint, Rewinder rewinder) {
        if (TwohRewindJournal.touchedSince(server, entry.subject, rewindPoint)) return true;
        if (!entry.player) return false;
        ServerPlayer player = server.getPlayerList().getPlayer(entry.subject);
        return player != null ? TimeImmunities.exemptFromRewind(player, rewindPoint, rewinder)
                : TimeImmunities.exemptFromRewind(server.overworld(), entry.subject, rewindPoint, rewinder);
    }

    /** Beings the rewind left alone keep the form they have or have it no more, all others are what they were at the mark. */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        ConversionLedger before = ConversionLedger.get(server);
        return left -> {
            ConversionEvents.rewound(server);
            ConversionLedger now = ConversionLedger.get(server);
            Map<UUID, Entry> marked = new LinkedHashMap<>();
            now.entries().forEach(entry -> marked.put(entry.subject, entry));
            Set<UUID> beings = new LinkedHashSet<>(marked.keySet());
            before.entries().forEach(entry -> beings.add(entry.subject));
            if (now != before) {
                List<UUID> kept = beings.stream().filter(being -> keeps(left, being, before.subject(being), marked.get(being))).toList();
                kept.stream().map(marked::get).filter(Objects::nonNull).forEach(now::drop);
                kept.stream().map(before::subject).filter(Objects::nonNull).forEach(now::add);
                now.follow(before);
                // Whether a block was left alone is asked of the records, so all of them must tell of the present first.
                for (UUID being : kept) takeAway(left, before.subject(being), marked.get(being));
            }
            for (UUID being : beings) {
                Entry present = before.subject(being);
                if ((present != null ? present : marked.get(being)).player) align(server, being, present, false);
            }
        };
    }

    static void login(ServerPlayer player) {
        align(player.server, player.getUUID(), null, true);
    }

    private static boolean keeps(Left left, UUID being, @Nullable Entry present, @Nullable Entry marked) {
        return left.being(being) || leftAlone(left, present) || leftAlone(left, marked)
                || outOfReach(left, present) && outOfReach(left, marked);
    }

    /** Whether the rewind spared the thing, or whoever carries it. */
    private static boolean leftAlone(Left left, @Nullable Entry entry) {
        if (entry == null) return false;
        if (entry.site.entity() != null) return left.being(entry.site.entity());
        ServerLevel level = left.server().getLevel(entry.site.dimension());
        return level != null && entry.cells.stream().anyMatch(cell -> left.block(level, cell.pos()));
    }

    private static boolean outOfReach(Left left, @Nullable Entry entry) {
        return entry == null || !left.session().reaches(entry.site.dimension(), new ChunkPos(BlockPos.containing(entry.site.position())));
    }

    /** A block may have been moved since, or put into the world out of the hand; then it is there twice now. */
    private static boolean sameThing(@Nullable Entry present, Entry marked) {
        return present != null && present.phase == Phase.ACTIVE && present.token().equals(marked.token())
                && present.thing.kind() == marked.thing.kind() && present.cells.equals(marked.cells);
    }

    /** The rewind brought back what this being was at the mark. It is itself again, or something else by now. */
    private static void takeAway(Left left, @Nullable Entry present, @Nullable Entry marked) {
        if (marked != null && marked.walks()) {
            ServerLevel level = left.server().getLevel(marked.site.dimension());
            if (level != null && (present == null || !present.cells.equals(marked.cells))) {
                ConversionSettling.takeAway(level, marked, present != null && present.walks(), pos -> left.block(level, pos));
            }
            return;
        }
        if (marked == null || sameThing(present, marked) || marked.phase != Phase.ACTIVE || marked.player && !marked.vessel()) return;
        var seen = ConversionService.locate(left.server(), marked);
        if (seen.presence() != VesselLocations.Presence.PRESENT) return;
        ServerLevel level = left.server().getLevel(seen.site().dimension());
        // Where the block was left alone, somebody has put one of the same kind there since.
        if (marked.cells.stream().anyMatch(cell -> left.block(level, cell.pos()))) return;
        ConversionService.consume(level, seen.site(), marked);
    }

    /** The core keeps the binding in a file that always goes back with the world, and never takes a game mode back. */
    private static void align(MinecraftServer server, UUID id, @Nullable Entry former, boolean login) {
        Entry entry = ConversionLedger.get(server).subject(id);
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        Binding bound = PlayerVessels.binding(server, id).orElse(null);
        if (bound != null && !ConversionService.SOURCE.equals(bound.source())) return;
        if (inThing(entry)) {
            // The server died after his undo, but he had been saved since. His thing is all that is left of it.
            if (login && bound == null && entry.undoTo == 0 && !player.isSpectator()) return;
            if (bound != null && !bound.token().equals(entry.bindingToken)) {
                letGo(server, id, player, bound, login);
                bound = null;
            }
            Binding due = ConversionService.binding(server, entry);
            if (bound != null) PlayerVessels.updateAnchor(server, id, bound.token(), due.anchor());
            else {
                // At the mark he may still have had to be let out of what he was before.
                if (player != null) PlayerVessels.recover(player);
                PlayerVessels.importBinding(server, id, due);
            }
            if (player != null && (bound == null || !player.isSpectator())) PlayerVessels.recover(player);
        }
        else if (bound != null) letGo(server, id, player, bound, login);
        else if (inThing(former) && (player == null || player.isSpectator())) {
            // His form was taken back, his mode was not. The binding he had knows the mode.
            PlayerVessels.importBinding(server, id, ConversionService.binding(server, former));
            PlayerVessels.release(server, id, former.bindingToken, where(player, false));
        }
    }

    private static boolean inThing(@Nullable Entry entry) {
        return entry != null && entry.vessel() && (entry.phase == Phase.ACTIVE || entry.phase == Phase.PENDING_DEATH);
    }

    /**
     * After a rewind he is out of his thing already and keeps the mode he has now. At a login the core has just put him into
     * it again, and he gets back the mode he had before.
     */
    private static void letGo(MinecraftServer server, UUID id, @Nullable ServerPlayer player, Binding bound, boolean login) {
        GameType mode = player == null ? null : player.gameMode.getGameModeForPlayer();
        PlayerVessels.release(server, id, bound.token(), where(player, login));
        if (player != null && !login) player.setGameMode(mode);
    }

    /** Where he is. Of somebody who is away that is not known: in no world he is not moved, unless he cannot stand where he comes back. */
    private static Release where(@Nullable ServerPlayer player, boolean findSafePlace) {
        return player != null ? new Release(Location.of(player), findSafePlace)
                : new Release(new Location(ResourceKey.create(Registries.DIMENSION, ConversionService.SOURCE), Vec3.ZERO), true);
    }
}
