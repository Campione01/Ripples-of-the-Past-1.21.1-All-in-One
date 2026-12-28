package rotp.addons.anubis.grip;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.EndReason;

/** What happens to holders from outside. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class GripEvents {
    private GripEvents() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Pre event) {
        Grips.tick(event.getServer());
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        Grips.resume(event.getEntity());
    }

    /** Fires before the player is saved. */
    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Grips.release(event.getEntity(), EndReason.LEFT_WORLD);
    }

    /** Last, and only for a death that nothing has prevented; the sword then falls with everything else they carried. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            Grips.release(event.getEntity(), EndReason.DIED);
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        Grips.forgetAll();
    }
}
