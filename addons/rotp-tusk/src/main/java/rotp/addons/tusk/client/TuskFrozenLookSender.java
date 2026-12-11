package rotp.addons.tusk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskFrozenLookPayload;
import rotp.addons.tusk.time.TuskTimeStop;

@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class TuskFrozenLookSender {
    private TuskFrozenLookSender() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void clientTick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != null && minecraft.getConnection() != null && !minecraft.isPaused()
                && minecraft.getCameraEntity() == player && TuskTimeStop.powered(player)
                && TuskTimeStop.frozen(player)) {
            PacketDistributor.sendToServer(new TuskFrozenLookPayload(player.getYRot(), player.getXRot()));
        }
    }
}
