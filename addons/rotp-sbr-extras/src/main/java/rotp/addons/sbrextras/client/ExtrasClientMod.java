package rotp.addons.sbrextras.client;

import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.client.settings.WorldSettingsScreen;
import rotp.core.api.client.AddonSettingsPages;
import rotp.core.config.editor.ConfigEntry.Side;

/** The open world's settings page, from the JoJo settings and from the mod list's Config button. */
@Mod(value = ExtrasAddon.MOD_ID, dist = Dist.CLIENT)
public final class ExtrasClientMod {
    public ExtrasClientMod(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new WorldSettingsScreen(parent));
        AddonSettingsPages.register(ExtrasAddon.id("world_settings"), Side.SERVER,
                Component.translatable("rotp_sbr_extras.configuration.worldSettings"), Component.empty(),
                WorldSettingsScreen::new);
    }
}
