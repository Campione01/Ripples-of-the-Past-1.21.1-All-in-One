package rotp.core.impl.stands.goldexperience.client;

import javax.annotation.Nullable;

import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;

/**
 * How a kind (or a gene) looks in Choose Lifeform, as 1.16 drew its tiles: a teal frame for one seen for the first time,
 * the white ring when chosen and the gold one under the cursor; its points as an item stack's count; out of reach, the
 * portrait sunk into the slot with a lock; a humanoid under Gold Experience, "Requiem only" in the slot instead of a count.
 */
public record LifeformTileLook(boolean frameNew, boolean chosenRing, boolean cursorRing, boolean faded, boolean lock,
        @Nullable String count, int countColor, boolean humanoidWords, int nameColor) {

    /** How a kind stands: a humanoid this Stand cannot make, else by the budget (anything fits while none is known). */
    public static Fit fit(LifeformBudgetView budget, int points, boolean humanoid, boolean makesHumanoids) {
        if (LifeformBudgetView.humanoidLocked(humanoid, makesHumanoids)) {
            return Fit.HUMANOID;
        }
        return budget.known() ? budget.fit(points, false) : Fit.FITS;
    }

    /** @param points 0 while not known: no count then */
    public static LifeformTileLook of(Fit fit, int points, boolean chosen, boolean cursor, boolean isNew) {
        boolean faded = fit.outOfReach();
        boolean humanoid = fit == Fit.HUMANOID;
        String count = humanoid || points <= 0 ? null : Integer.toString(points);
        int name = chosen ? PaperKit.ACCENT : faded ? PaperKit.INK_SOFT : PaperKit.INK;
        return new LifeformTileLook(isNew, chosen, cursor, faded, fit == Fit.TOO_BIG, count, fit.countColor(), humanoid, name);
    }

    /** The scale that fits a line {@code width} wide in {@code room}: smaller only when it must be. */
    public static float scaleToFit(int width, int room) {
        return width <= room || width <= 0 ? 1F : (float) room / width;
    }
}
