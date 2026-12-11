package rotp.addons.maidinheaven.compat.tlm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihMenuTypes;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.network.MihNetwork;

public final class TlmClientCompat {
    private TlmClientCompat() {}

    public static void init(IEventBus modBus) {
        if (TlmHooks.clientReady("disc-panel")) {
            modBus.addListener((RegisterMenuScreensEvent event) -> event.register(MihMenuTypes.<MihPanelMenu>panel(), MihPanelScreen::new));
        }
        boolean backpack = TlmHooks.clientReady("disc-backpack");
        if (backpack) {
            modBus.addListener((RegisterMenuScreensEvent event) -> event.register(MihMenuTypes.<MihBackpackMenu>backpack(), MihBackpackScreen::new));
        }
        if (TlmHooks.clientReady("backpack-button") && backpack) {
            MihBackpackButton.register();
        }
        // the whole job name is a mixin its plugin already guarded; this only writes the branch's WARN when it is off
        TlmHooks.clientReady(TlmHooks.TASK_NAME);
    }

    static boolean canShowBackpack() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && TlmHooks.clientReady("disc-backpack")
                && MihNetwork.backpackSupported(connection::hasChannel);
    }
}
