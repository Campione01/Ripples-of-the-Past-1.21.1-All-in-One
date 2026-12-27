package rotp.core.client.entityrender.stand.aura;

import java.util.IdentityHashMap;
import java.util.Map;

import rotp.core.api.client.render.StandAuraFx;

final class FrameRequestQueue<T> {
    private final Map<T, Request> requests = new IdentityHashMap<>();

    synchronized void queue(T target, Integer color) {
        queue(target, color, StandAuraFx.Style.NORMAL);
    }

    synchronized void queue(T target, Integer color, StandAuraFx.Style style) {
        queue(target, color, style, 1.0F);
    }

    /** An explicit colour replaces this frame's request with its style and strength; a default request never replaces one. */
    synchronized void queue(T target, Integer color, StandAuraFx.Style style, float strength) {
        if (target == null) {
            return;
        }
        if (color != null) {
            requests.put(target, new Request(color & 0xFFFFFF, style, strength));
        }
        else {
            requests.putIfAbsent(target, new Request(null, style, strength));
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

    /** {@code strength}: the share of the aura's usual opacity, held to 0 to 1; what is no number is 0. */
    record Request(Integer color, StandAuraFx.Style style, float strength) {
        Request {
            strength = strength > 0.0F ? Math.min(strength, 1.0F) : 0.0F;
        }
    }
}
