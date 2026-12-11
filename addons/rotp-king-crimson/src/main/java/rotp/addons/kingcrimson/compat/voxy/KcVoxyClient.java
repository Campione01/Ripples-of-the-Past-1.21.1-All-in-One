package rotp.addons.kingcrimson.compat.voxy;

import net.neoforged.neoforge.common.NeoForge;

/** Client only. Without Voxy, Sodium and Iris nothing of the Voxy support runs. */
public final class KcVoxyClient {
    private KcVoxyClient() {}

    public static void register() {
        if (KcVoxyStatus.applicable()) {
            NeoForge.EVENT_BUS.register(KcVoxyClientEvents.class);
            if (KcVoxyTrace.ENABLED && KcVoxyStatus.timing()) {
                NeoForge.EVENT_BUS.register(KcVoxyTraceEvents.class);
            }
        }
    }
}
