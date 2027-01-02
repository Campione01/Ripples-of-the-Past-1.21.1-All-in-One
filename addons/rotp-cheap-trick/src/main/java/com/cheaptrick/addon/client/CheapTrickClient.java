package com.cheaptrick.addon.client;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import com.cheaptrick.addon.net.ClientState;
import com.cheaptrick.addon.net.LookWatch;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.config.client.StandSkinPresets;

@Mod(value = CheapTrickAddon.MOD_ID, dist = Dist.CLIENT)
public final class CheapTrickClient {
    private static final PlayerSkin.Model[] SKINS = {PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM};
    private static final LookWatch LOOK = new LookWatch();

    public CheapTrickClient(IEventBus modBus) {
        modBus.addListener(CheapTrickClient::registerLayerDefinitions);
        modBus.addListener(CheapTrickClient::addLayers);
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerEntityRenderer(CheapTrickAddon.BODY.get(), CheapTrickBodyRenderer::new));
        CheapTrickEntity.pickableWhen(CheapTrickClient::meetsTheCrosshair);
        NeoForge.EVENT_BUS.addListener(CheapTrickClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(CheapTrickClient::onLoggingOut);
    }

    private static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CheapTrickModel.LAYER_LOCATION, CheapTrickModel::createBodyLayer);
    }

    private static void addLayers(EntityRenderersEvent.AddLayers event) {
        CheapTrickModel rider = new CheapTrickModel(event.getEntityModels().bakeLayer(CheapTrickModel.LAYER_LOCATION));
        for (PlayerSkin.Model skin : SKINS) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new CheapTrickLayer<>(renderer, rider));
            }
        }
        for (var type : event.getEntityTypes()) {
            if (event.getRenderer(type) instanceof LivingEntityRenderer<?, ?> renderer
                    && !(renderer instanceof PlayerRenderer)) {
                addMobLayer(renderer, rider);
            }
        }
    }

    private static <T extends net.minecraft.world.entity.LivingEntity, M extends net.minecraft.client.model.EntityModel<T>>
            void addMobLayer(LivingEntityRenderer<T, M> renderer, CheapTrickModel rider) {
        renderer.addLayer(new CheapTrickLayer<>(renderer, rider));
    }

    // The camera is the player's own body, or the Stand they steer.
    private static boolean meetsTheCrosshair(CheapTrickEntity body) {
        LivingEntity host = body.host();
        Entity camera = Minecraft.getInstance().getCameraEntity();
        return host == null || camera != host && !PerceptionBlockers.isBlocked(camera, host);
    }

    // Cheap Trick is in nobody's Stand slot, so the skins tab only keeps the pick: the carrier's client sends it itself.
    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean carrying = minecraft.player != null && minecraft.getConnection() != null
                && ClientState.isCarrier(minecraft.player.getUUID());
        Optional<ResourceLocation> pick = carrying ? pickedLook() : Optional.empty();
        if (LOOK.asks(carrying, pick, ClientState.look())) {
            PacketDistributor.sendToServer(new CheapTrickNetwork.LookPacket(pick));
        }
    }

    private static Optional<ResourceLocation> pickedLook() {
        return StandSkinPresets.of(CheapTrickLayer.STAND).filter(pick -> StandSkinsLoader.getInstance()
                .getStandSkinsView(CheapTrickLayer.STAND).stream().anyMatch(skin -> skin.skinId.equals(pick)));
    }

    // The donor kept the last carrier across connections; a new server sends its own snapshot after login.
    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
    }
}
