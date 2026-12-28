package rotp.addons.twoh.client.overwrite.fx;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.core.api.client.soul.SoulDescentStyles;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * The look of the revive's soul descent (ReviveService begins it as rotp_twoh:revive): realistic while the realistic
 * skill effects are on, the default, else pixel. Asked at each descent, so the setting applies at once. Core draws a
 * realistic look it does not have yet as its pixel one.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class ReviveDescentStyle {
    private ReviveDescentStyle() {}

    static SoulDescentStyles.Style style(boolean realistic) {
        return realistic ? SoulDescentStyles.Style.REALISTIC : SoulDescentStyles.Style.PIXEL;
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SoulDescentStyles.register(TheWorldOverHeavenAddon.id("revive"),
                () -> style(CanonFxConfig.realisticSkillEffects())));
    }
}
