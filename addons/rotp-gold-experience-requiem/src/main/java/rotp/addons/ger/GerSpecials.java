package rotp.addons.ger;

import static rotp.addons.ger.creature.GerCreatures.STAND;

import rotp.addons.ger.ability.GerDisablerAbility;
import rotp.addons.ger.ability.GerLifeShotAbility;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.StandSpecials.Special;

/** The numbers of Requiem's own moves that a server may change on the Stands page. Those of its lifeforms are in GerCreatures. */
public final class GerSpecials {
    /** How many bodies one beam of a Life Shot goes through at most. */
    public static final Special LIFE_SHOT_TARGETS =
            StandSpecials.registerInteger(STAND, "lifeShotTargets", GerLifeShotAbility.LEGACY_MAX_HITS, 1, 64);
    public static final Special DISABLER_SECONDS =
            StandSpecials.registerDecimal(STAND, "disablerSeconds", GerDisablerAbility.LEGACY_DURATION_TICKS / 20.0D, 0.25D, 120.0D);
    /** In blocks from the user to each side of the box. */
    public static final Special DISABLER_RADIUS =
            StandSpecials.registerDecimal(STAND, "disablerRadius", GerDisablerAbility.LEGACY_RADIUS, 1.0D, 256.0D);

    private GerSpecials() {}

    /** Both sides, in the add-on's constructor: the page lists what is registered by then. */
    static void register() {}
}
