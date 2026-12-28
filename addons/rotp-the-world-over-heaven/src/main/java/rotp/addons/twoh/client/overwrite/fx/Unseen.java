package rotp.addons.twoh.client.overwrite.fx;

import java.util.List;

import javax.annotation.Nullable;

/**
 * What the viewer writes on himself while a page of ours covers the world: it would be over before he sees himself again,
 * so it begins when the page is gone. Only the last one waits; closing a page must not play a whole list.
 */
final class Unseen {
    @Nullable
    private OwFx.Event waiting;

    /** The part of a release that plays at once. */
    OwFx.Event take(OwFx.Event event, int viewer, boolean covered) {
        List<OwFx.Spot> own = event.spots().stream().filter(spot -> isOn(spot, viewer)).toList();
        if (!covered || own.isEmpty()) {
            return event;
        }
        waiting = event.with(List.of(own.getLast()));
        return event.with(event.spots().stream().filter(spot -> !isOn(spot, viewer)).toList());
    }

    private static boolean isOn(OwFx.Spot spot, int viewer) {
        return spot.entityId() >= 0 && spot.entityId() == viewer;
    }

    /** What has waited, once the page is gone. */
    @Nullable
    OwFx.Event due(boolean covered) {
        if (covered) {
            return null;
        }
        OwFx.Event event = waiting;
        waiting = null;
        return event;
    }

    void clear() {
        waiting = null;
    }
}
