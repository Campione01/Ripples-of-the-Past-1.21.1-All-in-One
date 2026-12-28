package rotp.addons.wired;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT)
public final class WiredInput {
    @SubscribeEvent
    public static void wheel(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !mc.player.hasData(WiredAddon.PORTAL.get())) return;
        WiredData data = WiredData.of(mc.player);
        if (data.active() && (data.held(0) || data.held(1))) {
            PacketDistributor.sendToServer(new WiredPackets.Wheel(event.getScrollDeltaY() > 0));
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void preference(ClientTickEvent.Post event) {
        var user = Minecraft.getInstance().player;
        if (user == null || !user.hasData(WiredAddon.PORTAL.get())) return;
        WiredData data = WiredData.of(user);
        boolean mouth = WiredAddon.MOUTH.get();
        if (data.active() && data.mouth() != mouth) {
            data.mouth(mouth);
            PacketDistributor.sendToServer(new WiredPackets.Mouth(mouth));
        }
    }
}
