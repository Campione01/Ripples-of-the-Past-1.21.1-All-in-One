package rotp.addons.bnrwk.client;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.bnrwk.ArmedItems;
import rotp.addons.bnrwk.BnrwkAddon;

/** The clock pin on an item in the player's own hand is heard as one on a body is: no entity ticks for it. */
@EventBusSubscriber(modid = BnrwkAddon.MOD_ID, value = Dist.CLIENT)
public final class ArmedItemTick {
    private static final int INTERVAL_TICKS = 40;
    private static int ticksLeft;

    private ArmedItemTick() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (mc.player == null || !ArmedItems.isTicking(mc.player.getMainHandItem())
                && !ArmedItems.isTicking(mc.player.getOffhandItem())) {
            ticksLeft = 0;
            return;
        }
        if (--ticksLeft <= 0) {
            mc.player.playSound(BnrwkAddon.TICK.get(), 0.25F, 1.0F);
            ticksLeft = INTERVAL_TICKS;
        }
    }
}
