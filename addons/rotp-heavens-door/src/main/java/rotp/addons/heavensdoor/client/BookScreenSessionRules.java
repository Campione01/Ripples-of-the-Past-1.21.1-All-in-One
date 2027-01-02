package rotp.addons.heavensdoor.client;

import java.util.UUID;

public final class BookScreenSessionRules {
    private BookScreenSessionRules() {}

    static boolean shouldCloseOnSync(boolean active, UUID owner, UUID writer) {
        // A renewal can reach the page before or after its new expiry.
        return !active || !writer.equals(owner);
    }

    public static boolean shouldRemainOpen(
            long clientGameTime,
            long sessionExpiresAt,
            boolean targetLoaded,
            boolean targetAlive,
            double targetDistanceSquared,
            double maxDistance) {
        return clientGameTime <= sessionExpiresAt
                && targetLoaded
                && targetAlive
                && Double.isFinite(targetDistanceSquared)
                && targetDistanceSquared >= 0.0D
                && maxDistance >= 0.0D
                && targetDistanceSquared
                        <= maxDistance * maxDistance;
    }
}
