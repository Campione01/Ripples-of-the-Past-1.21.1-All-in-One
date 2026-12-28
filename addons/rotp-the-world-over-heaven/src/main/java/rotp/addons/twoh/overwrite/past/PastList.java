package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.overwrite.past.PastLine.State;

/**
 * The past of a being as somebody reads it: what its log has and what the game itself still shows, each thing once, the last
 * one first, and what this reader can say instead of it at this moment. Server thread.
 *
 * @param foremost where the lines stand that are told when there is room for no more than {@link #FOREMOST}: first what is news
 *        of this being, then the last things that can be told anew, then whose it is or what it comes from. Empty when nothing
 *        is worth it.
 */
public record PastList(List<PastLine> lines, List<Integer> foremost) {
    public static final int FOREMOST = 4;
    private static final Set<PastKind> DRAMATIC = EnumSet.of(PastKind.WOUND, PastKind.BLAST, PastKind.FALL, PastKind.KILL);
    private static final Set<PastKind> TENSE = EnumSet.of(PastKind.CHASE, PastKind.TAMED);

    public PastList {
        lines = List.copyOf(lines);
        foremost = List.copyOf(foremost);
    }

    /**
     * @param whole all of it; otherwise only the lines that are told where there is room for a few
     * @param canBe whether the reader could write this instead of that line just now; what they could not is not offered. Every
     *        answer takes a whole plan, so none is asked for twice, nor for a line that is left out anyway.
     */
    public static PastList of(ServerPlayer reader, LivingEntity being, boolean whole, BiPredicate<PastLine, PastChoice> canBe) {
        List<PastLine> read = new PastReading(reader, being).lines();
        var known = new PastLine[read.size()];
        IntFunction<PastLine> offered = i -> {
            if (known[i] == null) known[i] = read.get(i).only(canBe);
            return known[i];
        };
        List<Integer> foremost = foremost(read, offered, PastRules.current().age().recentTicks());
        return whole ? new PastList(IntStream.range(0, known.length).mapToObj(offered).toList(), foremost)
                : new PastList(foremost.stream().map(offered::apply).toList(), IntStream.range(0, foremost.size()).boxed().toList());
    }

    private static List<Integer> foremost(List<PastLine> read, IntFunction<PastLine> offered, long recentTicks) {
        List<Integer> news = IntStream.range(0, read.size()).filter(i -> rank(read.get(i), recentTicks).isPresent()).boxed()
                .sorted(Comparator.comparingInt(i -> rank(read.get(i), recentTicks).getAsInt())).toList();
        if (news.isEmpty()) return List.of();
        var told = new ArrayList<>(news.subList(0, 1));
        List<Integer> last = news.stream().skip(1).filter(i -> !isRecent(read.get(i)) && canChange(offered.apply(i))).limit(1).toList();
        IntStream.range(0, read.size()).filter(i -> !told.contains(i) && isRecent(read.get(i)) && canChange(offered.apply(i)))
                .limit(FOREMOST - told.size() - last.size()).boxed().toList().forEach(told::add);
        told.addAll(last);
        return told;
    }

    private static boolean isRecent(PastLine line) {
        return line.now().kind().group() == PastKind.Group.RECENT;
    }

    private static boolean canChange(PastLine line) {
        return !line.choices().isEmpty() || line.own().isPresent();
    }

    /** The lower, the sooner it is told; of two alike the later event. Empty for what is no news. */
    private static OptionalInt rank(PastLine line, long recentTicks) {
        if (line.state() == State.NO_LONGER_HOLDS) return OptionalInt.empty();
        PastFact says = line.now();
        boolean known = line.agoTicks() != PastLine.UNKNOWN;
        if (known && line.agoTicks() <= recentTicks) {
            return OptionalInt.of(DRAMATIC.contains(says.kind()) ? 0 : TENSE.contains(says.kind()) ? 1 : 2);
        }
        if (says.kind() == PastKind.CONVERSION) return OptionalInt.of(3);
        if (known) return OptionalInt.of(4);
        // The rest of what the game shows can be seen, or has a place of its own.
        return says.kind() == PastKind.ORIGIN && !says.is(PastForm.ORIGIN_HERE) ? OptionalInt.of(5) : OptionalInt.empty();
    }
}
