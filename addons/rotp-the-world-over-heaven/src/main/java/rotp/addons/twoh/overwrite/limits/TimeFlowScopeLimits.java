package rotp.addons.twoh.overwrite.limits;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohConfig;

public final class TimeFlowScopeLimits {
    public static final List<Integer> DEFAULT_AREA_RADII = List.of(1, 2, 3, 4, 6, 8, 12, 16, 24, 24);
    private static final int LEGACY_RADIUS_TIERS = 9;

    private TimeFlowScopeLimits() {}

    public static ScopeLimits query(ServerPlayer caster) {
        int absorbed = TwohCorpseLimits.restrictionsEnabled()
                ? CorpsePower.absorbedParts(caster) : CorpsePower.PART_COUNT;
        return forParts(absorbed, TwohConfig.value(TwohConfig.TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS));
    }

    static ScopeLimits forParts(int absorbed, List<? extends Integer> configured) {
        List<? extends Integer> radii = validTable(configured) ? configured : DEFAULT_AREA_RADII;
        boolean complete = absorbed >= CorpsePower.PART_COUNT;
        // Reuse the final radius at full scope and above the last index of a legacy table.
        return new ScopeLimits(radii.get(Math.min(absorbed, radii.size() - 1)), complete, complete, absorbed);
    }

    public static boolean validTable(Object value) {
        if (!(value instanceof List<?> radii)) return false;
        if (radii.size() != DEFAULT_AREA_RADII.size() && radii.size() != LEGACY_RADIUS_TIERS) return false;
        int previous = 1;
        for (Object entry : radii) {
            if (!(entry instanceof Integer radius) || radius < previous || radius > Integer.MAX_VALUE / 16) return false;
            previous = radius;
        }
        return true;
    }

    public record ScopeLimits(int maxAreaRadiusChunks, boolean dimensionAllowed, boolean universeAllowed,
            int absorbedParts) {}
}
