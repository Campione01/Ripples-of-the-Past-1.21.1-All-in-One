package rotp.addons.twoh.client.overwrite;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.core.api.entity.PlayerVessels;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class ConversionCarrierView {
    private static LocalPlayer subject;
    private static UUID holder;

    private ConversionCarrierView() {}

    public static void accept(Player viewer, ConversionCarrierPayload payload) {
        if (!(viewer instanceof LocalPlayer local) || local != Minecraft.getInstance().player) return;
        holder = payload.holder().orElse(null);
        subject = holder == null ? null : local;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderCarrier(RenderPlayerEvent.Pre event) {
        if (hides(event.getEntity())) event.setCanceled(true);
    }

    /** Whether the player of this client looks out of a thing this player carries, whose body would be all around his eyes. */
    public static boolean hides(Player player) {
        if (holder == null || !holder.equals(player.getUUID())) return false;
        Minecraft minecraft = Minecraft.getInstance();
        return subject != null && minecraft.player == subject && minecraft.getCameraEntity() == subject
                && minecraft.options.getCameraType().isFirstPerson() && PlayerVessels.isBound(subject);
    }

    /**
     * Whether this is the player of this client, held in a thing that is seen in the world in his place. The game would draw
     * his head there as well, as every spectator sees his own. One who rides in what he is held in is not in a thing of ours.
     */
    public static boolean isInThing(Entity entity) {
        return entity == Minecraft.getInstance().player && PlayerVessels.isBound(entity) && !entity.isPassenger();
    }

    /** A respawn or a change of dimension makes a new local player: the old one must not stay held here. */
    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        if (subject != null && subject == event.getOldPlayer()) {
            subject = event.getNewPlayer();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        subject = null;
        holder = null;
    }
}
