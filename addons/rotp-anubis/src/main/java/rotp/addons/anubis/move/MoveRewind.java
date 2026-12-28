package rotp.addons.anubis.move;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.host.Hosts;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;

/**
 * Learns from everybody who turns time back which players are back at the mark and what they carried then, and has it settled
 * ({@link Settling}) once nothing takes the rewind back any more. For the core's rewinds, of the whole world or of Return to Zero's
 * square, it remembers that itself; Mandom's samples have it in what is saved with a player ({@link SavedAlong}). Server thread only.
 */
final class MoveRewind implements HistoryParticipant {
    static final String MANDOM_MOD = "rotp_mandom";
    static final ResourceLocation MANDOM = ResourceLocation.fromNamespaceAndPath(MANDOM_MOD, "time_rewind");
    static final ResourceLocation RETURN_TO_ZERO = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
    private static final ResourceLocation ID = AnubisAddon.id("moves");

    private final HostTrail trail;
    /** Everybody who is back, of one server tick: a rewind that fails says so to nobody. */
    private final Map<UUID, Carried> back = new HashMap<>();
    private int backAtServerTick;
    /** By the open session, what everybody carried at its mark, or as they came if that was later. */
    final Map<HistorySession, Map<UUID, Carried>> marks = new HashMap<>();

    MoveRewind(HostTrail trail) {
        this.trail = trail;
    }

    private void isBack(ServerPlayer player, @Nullable Carried then) {
        int now = player.server.getTickCount();
        if (now != backAtServerTick) {
            back.clear();
            backAtServerTick = now;
        }
        if (then != null) {
            back.put(player.getUUID(), then);
        }
    }

    private void settle(MinecraftServer server, Map<UUID, Carried> absent) {
        Map<UUID, Carried> present = backAtServerTick == server.getTickCount() ? Map.copyOf(back) : Map.of();
        back.clear();
        new Settling(server, trail, present, absent).run();
    }

    void forgetAll() {
        back.clear();
        marks.clear();
    }

    // -- What the core turns back -----------------------------------------------------------------------------------------

    @Override
    public ResourceLocation id() {
        return ID;
    }

    /** It lies here and not with the session, for that takes no more once the mark is made, and not everybody is here yet. */
    @Override
    @Nullable
    public CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
        marks.put(session, new HashMap<>());
        rememberWhoeverIsNew(server);
        return null;
    }

    /** Nothing of ours changes before the rewind stands. */
    @Override
    @Nullable
    public AtomicRollbackJournal.Entry prepareRestore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
            RewindRequest request) {
        return null;
    }

    void onServerTick(ServerTickEvent.Pre event) {
        // Asked, not told: of the marks that come and go in a chain the core says nothing when they are closed.
        marks.keySet().removeIf(session -> session.state() == HistorySession.State.CLOSED);
        rememberWhoeverIsNew(event.getServer());
        OwedHome.look(event.getServer());
    }

    /** A move before a player reached the square must not move the spirit back to its former host. */
    private void rememberWhoeverIsNew(MinecraftServer server) {
        marks.forEach((session, known) -> {
            Set<UUID> inSquare = session instanceof WholeWorldSession zero && RETURN_TO_ZERO.equals(zero.source())
                    ? zero.playersReached() : null;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (inSquare == null || inSquare.contains(player.getUUID())) {
                    known.computeIfAbsent(player.getUUID(), id -> Carried.by(player, trail.mark()));
                }
            }
        });
    }

    @Override
    public void afterPlayerRestored(ServerPlayer player, HistorySession session, RewindRequest request) {
        Map<UUID, Carried> known = marks.getOrDefault(session, Map.of());
        Carried then = known.get(player.getUUID());
        if (RETURN_TO_ZERO.equals(session.source()) && then != null && then.homeSlot() != Carried.NO_SLOT) {
            Carried atMark = known.get(session.owner());
            if (atMark != null && atMark.mark() < then.mark()) {
                restoreDisplacedSteel(player, atMark.mark(), then);
            }
        }
        isBack(player, then);
    }

    // The core samples a player's bag at first use, even outside. If the spirit moved before entry, its protected
    // host displaces the plain copy of that same blade into the old host's slot. Only exchange that exact pair.
    private void restoreDisplacedSteel(ServerPlayer player, int mark, Carried entry) {
        var moves = trail.since(mark).stream()
                .filter(move -> move.number() < entry.mark() && move.by().equals(player.getUUID())).toList();
        if (moves.isEmpty()) return;
        ItemStack old = steel(moves.getFirst().from());
        ItemStack host = steel(moves.getLast().into());
        if (!ItemStack.matches(steel(entry.in(entry.homeSlot(), player)), host)) return;
        var bag = player.getInventory();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            if (ItemStack.matches(bag.getItem(slot), host) && ItemStack.matches(steel(entry.in(slot, player)), old)) {
                bag.setItem(slot, old);
                return;
            }
        }
    }

    private static ItemStack steel(ItemStack sword) {
        ItemStack plain = sword.copy();
        Dwellings.leave(plain);
        Hosts.kindOf(plain).setBare(plain, false);
        return plain;
    }

    void onWorldRewound(WorldRewindEvent.Post event) {
        Map<UUID, Carried> absent = new HashMap<>(marks.getOrDefault(event.getSession(), Map.of()));
        absent.keySet().removeIf(id -> event.getServer().getPlayerList().getPlayer(id) != null
                || event.getRequest().untouched().contains(id));
        settle(event.getServer(), absent);
    }

    // -- A part of it -----------------------------------------------------------------------------------------------------

    void onRewound(RewindAppliedEvent event) {
        if (MANDOM.equals(event.getSource())) {
            for (ServerPlayer player : event.getLevel().players()) {
                isBack(player, SavedAlong.wentBackTo(player));
            }
            settle(event.getLevel().getServer(), Map.of());
        } else if (RETURN_TO_ZERO.equals(event.getSource())) {
            settle(event.getLevel().getServer(), backWhenTheyReturn(event));
        }
    }

    /** The core says who is back only of players who are here, so whoever has left is asked of the open session itself. */
    private Map<UUID, Carried> backWhenTheyReturn(RewindAppliedEvent event) {
        Rewinder rewinder = event.asRewinder();
        PlayerList here = event.getLevel().getServer().getPlayerList();
        Map<UUID, Carried> absent = new HashMap<>();
        marks.forEach((session, known) -> {
            if (session instanceof WholeWorldSession zero && RETURN_TO_ZERO.equals(zero.source())
                    && Objects.equals(zero.owner(), rewinder.user())) {
                for (UUID id : zero.playersReached()) {
                    Carried then = known.get(id);
                    if (then != null && here.getPlayer(id) == null
                            && !TimeImmunities.exemptFromRewind(event.getLevel(), id, event.getRewindPoint(), rewinder)) {
                        absent.put(id, then);
                    }
                }
            }
        });
        return absent;
    }
}
