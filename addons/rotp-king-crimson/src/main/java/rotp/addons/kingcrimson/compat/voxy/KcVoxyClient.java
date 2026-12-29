package rotp.addons.kingcrimson.compat.voxy;

import net.neoforged.neoforge.common.NeoForge;

/** Client only. Voxy and Sodium suffice when no shader pack is in use. */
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
