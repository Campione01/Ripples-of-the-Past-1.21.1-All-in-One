package rotp.addons.twoh.overwrite.conversion;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.ConversionCarrierPayload;
import rotp.core.api.entity.PlayerVessels;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class ConversionCarrierSync {
    private static final Map<ServerPlayer, UUID> LAST_HOLDER = new WeakHashMap<>();

    private ConversionCarrierSync() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            refresh(player, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player, true);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player, true);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        // Vanilla reuses the entity ID for the new player, and installs it on the connection after this event.
        if (event.getEntity() instanceof ServerPlayer player) LAST_HOLDER.remove(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LAST_HOLDER.remove(player);
    }

    private static void refresh(ServerPlayer subject, boolean resend) {
        if (subject.hasDisconnected() || subject.connection == null || subject.connection.player != subject
                || !subject.connection.getConnection().isConnected()
                || !subject.connection.hasChannel(ConversionCarrierPayload.TYPE)) return;
        UUID holder = inventoryHolder(subject);
        UUID previous = holder == null ? LAST_HOLDER.remove(subject) : LAST_HOLDER.put(subject, holder);
        if ((resend && holder != null) || !Objects.equals(previous, holder)) {
            PacketDistributor.sendToPlayer(subject, new ConversionCarrierPayload(Optional.ofNullable(holder)));
        }
    }

    @Nullable
    private static UUID inventoryHolder(ServerPlayer subject) {
        var server = subject.server;
        UUID subjectId = subject.getUUID();
        var conversion = ConversionLedger.get(server).subject(subjectId);
        if (conversion == null || conversion.phase != ConversionLedger.Phase.ACTIVE
                || conversion.result.kind() != ConversionResult.Kind.ITEM
                || conversion.site.kind() != VesselLocations.Kind.INVENTORY) return null;
        if (PlayerVessels.binding(server, subjectId).filter(binding -> ConversionService.SOURCE.equals(binding.source())
                && conversion.bindingToken.equals(binding.token())).isEmpty()) return null;

        UUID holderId = conversion.site.entity();
        ServerPlayer holder = server.getPlayerList().getPlayer(holderId);
        // The known inventory location may be stale while a menu is still open.
        return holder != null && !holder.hasDisconnected()
                && ConversionService.observe(server, conversion).presence() == VesselLocations.Presence.PRESENT
                ? holderId : null;
    }
}
