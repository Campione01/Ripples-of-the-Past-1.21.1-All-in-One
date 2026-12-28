package rotp.addons.twoh.client.overwrite.past;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.PastPayloads;
import rotp.addons.twoh.overwrite.past.PastChoice;
import rotp.addons.twoh.overwrite.past.PastLine;
import rotp.addons.twoh.overwrite.past.PastList;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;

import net.minecraft.network.chat.Component;

/**
 * The past of a target as the server has told it last. Its sentences are put together once, so that a view can look at them
 * in every frame.
 *
 * @param lines what goes on now, then what happened, the last thing first, then what stays as it is
 * @param foremost those that are told where there is room for a few only, as {@link PastList#foremost} has them
 * @param current false from the moment on that something could have changed it until the server has told it again
 */
public record ToldPast(List<Line> lines, List<Line> foremost, boolean current) {
    /**
     * What a line is told with.
     *
     * @param now what the past says
     * @param before what it said before somebody wrote it anew; null when nobody did
     */
    public record Words(Component now, @Nullable Component before) {
        private static Words of(PastSentences sentences, PastLine line, boolean dated) {
            return new Words(sentences.now(line, dated), sentences.before(line, dated));
        }
    }

    /**
     * @param yours it stands in the reader's own past, though it is told of the target as well
     * @param record the row of the reader's own record on it, among those of the one in whose past it stands;
     *        {@link PastPayloads#NO_RECORD} for none
     * @param brief what happened and no more, for a view that tells it among everything else
     * @param dated the same with the time behind it, for the list of all of it
     */
    public record Line(PastLine line, boolean yours, int record, Words brief, Words dated, List<Choice> choices) {
        /** Its id among the lines of one list, which can tell of two pasts. */
        public String id() {
            return (yours ? "you/" : "") + line.subject().id();
        }

        /** Null when there is none of that name any more. */
        @Nullable
        public Choice choice(String id) {
            return choices.stream().filter(choice -> choice.id().equals(id)).findFirst().orElse(null);
        }
    }

    /**
     * Something that can be said instead.
     *
     * @param kind with {@code row}: what an order for it is written on; {@link TargetKind#NONE} for the one in whose past it stands
     */
    public record Choice(PastLine line, PastChoice choice, TargetKind kind, int row, PastSentences sentences, Component says) {
        /** Its id among the choices of one line. */
        public String id() {
            return choice.option().id();
        }

        /** What has to be named for it, {@link Asks#NOTHING} when nothing has. */
        public Asks asks() {
            return choice.option().asks() == Asks.YOU ? Asks.NOTHING : choice.option().asks();
        }

        /** With {@code chosen} in the place of whoever or whatever has to be named. */
        public Component says(Component chosen) {
            return sentences.instead(line, choice, chosen);
        }
    }

    static ToldPast of(PastPayloads.Past told, UUID reader) {
        PastSentences sentences = new PastSentences(reader);
        List<Line> lines = told.lines().stream().map(each -> {
            PastLine line = each.line();
            return new Line(line, line.whose().equals(reader), each.record(),
                    Words.of(sentences, line, false), Words.of(sentences, line, true),
                    each.offers().stream().map(offer -> new Choice(line, offer.choice(),
                            OwCodes.parse(TargetKind.class, offer.on().kind().name(), TargetKind.NONE), offer.on().row(), sentences,
                            sentences.instead(line, offer.choice(), PastSentences.open(offer.choice().option().asks())))).toList());
        }).toList();
        return new ToldPast(lines, told.foremost().stream().map(lines::get).toList(), true);
    }

    ToldPast outdated() {
        return current ? new ToldPast(lines, foremost, false) : this;
    }

    /** Null when there is none of that name any more. */
    @Nullable
    public Line line(String id) {
        return lines.stream().filter(line -> line.id().equals(id)).findFirst().orElse(null);
    }
}
