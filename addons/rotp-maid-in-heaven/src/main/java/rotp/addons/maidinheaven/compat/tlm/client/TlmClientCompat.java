package rotp.addons.maidinheaven.compat.tlm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;

import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihMenuTypes;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.network.MihNetwork;
import rotp.addons.maidinheaven.ops.MihVessel;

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
        NeoForge.EVENT_BUS.addListener(MihGiftCue::onClientTick);
        NeoForge.EVENT_BUS.addListener(MihGiftCue::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(MihGiftCue::onTooltip);
        // the whole job name is two mixins their plugin already guarded; this only writes a branch's WARN when it is off
        TlmHooks.clientReady(TlmHooks.TASK_NAME);
        TlmHooks.clientReady(TlmHooks.TASK_ROW_NAME);
    }

    static boolean canShowBackpack() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && TlmHooks.clientReady("disc-backpack")
                && MihNetwork.backpackSupported(connection::hasChannel);
    }

    static boolean canShowCorpse() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && MihVessel.supportsCorpsePanel(connection::hasChannel);
    }
}
