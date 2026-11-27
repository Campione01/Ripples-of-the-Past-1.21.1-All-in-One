package rotp.core.client.entityrender.stand.aura;

import java.util.IdentityHashMap;
import java.util.Map;

import rotp.core.api.client.render.StandAuraFx;

final class FrameRequestQueue<T> {
    private final Map<T, Request> requests = new IdentityHashMap<>();

    synchronized void queue(T target, Integer color) {
        queue(target, color, StandAuraFx.Style.NORMAL);
    }

    /** An explicit colour replaces this frame's request with its style; a default request never replaces one. */
    synchronized void queue(T target, Integer color, StandAuraFx.Style style) {
        if (target == null) {
            return;
        }
        if (color != null) {
            requests.put(target, new Request(color & 0xFFFFFF, style));
        }
        else {
            requests.putIfAbsent(target, new Request(null, style));
        }
    }

    synchronized Request consume(T target) {
        return requests.remove(target);
    }

    synchronized void clear() {
        requests.clear();
    }

    synchronized int sizeForTest() {
        return requests.size();
    }

    record Request(Integer color, StandAuraFx.Style style) {
        Request(Integer color) {
            this(color, StandAuraFx.Style.NORMAL);
        }
    }
}
