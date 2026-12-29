package rotp.addons.kingcrimson.compat.voxy;

import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Holds startup routing and keeps a failed far effect off for the rest of the session. */
public final class KcVoxyStatus {
    private static final Logger LOGGER = LoggerFactory.getLogger("rotp_kingcrimson");
    private static final Set<String> WARNED = new HashSet<>();
    private static volatile KcVoxyHostHooks.Routes routes = KcVoxyHostHooks.Routes.ABSENT;
    private static volatile String farFailure;
    private static volatile boolean probeFailed;
    private static volatile boolean shellFailed;
    private static volatile boolean combinedFailed;

    private KcVoxyStatus() {}

    static void separateAddon(String warning) {
        LOGGER.warn(warning);
    }

    static void setRoutes(KcVoxyHostHooks.Routes selected) {
        routes = selected;
    }

    public static boolean applicable() {
        return routes.installed();
    }

    static synchronized void unavailable(KcVoxyHostHooks.Problem problem) {
        if (KcVoxyHostHooks.FAR.equals(problem.branch()) && farFailure == null) {
            farFailure = problem.message();
        } else if (KcVoxyHostHooks.PROBE.equals(problem.branch())) {
            probeFailed = true;
        } else if (KcVoxyHostHooks.SHELL.equals(problem.branch())) {
            shellFailed = true;
        } else if (KcVoxyHostHooks.COMBINED.equals(problem.branch())) {
            combinedFailed = true;
        }
        if (WARNED.add(problem.branch())) {
            LOGGER.warn(problem.message());
        }
    }

    static synchronized void fail(String what) {
        if (farFailure == null) {
            farFailure = what;
            LOGGER.error("King Crimson Voxy far terrain stays off: {}", what);
        }
    }

    static String reason() {
        return farFailure;
    }

    static boolean probe() {
        return routes.probe() && !probeFailed;
    }

    static boolean timing() {
        return routes.timing();
    }

    static boolean shell() {
        return routes.shell() && !shellFailed && usable();
    }

    static boolean combined() {
        return routes.combined() && !combinedFailed;
    }

    public static boolean usable() {
        return routes.far() && farFailure == null;
    }
}
