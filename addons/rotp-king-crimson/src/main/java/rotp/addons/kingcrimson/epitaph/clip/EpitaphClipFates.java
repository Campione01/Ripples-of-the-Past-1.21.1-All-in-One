package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.core.api.fate.LedgerSession;

public final class EpitaphClipFates {
    private static final List<Entry> RUNNING = new ArrayList<>();
    /**
     * The face of Epitaph on a caster whose prediction has ended while his vision plays on his client: kept while it
     * plays, as on one whose full prediction runs (the coordinator's ruling after pass 4d: the same rule in both forms).
     */
    private static final List<Mark> MARKS = new ArrayList<>();

    private record Mark(MinecraftServer server, UUID caster, java.util.Set<UUID> aimedAt, int until) {}

    /** How many of a clip's frames go out in a tick: ahead of his client, which plays one a tick (NH-14). */
    public static final int FRAMES_PER_TICK = 4;
    private static final List<Outgoing> OUTGOING = new ArrayList<>();

    private record Outgoing(MinecraftServer server, ServerPlayer caster, int session, java.util.ArrayDeque<CustomPacketPayload> frames,
            int queuedAt) {}

    /** The frames of a clip of that session, in order: the first ones now, the rest a few a tick. */
    public static void send(ServerPlayer caster, int session, List<? extends CustomPacketPayload> frames) {
        Outgoing outgoing = new Outgoing(caster.server, caster, session, new java.util.ArrayDeque<>(frames), caster.server.getTickCount());
        OUTGOING.removeIf(other -> other.caster == caster);
        if (sendSome(caster, outgoing)) {
            OUTGOING.add(outgoing);
        }
    }

    /** The frames of his clip of that session still to go out. */
    public static int pendingFrames(UUID caster, int session) {
        int pending = 0;
        for (Outgoing outgoing : OUTGOING) {
            if (outgoing.caster.getUUID().equals(caster) && outgoing.session == session) {
                pending += outgoing.frames.size();
            }
        }
        return pending;
    }

    /** The frames of his clip still to go out. */
    public static int pendingFrames(UUID caster) {
        int pending = 0;
        for (Outgoing outgoing : OUTGOING) {
            if (outgoing.caster.getUUID().equals(caster)) {
                pending += outgoing.frames.size();
            }
        }
        return pending;
    }

    // true while some are left
    private static boolean sendSome(ServerPlayer caster, Outgoing outgoing) {
        if (caster.connection == null || caster.hasDisconnected() || caster.isRemoved()) {
            return false;
        }
        for (int sent = 0; sent < FRAMES_PER_TICK && !outgoing.frames.isEmpty(); sent++) {
            PacketDistributor.sendToPlayer(caster, outgoing.frames.poll());
        }
        return !outgoing.frames.isEmpty();
    }

    private static final class Entry {
        private final UUID caster;
        private final int session;
        private final MinecraftServer server;
        private final @Nullable LedgerSession fate;
        /** Whether it shows what is done to the caster, and not what the one he pointed at does. */
        private final boolean aboutHim;
        /** The server tick by which it has been played to its end. */
        private final int until;
        private boolean showing = true;

        private Entry(ServerPlayer caster, int session, @Nullable LedgerSession fate, EpitaphClip clip, boolean aboutHim) {
            this.caster = caster.getUUID();
            this.session = session;
            this.server = caster.server;
            this.fate = fate;
            this.aboutHim = aboutHim;
            this.until = caster.server.getTickCount() + EpitaphClipView.playedAfter(clip.length());
        }

        // for so long what ends a clip finds it here: while its fate waits, and while it plays when it fixes nothing
        private boolean running() {
            return fate != null ? fate.running() : showing && server.getTickCount() < until;
        }

        private @Nullable ServerPlayer player() {
            for (var level : server.getAllLevels()) {
                if (level.getEntity(caster) instanceof ServerPlayer player) {
                    return player;
                }
            }
            return null;
        }

        private void closePresentation(EpitaphClipPayload.Reason reason) {
            // what is still to go out of this clip goes no more (R4-05); a later clip of his is another session's (N1)
            OUTGOING.removeIf(outgoing -> outgoing.caster.getUUID().equals(caster) && outgoing.session == session);
            if (!showing) {
                return;
            }
            showing = false;
            EpitaphClipSlowdown.endFor(session);
            // one who has died is told as well: else it would play on behind his death screen
            ServerPlayer player = player();
            if (player != null && !player.hasDisconnected() && player.connection != null) {
                PacketDistributor.sendToPlayer(player, EpitaphClipPayload.end(session, reason));
            }
        }
    }

    private EpitaphClipFates() {}

    /**
     * How a decided clip's fate is applied: it does not reach across a timeline's end (Made in Heaven's cut, completion or
     * second reset end it, all of it that waits void); a Bites the Dust rewind is no such end and keeps it (EP3-12).
     */
    public static rotp.core.api.fate.ApplyRequest request() {
        return rotp.core.api.fate.ApplyRequest.plain().voidingAtBarrier();
    }

    /**
     * A clip was decided now and is about to play.
     *
     * @param fate what it fixes; null when that is nothing
     * @param aboutHim whether it shows what is done to the caster; else it is about the one he pointed at
     */
    public static void add(ServerPlayer caster, int session, @Nullable LedgerSession fate, EpitaphClip clip, boolean aboutHim) {
        if (clip.length() > 0) {
            RUNNING.add(new Entry(caster, session, fate, clip, aboutHim));
        }
    }

    /**
     * Calls off the clip that plays for this caster when it is about the one he pointed at, for what comes for himself is to
     * be shown now. What it fixed of him stays. Whether it was called off.
     */
    public static boolean giveWay(ServerPlayer caster) {
        Entry playing = null;
        for (Entry entry : RUNNING) {
            if (entry.server == caster.server && entry.caster.equals(caster.getUUID())) {
                // the one decided last is the one that plays
                playing = entry;
            }
        }
        if (playing == null || playing.aboutHim) {
            return false;
        }
        playing.closePresentation(EpitaphClipPayload.Reason.CANCELLED);
        dropMark(caster.server, caster.getUUID());
        return true;
    }

    /** The caster's vision plays for so many server ticks from now: the face stays on him meanwhile. */
    public static void holdMark(ServerPlayer caster, java.util.Set<UUID> aimedAt, int ticks) {
        MARKS.removeIf(mark -> mark.server == caster.server && mark.caster.equals(caster.getUUID()));
        MARKS.add(new Mark(caster.server, caster.getUUID(), java.util.Set.copyOf(aimedAt), caster.server.getTickCount() + ticks));
    }

    /** Whether a decided clip of his still plays on his client: from its decision to the tick after its last. */
    public static boolean plays(ServerPlayer caster) {
        for (Mark mark : MARKS) {
            if (mark.server == caster.server && mark.caster.equals(caster.getUUID()) && caster.server.getTickCount() < mark.until) {
                return true;
            }
        }
        return false;
    }

    /** Whether the face on this caster is kept from that player: one his prediction was aimed at. */
    public static boolean markHiddenFrom(ServerPlayer caster, ServerPlayer from) {
        for (Mark mark : MARKS) {
            if (mark.server == caster.server && mark.caster.equals(caster.getUUID())) {
                return mark.aimedAt.contains(from.getUUID());
            }
        }
        return false;
    }

    private static void dropMark(MinecraftServer server, UUID caster) {
        for (Iterator<Mark> each = MARKS.iterator(); each.hasNext();) {
            Mark mark = each.next();
            if (mark.server == server && mark.caster.equals(caster)) {
                each.remove();
                // a prediction of his that began meanwhile holds the mark itself
                for (var level : server.getAllLevels()) {
                    if (level.getEntity(caster) instanceof ServerPlayer player
                            && rotp.addons.kingcrimson.epitaph.EpitaphSessions.of(player) == null) {
                        player.removeData(KingCrimsonAddon.EPITAPH_FORESEEING);
                    }
                }
            }
        }
    }

    public static void exemptEraser(UUID eraser) {
        for (Entry entry : RUNNING) {
            if (entry.fate != null && entry.fate.running()) {
                entry.fate.exempt(eraser, KingCrimsonAddon.id("time_erase"));
            }
            if (entry.caster.equals(eraser)) {
                entry.closePresentation(EpitaphClipPayload.Reason.ERASED);
            }
        }
        for (Mark mark : List.copyOf(MARKS)) {
            if (mark.caster.equals(eraser)) {
                dropMark(mark.server, eraser);
            }
        }
    }

    public static boolean endFor(ServerPlayer caster, ResourceLocation cause) {
        boolean ended = false;
        for (Iterator<Entry> each = RUNNING.iterator(); each.hasNext();) {
            Entry entry = each.next();
            if (entry.server == caster.server && entry.caster.equals(caster.getUUID())) {
                each.remove();
                if (entry.fate != null) {
                    entry.fate.end(cause);
                }
                entry.closePresentation(EpitaphClipPayload.Reason.CANCELLED);
                ended = true;
            }
        }
        dropMark(caster.server, caster.getUUID());
        return ended;
    }

    public static void tick(MinecraftServer server) {
        for (Iterator<Outgoing> each = OUTGOING.iterator(); each.hasNext();) {
            Outgoing outgoing = each.next();
            // the tick it was queued in sent its first ones already
            if (outgoing.server != server || outgoing.queuedAt == server.getTickCount()) {
                continue;
            }
            if (!sendSome(outgoing.caster, outgoing)) {
                each.remove();
            }
        }
        for (Mark mark : List.copyOf(MARKS)) {
            if (mark.server == server && server.getTickCount() >= mark.until) {
                dropMark(server, mark.caster);
            }
        }
        endForThoseWhoCannotForesee(server);
        for (Iterator<Entry> each = RUNNING.iterator(); each.hasNext();) {
            Entry entry = each.next();
            if (entry.server != server || entry.running()) {
                continue;
            }
            each.remove();
            // one that fixed nothing has been played: he is not told, for his countdown still runs
            if (entry.fate != null) {
                entry.closePresentation(EpitaphClipPayload.Reason.COMPLETE);
            }
        }
    }

    // Whatever took his life or King Crimson from him, for not everything that does says so: in Requiem's endless death the
    // death of the game is called off. What was fixed of one who only lost his Stand stays.
    private static void endForThoseWhoCannotForesee(MinecraftServer server) {
        for (Entry entry : List.copyOf(RUNNING)) {
            ServerPlayer player = entry.server == server && entry.showing ? entry.player() : null;
            if (player == null) {
                continue;
            }
            if (player.isDeadOrDying()) {
                endFor(player, KingCrimsonAddon.id("caster_died"));
            } else if (!KingCrimsonAddon.isKingCrimsonUser(player)) {
                entry.closePresentation(EpitaphClipPayload.Reason.CANCELLED);
                dropMark(server, entry.caster);
            }
        }
    }

    public static void clear() {
        OUTGOING.clear();
        RUNNING.clear();
        MARKS.clear();
    }
}
