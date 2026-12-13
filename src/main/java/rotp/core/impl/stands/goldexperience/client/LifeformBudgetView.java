package rotp.core.impl.stands.goldexperience.client;

import java.util.List;

import rotp.core.config.client.screen.PaperKit;

/**
 * A Stand user's life points as his client last heard them: how many are held of his cap, and by which records (each with
 * the ticks it had left then). The picker, the lifeform menu and the follower panel ask it how a creature of so many points
 * stands and what the points meter shows; it knows no game, the screens turn its answers into text and pixels.
 */
public record LifeformBudgetView(int used, int cap, List<Held> held, long heardAt) {
    public static final LifeformBudgetView NONE = new LifeformBudgetView(0, 0, List.of(), 0L);
    /** The meter marks every point up to this cap, every {@link #TICK_STEP} points above it. */
    public static final int EVERY_POINT_UP_TO = 16;
    public static final int TICK_STEP = 10;

    public LifeformBudgetView {
        held = List.copyOf(held);
    }

    /**
     * A record holding points: its creature's name, its points, and the ticks it had left when heard of, until it turns
     * permanent (or, for a gene copy, back into its item).
     */
    public record Held(String name, int points, long ticksLeft, boolean geneCopy) {
        /** The ticks left {@code now}, counted on by the client from when the server told it. */
        public long ticksLeftAt(long heardAt, long now) {
            return Math.max(0L, ticksLeft - Math.max(0L, now - heardAt));
        }
    }

    /** How a creature of some points stands against this budget. */
    public enum Fit {
        /** It fits now. */
        FITS,
        /** It fits the cap but not what is left: it will once points are freed. */
        WAITS,
        /** It is larger than the cap itself: more Resolve or Requiem. */
        TOO_BIG,
        /** More is held than the cap (an old save, a lowered cap): nothing can be made until it is below. */
        OVER,
        /** A humanoid, and this Stand cannot make one. */
        HUMANOID;

        /** A tile's count, as an item stack's: white, gold while it waits, grey when out of reach; none for a humanoid. */
        public int countColor() {
            return switch (this) {
                case FITS -> 0xFFFFFFFF;
                case WAITS, OVER -> 0xFFFFAA00;
                case TOO_BIG -> 0xFFAAAAAA;
                case HUMANOID -> 0;
            };
        }

        /** A list row's "12 points" on paper: ink, amber while it waits, faint when out of reach, purple for a humanoid. */
        public int paperColor() {
            return switch (this) {
                case FITS -> PaperKit.INK;
                case WAITS, OVER -> PaperKit.PENDING;
                case TOO_BIG -> PaperKit.INK_FAINT;
                case HUMANOID -> PaperKit.ACCENT;
            };
        }

        /** The words' colour beside the chosen one and in the tooltip. */
        public int statusColor() {
            return switch (this) {
                case FITS -> PaperKit.ON;
                case WAITS -> PaperKit.PENDING;
                case TOO_BIG, OVER -> PaperKit.ERROR;
                case HUMANOID -> PaperKit.ACCENT;
            };
        }

        /** The same in a vanilla tooltip, as 1.16's: green, gold, red, light purple. */
        public int tooltipColor() {
            return switch (this) {
                case FITS -> 0x55FF55;
                case WAITS -> 0xFFAA00;
                case TOO_BIG, OVER -> 0xFF5555;
                case HUMANOID -> 0xFF55FF;
            };
        }

        /** Out of reach whatever is freed: the portrait fades and a lock is drawn. */
        public boolean outOfReach() {
            return this == TOO_BIG || this == HUMANOID;
        }
    }

    /** Whether the client knows a budget at all (a user without a Stand that makes life has none). */
    public boolean known() {
        return cap > 0;
    }

    public boolean over() {
        return used > cap;
    }

    public int left() {
        return Math.max(0, cap - used);
    }

    /** Whether a creature is refused for being a humanoid: Gold Experience cannot make one, Requiem can. */
    public static boolean humanoidLocked(boolean humanoid, boolean standMakesHumanoids) {
        return humanoid && !standMakesHumanoids;
    }

    public Fit fit(int points, boolean humanoidLocked) {
        if (humanoidLocked) {
            return Fit.HUMANOID;
        }
        if (points > cap) {
            return Fit.TOO_BIG;
        }
        if (over()) {
            return Fit.OVER;
        }
        if (used + points > cap) {
            return Fit.WAITS;
        }
        return Fit.FITS;
    }

    /**
     * What the meter fills, as shares of its length: the held points solid; a chosen creature's points after them at 40%
     * (red when they do not fit, cut at the cap); everything red once more is held than the cap.
     */
    public record Meter(float solid, float pendingFrom, float pendingTo, boolean pendingRed, boolean allRed) {
        public boolean hasPending() {
            return pendingTo > pendingFrom;
        }
    }

    /** @param chosen the chosen creature's points, 0 for none */
    public Meter meter(int chosen, Fit fit) {
        if (!known()) {
            return new Meter(0, 0, 0, false, false);
        }
        if (over()) {
            return new Meter(1, 0, 0, false, true);
        }
        float solid = (float) used / cap;
        if (chosen <= 0 || fit == Fit.HUMANOID) {
            return new Meter(solid, 0, 0, false, false);
        }
        float to = (float) Math.min(cap, used + chosen) / cap;
        return new Meter(solid, solid, to, fit != Fit.FITS, false);
    }

    /** The points the meter marks between its ends: each one for a small cap, each {@link #TICK_STEP} for a large one. */
    public static int[] ticks(int cap) {
        int step = cap <= EVERY_POINT_UP_TO ? 1 : TICK_STEP;
        int count = cap > 0 ? (cap - 1) / step : 0;
        int[] ticks = new int[count];
        for (int i = 0; i < count; i++) {
            ticks[i] = (i + 1) * step;
        }
        return ticks;
    }

    /**
     * The column (from the meter's left) of the mark after {@code point} points: where their fill ends, rounded down, so
     * a mark near the cap stays off the bar's one-pixel end.
     */
    public static int tickColumn(int length, int point, int cap) {
        return (int) Math.floor(1 + (length - 2) * (double) point / cap);
    }
}
