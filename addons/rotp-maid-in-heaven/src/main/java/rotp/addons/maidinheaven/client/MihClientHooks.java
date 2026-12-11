package rotp.addons.maidinheaven.client;

import rotp.addons.maidinheaven.network.MihMonologuePayload;

/** Client handlers of MiH's payloads; only a client ever loads this class. */
public final class MihClientHooks {
    private MihClientHooks() {}

    public static void onMonologue(MihMonologuePayload payload) {
        MonologuePlayer.start(payload.maidId(), payload.maidName());
    }
}
