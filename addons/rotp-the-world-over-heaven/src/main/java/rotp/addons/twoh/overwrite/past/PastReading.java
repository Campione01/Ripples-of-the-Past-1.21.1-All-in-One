package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.past.PastDeed.Born;
import rotp.addons.twoh.overwrite.past.PastDeed.Built;
import rotp.addons.twoh.overwrite.past.PastDeed.Chased;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastDeed.Named;
import rotp.addons.twoh.overwrite.past.PastDeed.StandGained;
import rotp.addons.twoh.overwrite.past.PastDeed.Tamed;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;
import rotp.addons.twoh.overwrite.past.PastLine.State;
import rotp.addons.twoh.overwrite.past.PastSubject.Live;

/**
 * Puts a past together for one reader. What the game shows is told by the entry of the log that brought it about, if there is
 * one, and by a line of its own otherwise.
 */
final class PastReading {
    /** What goes on right now stands before everything that is over. */
    private static final List<Live> GOING_ON = List.of(Live.GRUDGE, Live.RIDING, Live.LEASH);
    /** And what has no time after it, where it comes from last. A grudge against nobody is nothing that goes on. */
    private static final List<Live> STANDING = List.of(Live.TRADE, Live.OWNER, Live.GRUDGE, Live.NAME, Live.STAND, Live.RACE,
            Live.CONVERSION, Live.AGE, Live.ORIGIN);

    private final ServerPlayer reader;
    private final LivingEntity being;
    private final PastLog log;
    private final PastChoices choices;
    private final long now;
    /** What the game shows and no entry tells. */
    private final Map<PastSubject, PastFact> present;
    /** What was written over the present and still shows in it. */
    private final Map<PastSubject, PastRewrite> rewritten = new LinkedHashMap<>();

    PastReading(ServerPlayer reader, LivingEntity being) {
        this.reader = reader;
        this.being = being;
        log = log(being);
        choices = new PastChoices(reader, being, log);
        now = PastWatch.now(being);
        present = PastPresent.all(being, reader);
        for (PastRewrite rewrite : log.rewrites()) {
            PastSubject line = rewrite.subject();
            if (line.live() == null) continue;
            rewritten.remove(line);
            if (PastPresent.isStill(rewrite.now(), present.get(line))) rewritten.put(line, rewrite);
        }
    }

    private static PastLog log(LivingEntity being) {
        PastLog log = PastLogs.of(being);
        if (log == null) return new PastLog();
        log.forgetUndone(being.getServer());
        return log;
    }

    List<PastLine> lines() {
        var timed = new ArrayList<PastLine>();
        for (PastEntry entry : log.entries().reversed()) timed.add(entry(entry));
        // Everybody knows their own Stand; only how they came by it is told.
        if (being == reader) present.remove(Live.STAND.subject());
        else timed.addAll(blowsOnTheReader());
        timed.sort(Comparator.comparingLong(PastLine::agoTicks));
        var lines = new ArrayList<PastLine>();
        GOING_ON.forEach(line -> addLive(lines, line, true));
        lines.addAll(timed);
        STANDING.forEach(line -> addLive(lines, line, false));
        return lines;
    }

    private PastLine entry(PastEntry entry) {
        PastFact told = PastTold.of(entry);
        PastRewrite rewrite = log.rewriteOf(PastSubject.entry(entry.key()));
        Live line = entry.undoneBy().isPresent() ? null : tells(entry.deed(), told, rewrite == null ? told : rewrite.now());
        if (line != null) present.remove(line.subject());
        return line(being, log, choices, entry, line == null ? PastTold.over(told) : told, line);
    }

    /**
     * The line of the present that this entry tells as well, when what it says is still so.
     *
     * @param told what happened
     * @param says what the past says of it by now
     */
    @Nullable
    private Live tells(PastDeed deed, PastFact told, PastFact says) {
        Live line = switch (deed) {
            case Built built -> Live.ORIGIN;
            case Born born -> Live.ORIGIN;
            case Named named -> Live.NAME;
            case Converted converted -> Live.CONVERSION;
            case Chased chased -> Live.GRUDGE;
            case Tamed tamed -> Live.OWNER;
            case StandGained gained -> Live.STAND;
            default -> null;
        };
        PastFact shown = line == null || rewritten.containsKey(line.subject()) ? null : present.get(line.subject());
        if (shown == null) return null;
        boolean same = switch (line) {
            case OWNER -> says.sameWho(shown);
            case GRUDGE -> shown.who().isPresent() && says.sameWho(shown);
            case NAME, STAND -> says.sameThing(shown);
            case CONVERSION -> told.form().equals(shown.form());
            default -> true;
        };
        return same ? line : null;
    }

    private PastLine line(LivingEntity whose, PastLog its, PastChoices offers, PastEntry entry, PastFact told, @Nullable Live tells) {
        PastSubject line = PastSubject.entry(entry.key());
        PastRewrite rewrite = its.rewriteOf(line);
        PastFact shown = rewrite == null ? told : rewrite.now();
        long ago = Math.max(0, now - entry.until());
        if (entry.undoneBy().isPresent()) {
            return new PastLine(whose.getUUID(), line, State.NO_LONGER_HOLDS, ago, told, Optional.empty(), Optional.empty(), List.of());
        }
        return new PastLine(whose.getUUID(), line, rewrite == null ? State.HOLDS : State.REWRITTEN, ago, shown,
                rewrite == null ? Optional.empty() : Optional.of(told), own(rewrite), offers.of(entry, shown, tells));
    }

    /** What this one did to the reader stands in the reader's own past, and is told here from the other side. */
    private List<PastLine> blowsOnTheReader() {
        PastLog its = log(reader);
        var offers = new PastChoices(reader, reader, its);
        return its.entries().stream().filter(entry -> entry.deed() instanceof Wound && entry.by(being.getUUID()))
                .map(entry -> line(reader, its, offers, entry, PastTold.struck((Wound) entry.deed(), reader), null)).toList();
    }

    private Optional<UUID> own(@Nullable PastRewrite rewrite) {
        return rewrite == null || rewrite.settled() || !rewrite.author().equals(reader.getUUID()) ? Optional.empty()
                : Optional.of(rewrite.record());
    }

    private void addLive(List<PastLine> lines, Live kind, boolean goingOn) {
        var subjects = new LinkedHashSet<>(present.keySet());
        subjects.addAll(rewritten.keySet());
        for (PastSubject line : subjects) {
            if (line.live() != kind) continue;
            PastRewrite rewrite = rewritten.get(line);
            PastFact shown = rewrite == null ? present.get(line) : rewrite.now();
            if (kind == Live.GRUDGE && shown.who().isPresent() != goingOn) continue;
            lines.add(new PastLine(being.getUUID(), line, rewrite == null ? State.HOLDS : State.REWRITTEN, PastLine.UNKNOWN, shown,
                    rewrite == null ? Optional.empty() : rewrite.was(), own(rewrite), choices.of(line, shown)));
        }
    }
}
