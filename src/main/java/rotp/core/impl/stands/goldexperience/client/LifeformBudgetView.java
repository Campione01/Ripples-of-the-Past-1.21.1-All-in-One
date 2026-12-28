package rotp.core.impl.stands.goldexperience.client;

import java.util.List;

/**
 * A Stand user's life points as their client last heard them: how many are held of their cap, and by which records (each
 * with the ticks it had left then). The picker asks it how a creature of so many points stands; it knows no game, the
 * screens turn its answers into text and pixels.
 */
public record LifeformBudgetView(int used, int cap, List<Held> held, long heardAt) {
    public static final LifeformBudgetView NONE = new LifeformBudgetView(0, 0, List.of(), 0L);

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

        /** The colour of its line in a vanilla tooltip, as 1.16's: green, gold, red, light purple. */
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
}
