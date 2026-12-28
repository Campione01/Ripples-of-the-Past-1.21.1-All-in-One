package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Click;
import rotp.addons.twoh.client.overwrite.inplace.LineList.Kind;
import rotp.addons.twoh.client.overwrite.inplace.LinesLook.Strength;
import rotp.addons.twoh.client.overwrite.inplace.SentenceBreak.Measure;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LineWords;
import rotp.core.client.ui.hud_layout.HudBox;

import net.minecraft.network.chat.Component;

/**
 * The words beside a target as they stand below each other: every row in its runs, where each run begins and how strong it is.
 * What he rewrote has what it was struck out below it, and only the row he is on has a price. Made anew only when something
 * about the rows changes. Pure: how wide words are it is told.
 */
record WordsLayout(List<Row> rows, int height) {
    enum Tone {
        TRUE,
        /** What he would write by a click on it. */
        WOULD,
        /** Written by him. */
        WRITTEN,
        /** True before he rewrote it: struck out. */
        FORMER,
        /** A number of souls, with the soul before it. */
        SOULS,
        /** The same, more than he has. */
        SHORT,
        /** Why nothing was written. */
        WHY;

        boolean price() {
            return this == SOULS || this == SHORT;
        }
    }

    /** Words of one tone; {@code y} counts from the top of the layout. */
    record Run(Component words, Tone tone, float x, int y, float width) {}

    record Row(String id, Strength strength, int y, List<Run> runs) {
        float width() {
            float widest = 0;
            for (Run run : runs) {
                widest = Math.max(widest, run.x() + run.width());
            }
            return widest;
        }
    }

    /**
     * What one row says now.
     *
     * @param choosing he goes along the rows
     * @param lit      he is on it, or among its values
     * @param aside    where there is no room for all of them it is not there
     * @param former   what a fact said before he wrote it, empty where that was nothing; null for one he has not written
     * @param offer    what a click on it would cost; null where he is not on it, or where it writes nothing
     * @param why      why a click on it did nothing, or how far a write went; null for nothing
     */
    record Said(LineList.Row row, boolean choosing, boolean lit, boolean aside, @Nullable Component former,
            @Nullable LineOffer offer, @Nullable Component why) {
        /** One that nothing is done to. */
        Said(LineList.Row row, @Nullable Component former) {
            this(row, false, false, false, former, null, null);
        }

        private Tone tone() {
            return row.gold() ? Tone.WRITTEN : lit && row.kind() == Kind.VALUE ? Tone.WOULD : Tone.TRUE;
        }

        private Strength strength() {
            return !choosing ? LinesLook.RESTING : lit || row.kind() == Kind.SWITCH && row.gold() ? LinesLook.CHOSEN
                    : row.kind() == Kind.FACT ? LinesLook.NOT_CHOSEN : LinesLook.LISTED;
        }
    }

    /** Stands for a price in {@link #room}, before any is known. */
    private static final LineOffer USUAL_PRICE = LineOffer.ready(1_000, List.of());

    /**
     * @param widest  the widest a row gets before it goes on below, in GUI pixels
     * @param highest the most height there is for all of them: with less than they need, what is told of the target steps aside
     *                first, and then what is farthest from the row he is on
     */
    static WordsLayout of(List<Said> said, float widest, int highest, Measure measure) {
        List<Said> there = new ArrayList<>(said);
        WordsLayout layout = of(there, widest, measure);
        if (layout.height() > highest && there.removeIf(Said::aside)) {
            layout = of(there, widest, measure);
        }
        while (layout.height() > highest && there.size() > 2) {
            int on = 0;
            for (int i = 0; i < there.size(); i++) {
                on = there.get(i).lit() ? i : on;
            }
            // the name stays
            there.remove(on - 1 > there.size() - 1 - on ? 1 : there.size() - 1);
            layout = of(there, widest, measure);
        }
        return layout;
    }

    private static WordsLayout of(List<Said> said, float widest, Measure measure) {
        List<Row> rows = new ArrayList<>();
        int y = 0;
        for (int i = 0; i < said.size(); i++) {
            Said each = said.get(i);
            Kind kind = each.row().kind();
            Writer row = new Writer(y, kind == Kind.VALUE || kind == Kind.BACK ? LinesLook.VALUE_INDENT : 0, widest, measure);
            row.put(each.row().words(), each.tone(), 0);
            LineOffer offer = each.offer();
            if (offer != null && offer.priced() && offer.souls() > 0) {
                row.put(Component.literal(OwText.souls(offer.souls())), offer.ready() ? Tone.SOULS : Tone.SHORT,
                        LinesLook.BEFORE_PRICE);
            }
            if (each.why() != null) {
                row.put(each.why(), Tone.WHY, LinesLook.BEFORE_PRICE);
            }
            if (each.former() != null && !each.former().getString().isEmpty()) {
                row.below();
                row.put(LineWords.turned(each.former()), Tone.FORMER, 0);
                y += LinesLook.AFTER_FORMER;
            }
            y += row.y - row.top + (i + 1 == said.size() ? LinesLook.ROW : down(kind, i == 0, said.get(i + 1).row().kind()));
            rows.add(new Row(each.row().id(), each.strength(), row.top, List.copyOf(row.runs)));
        }
        return new WordsLayout(List.copyOf(rows), y);
    }

    /**
     * From a row to the next one.
     *
     * @param name whether the row above is the name of the target: classes stand right below that, and off what is told of it
     */
    private static int down(Kind above, boolean name, Kind below) {
        if (above == Kind.CLASS && below == Kind.CLASS) {
            return LinesLook.CLASS_ROW;
        }
        boolean list = above == Kind.FACT && (below == Kind.OPERATION || below == Kind.CLASS && !name);
        return LinesLook.ROW + (below == Kind.SWITCH ? LinesLook.BEFORE_SWITCH : list ? LinesLook.BEFORE_LIST : 0);
    }

    /** How wide these rows get when he goes along them. */
    static float room(List<LineList.Row> rows, float widest, Measure measure) {
        return of(rows.stream().map(row -> new Said(row, true, true, false, null, row.click() == Click.WRITES ? USUAL_PRICE : null,
                null)).toList(), widest, measure).width();
    }

    /** The widest row. */
    float width() {
        float widest = 0;
        for (Row row : rows) {
            widest = Math.max(widest, row.width());
        }
        return widest;
    }

    /** What the letters of each row cover, without the air between the rows. */
    List<HudBox> boxes() {
        return rows.stream().filter(row -> !row.runs().isEmpty()).map(row -> new HudBox(0, row.y(), (int) Math.ceil(row.width()),
                row.runs().getLast().y() + LinesLook.LETTERS - row.y())).toList();
    }

    /** Puts runs one after another, on the next line where there is no more room. */
    private static final class Writer {
        private final int indent;
        private final float widest;
        private final Measure measure;
        private final int top;
        private final List<Run> runs = new ArrayList<>();
        private float x;
        private int y;

        Writer(int top, int indent, float widest, Measure measure) {
            this.top = top;
            this.y = top;
            this.x = indent;
            this.indent = indent;
            this.widest = widest;
            this.measure = measure;
        }

        void below() {
            x = indent + LinesLook.INDENT;
            y += LinesLook.LINE;
        }

        void put(Component words, Tone tone, int gap) {
            float before = tone.price() ? LinesLook.SOUL : 0;
            float width = before + measure.width(words);
            if (width <= before) {
                return;
            }
            boolean fresh = runs.isEmpty() || runs.getLast().y() != y;
            if (!fresh && x + gap + width > widest) {
                below();
            }
            else if (!fresh) {
                x += gap;
            }
            List<Component> parts = SentenceBreak.lines(words, widest - x, measure);
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) {
                    below();
                }
                float wide = before + measure.width(parts.get(i));
                runs.add(new Run(parts.get(i), tone, x, y, wide));
                x += wide;
            }
        }
    }
}
