package rotp.addons.heyya.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import rotp.addons.heyya.HeyYaMod;

@EventBusSubscriber(modid = HeyYaMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class HeyYaInfoClient {
    private HeyYaInfoClient() {}

    @SubscribeEvent
    public static void onInterModEnqueue(InterModEnqueueEvent event) {
        // by IMC, as D4C does: the page takes the block by its methods
        InterModComms.sendTo("jojo_ripples", "stand_info_block", HeyYaInfoBlock::new);
    }
}
