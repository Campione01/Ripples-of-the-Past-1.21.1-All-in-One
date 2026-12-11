package rotp.addons.softandwet.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.softandwet.SoftAndWetAddon;

/**
 * Renderers for the new bubbles and Go Beyond, and the two HUD layers. Every entity type the add-on registers needs a
 * renderer on the client, or the first one in view stops the game (EntityRenderDispatcher has none to ask).
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SoftAndWetClientSetup {
    private SoftAndWetClientSetup() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SoftAndWetAddon.PLUNDER_BUBBLE.get(), PlunderBubbleRenderer::new);
        event.registerEntityRenderer(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get(), CombatBubbleRenderer::new);
        event.registerEntityRenderer(SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get(), CombatBubbleRenderer::new);
        event.registerEntityRenderer(SoftAndWetAddon.ITEM_BUBBLE.get(), CombatBubbleRenderer::new);
        event.registerEntityRenderer(SoftAndWetAddon.GO_BEYOND.get(), GoBeyondRenderer::new);
        event.registerEntityRenderer(SoftAndWetAddon.ENCASING_BUBBLE.get(), EncasementBubbleRenderer::new);
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, SoftAndWetAddon.id("shooting"), new ShootingHud());
        event.registerAbove(VanillaGuiLayers.EFFECTS, SoftAndWetAddon.id("plundered"), new PlunderedHud());
    }
}
