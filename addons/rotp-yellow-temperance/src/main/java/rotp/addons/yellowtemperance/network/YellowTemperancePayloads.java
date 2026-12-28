package rotp.addons.yellowtemperance.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class YellowTemperancePayloads {
    private YellowTemperancePayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // 2: the disguise attachment carries the typed name and the search helper; an older peer is refused at login
        var registrar = event.registrar("2");
        registrar.playToServer(
                DisguiseSelectionPayload.TYPE,
                DisguiseSelectionPayload.STREAM_CODEC,
                DisguiseSelectionPayload::handle);
    }
}
