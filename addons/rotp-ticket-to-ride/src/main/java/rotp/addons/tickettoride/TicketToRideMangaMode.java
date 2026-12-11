package rotp.addons.tickettoride;

import java.lang.reflect.Method;

import rotp.addons.tickettoride.ability.TicketToRideAbility.Mode;

import net.neoforged.fml.ModList;

/**
 * Love Train as in Steel Ball Run (R773, owner 2026-11-25): with D4C loaded, Love Train is the gap in space the Saint's
 * Corpse makes around Lucy while she is unconscious (SBR 78), used by Valentine; Lucy has no say in it and is carried
 * off by others (SBR 81). So in manga mode Ticket to Ride's own Love Train, its sharing and both removals are hidden and
 * refused; Tear Cutter and the rest stay hers. D4C is reached only by reflection, so neither add-on needs the other.
 */
public final class TicketToRideMangaMode {
    public static final String D4C_MOD = "rotp_d4c";
    private static final String D4C_API = "rotp.addons.d4c.api.D4CLoveTrainVessel";
    private static volatile Method d4cMangaMode;
    private static volatile boolean looked;

    private TicketToRideMangaMode() {}

    /** This add-on's toggle, D4C loaded, and D4C's own manga mode on. */
    public static boolean active() {
        if (!TicketToRideConfig.loveTrainMangaMode()
                || ModList.get() == null || !ModList.get().isLoaded(D4C_MOD)) {
            return false;
        }
        Method method = d4cMangaMode();
        try {
            return method != null && Boolean.TRUE.equals(method.invoke(null));
        }
        catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    public static boolean hides(Mode mode) {
        return switch (mode) {
            case LOVE_TRAIN, SHARE_LOVE_TRAIN, REMOVE_SHARED, REMOVE_LOVE_TRAIN -> active();
            default -> false;
        };
    }

    private static Method d4cMangaMode() {
        if (!looked) {
            try {
                d4cMangaMode = Class.forName(D4C_API).getMethod("mangaMode");
            }
            catch (ReflectiveOperationException | LinkageError missing) {
                d4cMangaMode = null;
            }
            looked = true;
        }
        return d4cMangaMode;
    }
}
