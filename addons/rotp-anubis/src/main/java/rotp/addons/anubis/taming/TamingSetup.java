package rotp.addons.anubis.taming;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.anubis.api.Attunement;

/** Lane taming: whom it obeys, and how one gets there. */
public final class TamingSetup {
    private TamingSetup() {}

    public static Attunement register(IEventBus modBus) {
        Taming taming = new Taming();
        // Only now, after the will: of two lines in one tick the holder reads the last, and here that is the one that counts.
        modBus.addListener((FMLCommonSetupEvent setup) -> NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, taming::onDeath));
        return taming;
    }
}
