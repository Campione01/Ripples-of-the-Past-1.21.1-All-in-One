package rotp.addons.softandwet.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;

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
        HudLayout.register(HudSpec.builder(ShootingHud.SPIN_METER, SoftAndWetAddon.MOD_ID)
                .anchor(HudAnchor.rightOf(HudRef.CROSSHAIR)).stack(HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT)
                .tags("stand:soft_and_wet")
                .box(frame -> ShootingHud.spinBox(frame.width(), frame.height()))
                .visible(ShootingHud::shown).relevant(ShootingHud::softAndWetUser)
                .preview((graphics, frame, box) -> ShootingHud.previewSpin(graphics, frame.width(), frame.height()))
                .build());
        // INLINE: the tiles look like vanilla's effect icons and sit right under their rows, before other members
        HudLayout.register(HudSpec.builder(PlunderedHud.ID, SoftAndWetAddon.MOD_ID)
                .anchor(HudAnchor.TOP_RIGHT).stack(HudStack.TOP_RIGHT, HudTier.INLINE).tags("any")
                .box(frame -> PlunderedHud.defaultBox(frame.width()))
                .visible(PlunderedHud::shown)
                .preview((graphics, frame, box) -> PlunderedHud.preview(graphics, frame.width()))
                .build());
    }
}
