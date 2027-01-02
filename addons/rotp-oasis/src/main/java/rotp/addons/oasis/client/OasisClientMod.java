package rotp.addons.oasis.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.oasis.OasisAddon;

/** The settings in the list of mods. */
@Mod(value = OasisAddon.MOD_ID, dist = Dist.CLIENT)
public final class OasisClientMod {
    public OasisClientMod(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
