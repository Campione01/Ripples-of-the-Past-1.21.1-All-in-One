package rotp.addons.whitesnake.standdisc;

import rotp.addons.whitesnake.WhitesnakeAddon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = WhitesnakeAddon.MOD_ID)
public final class WhitesnakeStandDiscEvents {
    private WhitesnakeStandDiscEvents() {}

    // the core's disc item then takes the Stand in, whoever holds the disc
    @SubscribeEvent
    public static void onRightClickItem(
            PlayerInteractEvent.RightClickItem event) {
        StandDiscService.releaseOldReserve(
                event.getEntity().getServer(), event.getItemStack());
    }

    @SubscribeEvent
    public static void onLoggedIn(
            PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StandDiscService.settleOldLoss(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player replacement = event.getEntity();
        if (replacement.level().isClientSide()) {
            return;
        }
        WhitesnakeAddon.standDiscState(replacement).copyFrom(
                WhitesnakeAddon.standDiscState(original));
    }
}
