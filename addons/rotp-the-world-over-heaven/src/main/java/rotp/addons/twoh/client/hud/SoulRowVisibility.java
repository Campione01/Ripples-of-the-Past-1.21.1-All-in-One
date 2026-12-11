package rotp.addons.twoh.client.hud;

/**
 * When the soul row shows (owner, 2026-12-04: the souls and the rest only once the Stand is out). The whole row — the
 * count, the corpse pips, the marks-off sign, the armed overwrite — needs the Stand summoned. The readout of other
 * users' time powers he is immune to is the one exception: the immunity is his whether the Stand is out or not
 * (TwohTimeImmunity.holder), so while someone else's time power holds him it stays, alone in the row's place.
 * Nothing in a container screen. Pure.
 */
public final class SoulRowVisibility {
    public enum Show { NONE, ROW, IMMUNITY_ONLY }

    private SoulRowVisibility() {}

    public static Show of(boolean containerMenu, boolean twoh, boolean soulsKnown, boolean summoned,
            boolean immunityShown) {
        if (containerMenu || !twoh) {
            return Show.NONE;
        }
        if (summoned && soulsKnown) {
            return Show.ROW;
        }
        return immunityShown ? Show.IMMUNITY_ONLY : Show.NONE;
    }
}
