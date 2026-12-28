package rotp.addons.sbrextras.client.explosives;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.explosives.ExplosivesFeature;
import rotp.addons.sbrextras.explosives.ExtrasComponents;
import rotp.addons.sbrextras.explosives.ExtrasItems;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ExplosivesClient {
    private ExplosivesClient() {}

    @SubscribeEvent
    public static void supply(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.COMBAT) return;
        ExtrasItems.tabStacks(ExtrasClient.current()).forEach(event::accept);
    }

    @SubscribeEvent
    public static void properties(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(ExtrasItems.EXPLOSIVE.get(), ExtrasAddon.id("count"),
                    (stack, level, living, seed) -> stack.getCount() >= 4 ? 1 : 0);
            ItemProperties.register(ExtrasItems.DETONATOR.get(), ExtrasAddon.id("countdown"),
                    (stack, level, living, seed) -> stack.getOrDefault(ExtrasComponents.ITEM_DETONATOR.get(),
                            ExtrasComponents.Detonator.IDLE).active() ? 1 : 0);
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ExplosivesFeature.EXPLOSIVE.get(), ThrownItemRenderer::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        BeltLayer.reload();
        for (var skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) BeltLayer.attach(renderer);
        }
        for (var type : event.getEntityTypes()) {
            if (event.getRenderer(type) instanceof LivingEntityRenderer<?, ?> renderer
                    && renderer.getModel() instanceof HumanoidModel<?>) {
                BeltLayer.attach(renderer);
            }
        }
    }
}
