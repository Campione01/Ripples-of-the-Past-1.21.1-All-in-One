package rotp.addons.softandwet.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rotp.addons.softandwet.plunder.PlunderKind;

/**
 * The plunder wheel's geometry and names, kept free of client classes so plain tests can check them
 * (SoftAndWetPureTest). As the core's ability wheel (AbilitySelectionWheel): sectors counted from the top,
 * counter-clockwise, sector i in the order of {@link PlunderKind} ids, which is also the order of the picks the
 * server takes (SoftAndWetPayloads.PlunderPick) and of the number keys 1-8.
 */
public final class PlunderWheelLayout {
    public static final int SECTORS = 8;
    /** Half the wheel texture's size: the core's wheel is a 256 circle. */
    public static final int RADIUS = 128;
    /** Inside this radius the pointer picks nothing: letting go there keeps the current kind. */
    public static final int HUB = 26;
    public static final int ICON_DISTANCE = 75;
    public static final int DIGIT_DISTANCE = 90;
    /** Vanilla's three-pixel tooltip padding plus its one-pixel edge, as the core's wheel keeps it. */
    public static final int TOOLTIP_MARGIN = 4;

    /** Milliseconds a pointer stays on one sector before its details join the tooltip (the hover box spec: 1.5 s). */
    public static final long DETAIL_DELAY_MILLIS = 1500L;

    private PlunderWheelLayout() {}

    /** When the hovered sector's details are due: the count starts again on another sector and when the pointer leaves. */
    public static final class DetailClock {
        private int sector = -1;
        private long since;

        public boolean due(int hoveredSector, long now) {
            if (hoveredSector != sector) {
                sector = hoveredSector;
                since = now;
            }
            return sector >= 0 && now - since >= DETAIL_DELAY_MILLIS;
        }
    }

    /**
     * Where the hovered sector's tooltip goes, as the core's wheel places its own (AbilitySelectionWheel#positionTooltip):
     * the preferred place when the tooltip covers none of the icons and number keys, else the clear place nearest to
     * it among the preferred coordinates, the screen's edges and the edges of each of those; the preferred place when
     * none is clear. Rectangles are {x, y, width, height}; the result is {x, y}.
     */
    public static int[] tooltipAt(int screenWidth, int screenHeight, int preferredX, int preferredY,
            int tooltipWidth, int tooltipHeight, List<int[]> occupied) {
        int[] preferred = {preferredX, preferredY};
        if (tooltipFits(preferredX, preferredY, tooltipWidth, tooltipHeight, screenWidth, screenHeight, occupied)) {
            return preferred;
        }
        int maxX = screenWidth - tooltipWidth - TOOLTIP_MARGIN;
        int maxY = screenHeight - tooltipHeight - TOOLTIP_MARGIN;
        if (maxX < TOOLTIP_MARGIN || maxY < TOOLTIP_MARGIN) {
            return preferred;
        }
        List<Integer> xs = new ArrayList<>(List.of(preferredX, TOOLTIP_MARGIN, maxX));
        List<Integer> ys = new ArrayList<>(List.of(preferredY, TOOLTIP_MARGIN, maxY));
        for (int[] bounds : occupied) {
            xs.add(bounds[0] - tooltipWidth - TOOLTIP_MARGIN);
            xs.add(bounds[0] + bounds[2] + TOOLTIP_MARGIN);
            ys.add(bounds[1] - tooltipHeight - TOOLTIP_MARGIN);
            ys.add(bounds[1] + bounds[3] + TOOLTIP_MARGIN);
        }
        int[] best = preferred;
        long bestDistance = Long.MAX_VALUE;
        for (int x : xs) {
            if (x < TOOLTIP_MARGIN || x > maxX) {
                continue;
            }
            for (int y : ys) {
                if (y < TOOLTIP_MARGIN || y > maxY
                        || !tooltipFits(x, y, tooltipWidth, tooltipHeight, screenWidth, screenHeight, occupied)) {
                    continue;
                }
                long dx = (long) x - preferredX;
                long dy = (long) y - preferredY;
                long distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    best = new int[] {x, y};
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    /** The tooltip with its margin stays on the screen and overlaps none of the rectangles. */
    public static boolean tooltipFits(int x, int y, int tooltipWidth, int tooltipHeight, int screenWidth,
            int screenHeight, List<int[]> occupied) {
        int left = x - TOOLTIP_MARGIN;
        int top = y - TOOLTIP_MARGIN;
        int right = x + tooltipWidth + TOOLTIP_MARGIN;
        int bottom = y + tooltipHeight + TOOLTIP_MARGIN;
        if (left < 0 || top < 0 || right > screenWidth || bottom > screenHeight) {
            return false;
        }
        for (int[] bounds : occupied) {
            if (left < bounds[0] + bounds[2] && bounds[0] < right && top < bounds[1] + bounds[3] && bounds[1] < bottom) {
                return false;
            }
        }
        return true;
    }

    /** The sector under a pointer at (dx, dy) from the centre, screen y pointing down; -1 in the hub or off the wheel. */
    public static int sectorAt(double dx, double dy) {
        double r = Math.hypot(dx, dy);
        if (r < HUB || r > RADIUS * 1.1) {
            return -1;
        }
        double angle = Math.atan2(dx, -dy);
        angle = 2 * Math.PI - angle;
        if (angle < 0) {
            angle += 2 * Math.PI;
        }
        if (angle >= 2 * Math.PI) {
            angle -= 2 * Math.PI;
        }
        int sector = (int) Math.floor(SECTORS * angle / (2 * Math.PI));
        return sector >= 0 && sector < SECTORS ? sector : -1;
    }

    /** The centre of sector i at distance {@code distance}: {x, y} from the wheel's centre, screen y down. */
    public static double[] sectorCentre(int sector, double distance) {
        double angle = 2 * Math.PI - (sector + 0.5) * 2 * Math.PI / SECTORS;
        return new double[] {Math.sin(angle) * distance, -Math.cos(angle) * distance};
    }

    public static PlunderKind kindOf(int sector) {
        return PlunderKind.byId(sector);
    }

    /** The kind's name as the lang files and the icons use it. */
    public static String key(PlunderKind kind) {
        return kind.name().toLowerCase(Locale.ROOT);
    }

    /** The ability icon of a kind, as BubbleActionAbility#getSpriteName names it for the plunder slot. */
    public static String iconName(PlunderKind kind) {
        return "plunder_" + key(kind);
    }
}
