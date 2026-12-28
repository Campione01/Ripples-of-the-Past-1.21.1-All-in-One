package rotp.addons.lonesomeme.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.lonesomeme.LonesomeMeAddon;

@Mod(value = LonesomeMeAddon.MOD_ID, dist = Dist.CLIENT)
public final class LonesomeMeClientMod {
    public LonesomeMeClientMod(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
