package rotp.addons.twoh.client.canonfx;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;

/**
 * The add-on's client-only entry point: registers the canon FX client config (CANON-FX.md 6) without touching the
 * add-on's main class, and NeoForge's own configuration screen for the add-on (mods list, then Config; CANON-FX.md
 * 12.2), which lists the client, common and server settings as the other add-ons' screens do.
 */
@Mod(value = TheWorldOverHeavenAddon.MOD_ID, dist = Dist.CLIENT)
public final class CanonFxClientMod {
    public CanonFxClientMod(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, CanonFxConfig.SPEC, TheWorldOverHeavenAddon.MOD_ID + "-client.toml");
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new ConfigurationScreen(mod, parent,
                (context, key, element) -> key.equals(TwohConfig.RULE_LIMITS_NOTE) ? null : element));
    }
}
