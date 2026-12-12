package rotp.addons.ger.client;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** The client's own part of the mod's construction: its client settings, which the core's settings screen lists. */
@Mod(value = GoldExperienceRequiemAddon.MOD_ID, dist = Dist.CLIENT)
public final class GerClientMod {
    public GerClientMod(ModContainer container) {
        GerRtzVfxSettings.register(container);
    }
}
