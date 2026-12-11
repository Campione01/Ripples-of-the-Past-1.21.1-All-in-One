package rotp.addons.maidinheaven.network;

import java.util.function.Predicate;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.client.MihClientHooks;
import rotp.addons.maidinheaven.compat.tlm.TlmCompat;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

public final class MihNetwork {
    private MihNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        // Resolve the client class only when a client runs the handler.
        registrar.versioned("3").playToClient(MihMonologuePayload.TYPE, MihMonologuePayload.STREAM_CODEC,
                (payload, context) -> MihClientHooks.onMonologue(payload));
        if (!MaidInHeavenAddon.isActive()) {
            return;
        }
        PayloadRegistrar menus = registrar.optional();
        if (menuReady("disc-panel")) {
            // Negotiation is the capability signal. The panel itself uses vanilla menu sync.
            menus.playToClient(PanelReady.TYPE, PanelReady.CODEC, (payload, context) -> {});
        }
        if (menuReady("disc-backpack")) {
            menus.playToServer(MihOpenBackpackPayload.TYPE, MihOpenBackpackPayload.STREAM_CODEC,
                    (payload, context) -> {
                        if (context.player() instanceof ServerPlayer player) {
                            TlmCompat.openBackpack(player, payload.maidId());
                        }
                    });
            menus.playToServer(MihBackpackFilterPayload.TYPE, MihBackpackFilterPayload.STREAM_CODEC,
                    (payload, context) -> {
                        if (context.player() instanceof ServerPlayer player) {
                            TlmCompat.filterBackpack(player, payload);
                        }
                    });
        }
    }

    private static boolean menuReady(String branch) {
        return FMLEnvironment.dist == Dist.CLIENT ? TlmHooks.clientReady(branch) : TlmHooks.ready(branch);
    }

    public static boolean panelSupported(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(PanelReady.TYPE);
    }

    public static boolean backpackSupported(ServerPlayer player) {
        return player.connection != null && backpackSupported(player.connection::hasChannel);
    }

    public static boolean backpackSupported(Predicate<CustomPacketPayload.Type<?>> hasChannel) {
        return hasChannel.test(MihOpenBackpackPayload.TYPE) && hasChannel.test(MihBackpackFilterPayload.TYPE);
    }

    private record PanelReady() implements CustomPacketPayload {
        private static final Type<PanelReady> TYPE = new Type<>(MaidInHeavenAddon.id("panel_ready"));
        private static final StreamCodec<RegistryFriendlyByteBuf, PanelReady> CODEC = StreamCodec.unit(new PanelReady());

        @Override
        public Type<PanelReady> type() {
            return TYPE;
        }
    }
}
