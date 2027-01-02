package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * What a change of race takes from somebody who holds several powers. This is the only place that knows it, for the server
 * and for the page alike.
 *
 * <p>A race is a body. Another body, or none ("human", here always null), takes every body he has. What he has learned stays,
 * and something learned comes beside all he holds. Any single power can be taken by itself ({@link RaceChange.Order#alone}).
 */
public final class RaceRule {
    private static final Set<ResourceLocation> BODIES =
            Set.of(RaceChange.VAMPIRE, RaceChange.ZOMBIE, RaceChange.PILLAR, RaceChange.ULTIMATE);

    private RaceRule() {}

    /** Whether writing this takes the place of anything he may hold. */
    static boolean replaces(@Nullable ResourceLocation destination) {
        return destination == null || BODIES.contains(destination);
    }

    /** Which of the powers he holds go out for it, in the order he got them. */
    public static List<ResourceLocation> outgoing(RaceHeld held, @Nullable ResourceLocation destination) {
        return replaces(destination) ? held.types().stream().filter(BODIES::contains).toList() : List.of();
    }

    /**
     * All he holds once it is written: what stays, then what has come. Empty for a human who has learned nothing.
     *
     * @param going  what is taken from him
     * @param coming what he gets, null for nothing
     * @param along  what goes with a power he holds or comes with another, by that power
     */
    public static List<ResourceLocation> after(List<ResourceLocation> held, List<ResourceLocation> going,
            @Nullable ResourceLocation coming, Map<ResourceLocation, List<ResourceLocation>> along) {
        var left = new ArrayList<>(held);
        for (var gone : going) {
            left.remove(gone);
            left.removeAll(along.getOrDefault(gone, List.of()));
        }
        if (coming != null) {
            left.add(coming);
            left.addAll(along.getOrDefault(coming, List.of()));
        }
        return left;
    }

    /** Whether one of these brings the power along by itself, and takes it with it: the Ultimate Lifeform does that with Hamon. */
    static boolean comesAlong(ResourceLocation power, List<ResourceLocation> written) {
        return RaceChange.HAMON.equals(power) && written.contains(RaceChange.ULTIMATE);
    }

    /** Whether writing this would change anything for him. */
    static boolean changes(RaceHeld held, @Nullable ResourceLocation destination) {
        return destination == null ? !outgoing(held, null).isEmpty() : !held.has(destination);
    }
}
