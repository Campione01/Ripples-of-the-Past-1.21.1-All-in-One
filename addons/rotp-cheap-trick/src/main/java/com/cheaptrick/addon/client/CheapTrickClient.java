package com.cheaptrick.addon.client;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.net.ClientState;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = CheapTrickAddon.MOD_ID, dist = Dist.CLIENT)
public final class CheapTrickClient {
    private static final PlayerSkin.Model[] SKINS = {PlayerSkin.Model.WIDE, PlayerSkin.Model.SLIM};

    public CheapTrickClient(IEventBus modBus) {
        modBus.addListener(CheapTrickClient::registerLayerDefinitions);
        modBus.addListener(CheapTrickClient::addLayers);
        NeoForge.EVENT_BUS.addListener(CheapTrickClient::onLoggingOut);
    }

    private static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CheapTrickModel.LAYER_LOCATION, CheapTrickModel::createBodyLayer);
    }

    private static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : SKINS) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new CheapTrickLayer(renderer,
                        new CheapTrickModel(event.getEntityModels().bakeLayer(CheapTrickModel.LAYER_LOCATION))));
            }
        }
    }

    // The donor kept the last carrier across connections; a new server sends its own snapshot after login.
    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
    }
}
