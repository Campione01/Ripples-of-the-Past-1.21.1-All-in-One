package rotp.addons.bnrwk.network;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import rotp.addons.bnrwk.BnrwkAddon;

/** Who holds the vanilla use key down, by the client's own edges (1.16 UseKeyTracker). */
@EventBusSubscriber(modid = BnrwkAddon.MOD_ID)
public final class UseKeyTracker {
    private static final Set<UUID> DOWN = ConcurrentHashMap.newKeySet();

    private UseKeyTracker() {}

    public static void set(UUID player, boolean down) {
        if (down) {
            DOWN.add(player);
        }
        else {
            DOWN.remove(player);
        }
    }

    public static boolean isDown(@Nullable Player player) {
        return player != null && DOWN.contains(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        DOWN.remove(event.getEntity().getUUID());
    }
}
