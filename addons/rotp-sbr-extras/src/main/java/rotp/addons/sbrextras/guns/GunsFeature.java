package rotp.addons.sbrextras.guns;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.network.GunInputPayload;

public final class GunsFeature {
    private GunsFeature() {}

    public static void register(IEventBus modBus) {
        GunItems.register(modBus);
        GunSounds.register(modBus);
        GunEnchantments.register(modBus);
        GunLoot.register(modBus);
        modBus.addListener(GunInputPayload::register);
        NeoForge.EVENT_BUS.addListener(GunReload::holdInStop);
    }
}
