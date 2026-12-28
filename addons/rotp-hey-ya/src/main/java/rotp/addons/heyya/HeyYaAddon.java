package rotp.addons.heyya;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import rotp.addons.heyya.compat.mwp.HeyYaMobTactic;

@Mod(HeyYaMod.MOD_ID)
public final class HeyYaAddon {
    public HeyYaAddon(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, HeyYaConfig.SPEC, "rotp-hey-ya-server.toml");
        HeyYaMod.register(bus);
        if (ModList.get().isLoaded("rotp_mwp")) {
            HeyYaMobTactic.register();
        }
    }
}
