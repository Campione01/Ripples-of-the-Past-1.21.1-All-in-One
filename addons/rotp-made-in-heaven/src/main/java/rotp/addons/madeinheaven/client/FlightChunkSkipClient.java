package rotp.addons.madeinheaven.client;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenClientConfig;
import rotp.addons.madeinheaven.network.FlightChunkSkipPayloads;
import rotp.core.api.control.ClientFlightTransit;

@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class FlightChunkSkipClient {
    private static final KeyMapping TOGGLE = new KeyMapping("rotp_mih.key.flightChunkSkip",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.jojo_ripples");

    private static Connection preferenceConnection;
    private static boolean lastPreference;

    private FlightChunkSkipClient() {}

    public static void offer(long session) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !MadeInHeavenClientConfig.SPEC.isLoaded()
                || !MadeInHeavenClientConfig.FLIGHT_CHUNK_SKIP.get()) return;
        ClientFlightTransit.offer(player, session,
                position -> FlightChunkSkipPayloads.acceptOffer(session, position),
                (sequence, position, yaw, pitch, land) ->
                        FlightChunkSkipPayloads.sendSample(session, sequence, position, yaw, pitch, land));
    }

    public static void begin(long session, Vec3 authoritativePos, float yaw, float pitch) {
        ClientFlightTransit.begin(session, authoritativePos, yaw, pitch);
    }

    public static void approach(long session) {
        ClientFlightTransit.approach(session);
    }

    public static void commit(long session, int teleportId, ChunkPos center, List<ChunkPos> requiredChunks) {
        ClientFlightTransit.commit(session, teleportId, center, requiredChunks,
                id -> FlightChunkSkipPayloads.sendReady(session, id));
    }

    public static void finish(long session) {
        ClientFlightTransit.finish(session);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        ClientFlightTransit.tick(player);
        if (player == null || !MadeInHeavenClientConfig.SPEC.isLoaded()) return;
        boolean current = MadeInHeavenClientConfig.FLIGHT_CHUNK_SKIP.get();
        boolean enabled = current;
        while (TOGGLE.consumeClick()) enabled = !enabled;
        if (enabled != current) {
            MadeInHeavenClientConfig.FLIGHT_CHUNK_SKIP.set(enabled);
            MadeInHeavenClientConfig.SPEC.save();
        }
        Connection connection = player.connection.getConnection();
        if (connection.isConnected() && (connection != preferenceConnection || enabled != lastPreference)) {
            FlightChunkSkipPayloads.sendPreference(enabled);
            preferenceConnection = connection;
            lastPreference = enabled;
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientFlightTransit.reset();
        preferenceConnection = null;
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(TOGGLE);
        }
    }
}
