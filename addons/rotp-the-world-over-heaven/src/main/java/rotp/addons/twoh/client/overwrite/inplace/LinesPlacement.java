package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.client.ui.hud_layout.HudBox;

/**
 * Where the words stand beside their target: right of it, else left of it, else off the middle of the screen; never over the
 * target, the crosshair, an edge of the screen or another part of the HUD, and over another creature only where the other side
 * has no room. Pure arithmetic in GUI pixels.
 */
final class LinesPlacement {
    enum Side {
        RIGHT,
        LEFT,
        /** Off the middle of the screen: there is no target to stand beside, or no room there. */
        ASIDE
    }

    /** From one side to another only with this much more room than they need there, so that they do not go to and fro. */
    static final int BACK = 24;
    /** The words go round the crosshair sideways when this is enough, else they stand above or below it. */
    private static final int STEP_ASIDE = 40;
    /** From this share of the words on, another creature is under them. */
    private static final double COVERED = 0.1;

    /**
     * @param edge where the words begin; left of the target where they end, so that they stay beside it however wide they are
     * @param room how wide they may get there
     * @param y    of their upper edge
     */
    record Place(Side side, int edge, int room, int y) {
        /** Where they begin when they are this wide. */
        int x(int width) {
            return side == Side.LEFT ? edge - width : edge;
        }
    }

    /**
     * The words as they are now.
     *
     * @param most   how wide they get with any row that can come up
     * @param least  how wide a place they need; not less than they take while he only looks
     * @param width  how wide they are
     * @param height of all rows
     * @param rows   what each row covers, counted from their upper left corner
     */
    record Words(int most, int least, int width, int height, List<HudBox> rows) {}

    /**
     * What is seen of the target.
     *
     * @param begin   where the words begin
     * @param highest where there is too little room below they go up to here, and farther only where that is not enough
     * @param parts   what it covers, in as many pieces as tell its shape
     */
    record Seen(double begin, double highest, List<Area> parts) {
        /** A block, or anything that has no shoulders: they begin a little below its upper edge. */
        Seen(double top, List<Area> parts) {
            this(top + LinesLook.BELOW_TOP, LinesLook.FREE_TOP, parts);
        }

        Seen(Area whole) {
            this(whole.top(), List.of(whole));
        }

        /** They begin at its shoulders, and the top of its head is the limit. */
        static Seen body(Area whole, List<Area> parts) {
            return new Seen(whole.top() + LinesLook.SHOULDER_SHARE * whole.height(), whole.top(), parts);
        }
    }

    /**
     * The screen as it is now.
     *
     * @param others everything else that is drawn on it, the crosshair not among it
     */
    record Screen(int width, int height, HudBox crosshair, List<HudBox> others) {}

    private LinesPlacement() {}

    /**
     * The right side first, then the left one, they go where {@code most} fits, and only then where {@code least} does: a
     * row that is longer goes on below itself there. On the side they are on {@code least} is enough.
     *
     * @param target null for the place he is in, for himself, and for one that is not on the screen
     * @param before where they stand until now; null when they come up
     * @param taken  the sides on which another creature is where they would stand: they go to the other one from there, if that
     *               is free and has room
     */
    static Place place(@Nullable Seen target, Words words, @Nullable Place before, Screen screen, Set<Side> taken) {
        if (target == null) {
            return aside(words, before, screen);
        }
        Place place = beside(target, wanted(target), words, before, screen);
        Side other = place.side() == Side.RIGHT ? Side.LEFT : Side.RIGHT;
        if (taken.contains(place.side()) && !taken.contains(other)) {
            Place free = on(other, target, words, before, screen);
            return free == null ? place : free;
        }
        return place;
    }

    /**
     * While he sets a value they stand still when the target sways or walks away: he is reading. They move only so as not to
     * lie on something: a row that has become long goes out of its way by as little as that needs, and from a target that comes
     * to them they step back as far as they stand beside it otherwise, at the height they have.
     *
     * @param target null while it is not seen
     */
    static Place still(Place there, Words words, @Nullable Seen target, Screen screen) {
        Place now = stay(there, there.y(), words, there, screen);
        return target == null || !touches(now.x(words.width()), now.y(), words.rows(), target.parts()) ? now
                : beside(target, there.y(), words, there, screen);
    }

    /** Whether so much of the words lies on these creatures that they are hard to read there. */
    static boolean covers(Place place, Words words, List<Area> creatures) {
        double all = 0;
        double covered = 0;
        for (HudBox row : words.rows()) {
            HudBox there = row.moved(place.x(words.width()), place.y());
            all += (double) there.w() * there.h();
            for (Area creature : creatures) {
                covered += Math.max(0, Math.min(there.right(), creature.right()) - Math.max(there.x(), creature.left()))
                        * Math.max(0, Math.min(there.bottom(), creature.bottom()) - Math.max(there.y(), creature.top()));
            }
        }
        return covered > COVERED * all;
    }

    /** Where they would stand on this side of the target; null when there is no room for them. */
    @Nullable
    static Place on(Side side, Seen target, Words words, @Nullable Place before, Screen screen) {
        return on(side, target, wanted(target), words, before, screen);
    }

    private static int wanted(Seen target) {
        return (int) Math.round(target.begin());
    }

    private static Place aside(Words words, @Nullable Place before, Screen screen) {
        int end = screen.width() - LinesLook.FROM_SCREEN_EDGE;
        int x = Math.max(LinesLook.FROM_SCREEN_EDGE, Math.min(end - words.most(), screen.width() / 2 + LinesLook.ASIDE_X));
        int y = screen.height() / 2 + LinesLook.ASIDE_Y;
        return stay(new Place(Side.ASIDE, x, end - x, y), y, words, before, screen);
    }

    private static Place beside(Seen target, int wanted, Words words, @Nullable Place before, Screen screen) {
        Side was = before == null ? null : before.side();
        Place right = on(Side.RIGHT, target, wanted, words, before, screen);
        Place left = on(Side.LEFT, target, wanted, words, before, screen);
        int all = was == null ? words.most() : Math.max(words.most(), words.least() + BACK);
        int some = was == Side.ASIDE ? words.least() + BACK : words.least();
        return fits(right, was == Side.RIGHT ? words.least() : all) ? right
                : fits(left, was == Side.LEFT ? words.least() : all) ? left
                : fits(right, some) ? right
                : fits(left, some) ? left
                : aside(words, before, screen);
    }

    private static boolean fits(@Nullable Place place, int width) {
        return place != null && place.room() >= width;
    }

    @Nullable
    private static Place on(Side side, Seen target, int wanted, Words words, @Nullable Place before, Screen screen) {
        Place there = standing(side, before);
        int highest = Math.max(LinesLook.FREE_TOP, (int) Math.ceil(Math.min(target.highest(), wanted)));
        IntFunction<Place> at = y -> at(side, target, y, words, screen);
        Place free = nearest(at, words.least(), wanted, highest, words, there, screen);
        if (free != null || there == null) {
            return free;
        }
        // what comes over them where they are does not drive them away as long as there is no better height
        Place place = at.apply(near(wanted, highest, words, there, screen));
        return place.room() >= words.least() ? place : null;
    }

    /** At this edge, moved up or down only out of the way of what else is there. */
    private static Place stay(Place place, int wanted, Words words, @Nullable Place before, Screen screen) {
        IntFunction<Place> at = y -> new Place(place.side(), place.edge(), place.room(), y);
        Place there = standing(place.side(), before);
        Place free = nearest(at, 0, wanted, LinesLook.FREE_TOP, words, there, screen);
        return free != null ? free : at.apply(near(wanted, LinesLook.FREE_TOP, words, there, screen));
    }

    /** Where they stand now, if that is on this side; null when they come to it. */
    @Nullable
    private static Place standing(Side side, @Nullable Place before) {
        return before != null && before.side() == side ? before : null;
    }

    /** Off the widest the target gets at any height, with as much room as the rest of the HUD leaves at this one. */
    private static Place at(Side side, Seen target, int y, Words words, Screen screen) {
        int out = side == Side.RIGHT ? 1 : -1;
        int top = y - LinesLook.FROM_OTHERS;
        int bottom = y + words.height() + LinesLook.FROM_OTHERS;
        double reach = target.parts().stream().mapToDouble(part -> out > 0 ? part.right() : -part.left()).max().orElseThrow();
        int edge = out * ((int) Math.ceil(reach) + LinesLook.FROM_TARGET);
        HudBox crosshair = screen.crosshair();
        int pastCrosshair = out > 0 ? crosshair.right() + LinesLook.FROM_OTHERS : crosshair.x() - LinesLook.FROM_OTHERS;
        int round = out * (pastCrosshair - edge);
        if (round > 0 && round <= STEP_ASIDE) {
            edge = pastCrosshair;
        }
        int end = out > 0 ? screen.width() - LinesLook.FROM_SCREEN_EDGE : LinesLook.FROM_SCREEN_EDGE;
        for (HudBox box : screen.others()) {
            if (!box.isEmpty() && box.bottom() > top && box.y() < bottom && (out > 0 ? box.right() > edge : box.x() < edge)) {
                end = out > 0 ? Math.min(end, box.x() - LinesLook.FROM_OTHERS) : Math.max(end, box.right() + LinesLook.FROM_OTHERS);
            }
        }
        return new Place(side, edge, out * (end - edge), y);
    }

    /** The lowest they may begin as long as they can go up. */
    private static int lowest(Words words, @Nullable Place there, Screen screen) {
        int end = screen.height() - LinesLook.FREE_BOTTOM;
        if (there != null) {
            // what grows goes on below, so that the row he looks at stays where it is
            end = Math.max(end, Math.min(screen.height() - LinesLook.FREE_BOTTOM_LEAST, there.y() + words.height()));
        }
        return end - words.height();
    }

    /**
     * With too little room below they go up, but not above {@code highest} as long as they end over the hotbar from there. With
     * too little anywhere they keep to the top, where the facts that matter most stand.
     */
    private static int near(int wanted, int highest, Words words, @Nullable Place there, Screen screen) {
        int overHotbar = screen.height() - LinesLook.FREE_BOTTOM_LEAST - words.height();
        return Math.max(LinesLook.FREE_TOP,
                Math.max(Math.min(highest, overHotbar), Math.min(wanted, lowest(words, there, screen))));
    }

    /**
     * The place at the height nearest to the wanted one at which it is wide enough and no row lies on anything; null when there
     * is none. Only what a row really covers counts: a short one passes beside the crosshair that a long one would touch.
     *
     * @param at      where they would stand at a height with nothing in the way
     * @param least   how wide it has to be
     * @param highest they do not go above it, unless they have to anyway
     * @param there   where they stand now on this side; null when they come to it
     */
    @Nullable
    private static Place nearest(IntFunction<Place> at, int least, int wanted, int highest, Words words, @Nullable Place there,
            Screen screen) {
        List<HudBox> inTheWay = new ArrayList<>(screen.others());
        inTheWay.add(screen.crosshair());
        inTheWay.removeIf(HudBox::isEmpty);
        int near = near(wanted, highest, words, there, screen);
        List<Integer> heights = new ArrayList<>();
        heights.add(near);
        for (HudBox box : inTheWay) {
            for (HudBox row : words.rows()) {
                heights.add(box.y() - LinesLook.FROM_OTHERS - row.bottom());
                heights.add(box.bottom() + LinesLook.FROM_OTHERS - row.y());
            }
        }
        List<Area> boxes = inTheWay.stream().map(box -> new Area(box.x(), box.y(), box.right(), box.bottom(), false)).toList();
        int top = Math.min(near, highest);
        int lowest = Math.max(near, lowest(words, there, screen));
        Place best = null;
        int farthest = Integer.MAX_VALUE;
        for (int y : heights) {
            // between two heights as good as each other they stay where they are
            int off = Math.abs(y - wanted) + (there != null && Math.abs(y - there.y()) > BACK ? BACK : 0);
            if (off < farthest && y >= top && y <= lowest) {
                Place place = at.apply(y);
                if (place.room() >= least && !touches(place.x(words.width()), y, words.rows(), boxes)) {
                    farthest = off;
                    best = place;
                }
            }
        }
        return best;
    }

    private static boolean touches(int x, int y, List<HudBox> rows, List<Area> boxes) {
        int off = LinesLook.FROM_OTHERS;
        for (Area box : boxes) {
            for (HudBox row : rows) {
                if (x + row.x() < box.right() + off && x + row.right() > box.left() - off
                        && y + row.y() < box.bottom() + off && y + row.bottom() > box.top() - off) {
                    return true;
                }
            }
        }
        return false;
    }
}
