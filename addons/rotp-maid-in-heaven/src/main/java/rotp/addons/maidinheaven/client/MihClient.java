package rotp.addons.maidinheaven.client;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.client.TlmClientCompat;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** The client entry: the config screen, the monologue player, and (with Touhou Little Maid) the screens. */
@Mod(value = MaidInHeavenAddon.MOD_ID, dist = Dist.CLIENT)
public final class MihClient {
    public MihClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        NeoForge.EVENT_BUS.addListener(MonologuePlayer::onClientTick);
        NeoForge.EVENT_BUS.addListener(MonologuePlayer::onLoggingOut);
        modBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener(MonologuePlayer.reloadListener()));
        if (MaidInHeavenAddon.isActive()) {
            TlmClientCompat.init(modBus);
        }
    }
}
