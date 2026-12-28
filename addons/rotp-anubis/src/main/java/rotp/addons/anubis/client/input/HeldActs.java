package rotp.addons.anubis.client.input;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.net.AnubisPackets;

/** Tells the server which act the holder's button asks for. One that lasts gets one release, however its button comes up. */
final class HeldActs {
    private static final Map<HolderAct, BooleanSupplier> DOWN = new EnumMap<>(HolderAct.class);

    private HeldActs() {}

    /** @param stillDown asked once a tick for an act that lasts while its button is down */
    static void press(HolderAct act, BooleanSupplier stillDown) {
        if (DOWN.containsKey(act)) {
            return;
        }
        if (act.held()) {
            DOWN.put(act, stillDown);
        }
        AnubisPackets.sendAct(act, true);
    }

    static boolean isDown(HolderAct act) {
        return DOWN.containsKey(act);
    }

    static void tick() {
        DOWN.entrySet().removeIf(act -> {
            boolean up = !act.getValue().getAsBoolean();
            if (up) {
                AnubisPackets.sendAct(act.getKey(), false);
            }
            return up;
        });
    }

    /** The world is gone, and with it whoever would want to know. */
    static void forget() {
        DOWN.clear();
    }
}
