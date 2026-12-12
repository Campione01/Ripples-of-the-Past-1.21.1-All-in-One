package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import rotp.addons.twoh.client.overwrite.OwModel.Preset;

/**
 * Which quick-write a choice asks the server for; slot -1 is "marks only", the fist leaving marks and writing nothing.
 * The wheel's hub chooses it; the two unbound keys step through it and the filled slots.
 */
public final class QuickPick {
    public static final int MARKS_ONLY = -1;

    private QuickPick() {}

    /** Letting go of the wheel over {@code slot}: the hub asks for marks only, an empty sector for nothing. */
    public static OptionalInt wheel(int slot, List<Preset> presets) {
        if (slot == MARKS_ONLY) {
            return OptionalInt.of(MARKS_ONLY);
        }
        return slot >= 0 && slot < presets.size() && !presets.get(slot).empty() ? OptionalInt.of(slot)
                : OptionalInt.empty();
    }

    /** The slot {@code step} places on from {@code current}, around marks only and the filled slots in order. */
    public static int cycle(int current, List<Preset> presets, int step) {
        List<Integer> ring = new ArrayList<>();
        ring.add(MARKS_ONLY);
        for (int i = 0; i < presets.size(); i++) {
            if (!presets.get(i).empty()) {
                ring.add(i);
            }
        }
        int at = Math.max(0, ring.indexOf(current));
        return ring.get(Math.floorMod(at + step, ring.size()));
    }
}
