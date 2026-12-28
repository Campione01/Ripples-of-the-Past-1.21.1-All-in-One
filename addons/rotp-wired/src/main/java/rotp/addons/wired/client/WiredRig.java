package rotp.addons.wired.client;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;

import com.google.gson.JsonParser;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import rotp.addons.wired.WiredAddon;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel;

@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT)
public final class WiredRig {
    static final ResourceLocation HOOK = WiredAddon.id("textures/entity/wired_hook.png");
    static final ResourceLocation MOUTH = WiredAddon.id("textures/entity/wired_mouth.png");
    static final ResourceLocation WIRE = WiredAddon.id("textures/entity/wired_wire.png");
    static final ResourceLocation SLAP = WiredAddon.id("player_wired");
    static Parts parts;

    private WiredRig() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AddonPlayerAnimations.register(SLAP, WiredRigMotion::slap));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(WiredAddon.HOOK.get(), WiredRigHookRenderer::new);
        event.registerEntityRenderer(WiredAddon.POT_HOOK.get(), WiredRigHookRenderer::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new WiredRigHead(renderer));
            }
        }
    }

    @SubscribeEvent
    public static void resources(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager ->
                parts = new Parts(load(manager, "wired_hook"),
                        load(manager, "wired_winch").getChild("mouth_anchor"),
                        load(manager, "wired_mouth").getChild("mouth_anchor")));
    }

    private static ModelPart load(ResourceManager manager, String name) {
        ResourceLocation file = WiredAddon.id("geo/" + name + ".geo.json");
        try (Reader reader = manager.getResourceOrThrow(file).openAsReader()) {
            return ParseModEntityModel.parse(JsonParser.parseReader(reader),
                    ParseModEntityModel.ModelFormat.GECKO).bakeRoot();
        }
        catch (IOException error) {
            throw new UncheckedIOException("Failed to load " + file, error);
        }
    }

    record Parts(ModelPart hook, ModelPart winch, ModelPart mouth) {}
}
