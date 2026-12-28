package rotp.addons.sbrextras.client.cigarettes;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.cigarettes.CigarettePackItem;
import rotp.addons.sbrextras.cigarettes.CigarettesFeature;
import rotp.addons.sbrextras.client.ExtrasClient;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CigaretteClient {
    private CigaretteClient() {}

    @SubscribeEvent
    public static void extensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new CigarettePose(), CigarettesFeature.CIGARETTE.get());
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var count = ExtrasAddon.id("count");
            ItemProperties.register(CigarettesFeature.CIGARETTE.get(), count,
                    (ItemPropertyFunction) (stack, level, entity, seed) -> stack.getCount());
            ItemProperties.register(CigarettesFeature.PACK.get(), count,
                    (ItemPropertyFunction) (stack, level, entity, seed) -> CigarettePackItem.count(stack));
        });
    }

    @SubscribeEvent
    public static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) {
            CigarettesFeature.tabStacks(ExtrasClient.current()).forEach(event::accept);
        }
    }
}
