package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.api.client.WorldOnScreen.Spot;

/**
 * What a body covers on the screen, cut into slices of a few pixels' height, each from its left end to its right one: a head
 * is narrower than two arms held out. What is above or below the screen does not count. In GUI pixels. Pure.
 */
final class Slices {
    private static final int HEIGHT = 4;

    private final double[] left;
    private final double[] right;

    Slices(int screenHeight) {
        left = new double[Math.ceilDiv(screenHeight, HEIGHT)];
        right = new double[left.length];
        Arrays.fill(left, Double.POSITIVE_INFINITY);
        Arrays.fill(right, Double.NEGATIVE_INFINITY);
    }

    /** Adds what lies between the ends of a straight line. A flat face covers what its sides do. */
    void line(Spot from, Spot to) {
        Spot upper = from.y() <= to.y() ? from : to;
        Spot lower = upper == from ? to : from;
        double height = lower.y() - upper.y();
        double slope = height > 0 ? (lower.x() - upper.x()) / height : 0;
        int last = Math.min(left.length - 1, (int) Math.floor(lower.y() / HEIGHT));
        for (int i = Math.max(0, (int) Math.floor(upper.y() / HEIGHT)); i <= last; i++) {
            int top = i * HEIGHT;
            grow(i, upper.y() >= top ? upper.x() : upper.x() + (top - upper.y()) * slope);
            grow(i, lower.y() <= top + HEIGHT ? lower.x() : upper.x() + (top + HEIGHT - upper.y()) * slope);
        }
    }

    void box(Area box) {
        int last = Math.min(left.length, (int) Math.ceil(box.bottom() / HEIGHT)) - 1;
        for (int i = Math.max(0, (int) Math.floor(box.top() / HEIGHT)); i <= last; i++) {
            grow(i, box.left());
            grow(i, box.right());
        }
    }

    private void grow(int slice, double x) {
        left[slice] = Math.min(left[slice], x);
        right[slice] = Math.max(right[slice], x);
    }

    /** From the top down, without those in which nothing is. */
    List<Area> areas() {
        List<Area> areas = new ArrayList<>();
        for (int i = 0; i < left.length; i++) {
            if (left[i] <= right[i]) {
                areas.add(new Area(left[i], i * HEIGHT, right[i], (i + 1) * HEIGHT, false));
            }
        }
        return areas;
    }
}
