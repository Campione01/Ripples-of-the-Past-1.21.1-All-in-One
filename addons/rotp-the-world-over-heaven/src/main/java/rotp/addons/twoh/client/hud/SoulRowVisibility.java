package rotp.addons.twoh.client.hud;

/**
 * When the soul row shows (owner, 2026-12-04: the souls and the rest only once the Stand is out). The whole row (the
 * count, the corpse pips, the marks-off sign, the selected quick-write) needs the Stand summoned. Other users' time
 * powers he shrugs off are no longer on it (P-17: {@link TimeImmunityHud}). Nothing in a container screen. Pure.
 */
public final class SoulRowVisibility {
    public enum Show { NONE, ROW }

    private SoulRowVisibility() {}

    public static Show of(boolean containerMenu, boolean twoh, boolean soulsKnown, boolean summoned) {
        if (containerMenu || !twoh) {
            return Show.NONE;
        }
        return summoned && soulsKnown ? Show.ROW : Show.NONE;
    }
}
