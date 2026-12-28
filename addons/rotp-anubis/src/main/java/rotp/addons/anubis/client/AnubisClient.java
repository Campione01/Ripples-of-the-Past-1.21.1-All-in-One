package rotp.addons.anubis.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.fx.EffectSetup;
import rotp.addons.anubis.client.input.InputSetup;
import rotp.addons.anubis.net.AnubisPackets;

/** The client's part. Nothing outside {@code client} may name a class from here. */
@Mod(value = AnubisAddon.MOD_ID, dist = Dist.CLIENT)
public final class AnubisClient {
    public AnubisClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        AnubisPackets.setReceiver(new ClientSword());
        modBus.addListener(AnubisClient::clientSetup);
        InputSetup.register(modBus);
        EffectSetup.register(modBus);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(AntiqueSwordLooks::register);
    }
}
