package rotp.addons.yellowtemperance.client;

import java.util.Map;

import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.client.entityrender.entities.NoopEntityRenderer;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudRefs;
import rotp.core.client.ui.hud_layout.HudSpec;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseClientBridge;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(
        modid = YellowTemperanceAddon.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class YellowTemperanceClientEvents {
    private static final ModelLayerLocation SLIME_DEFAULT = new ModelLayerLocation(
            YellowTemperanceAddon.id("manga_slime"), "main");
    private static final ModelLayerLocation SLIME_SLIM = new ModelLayerLocation(
            YellowTemperanceAddon.id("manga_slime_slim"), "main");
    // just over the skin's own outer layer on the body and limbs
    private static final CubeDeformation SLIME_INFLATE = new CubeDeformation(0.3F);

    static {
        DisguiseClientBridge.install(
                DisguiseSelectionScreen::open);
    }

    private YellowTemperanceClientEvents() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        if (!ModList.get().isLoaded("appleskin")) {
            return;
        }
        try {
            NeoForge.EVENT_BUS.register(YellowTemperanceAppleSkin.class);
        }
        catch (LinkageError unknown) {
            LogUtils.getLogger().warn(
                    "This AppleSkin is not the one Yellow Temperance knows; its overlays keep their own icons", unknown);
        }
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(
            EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(SLIME_DEFAULT,
                () -> LayerDefinition.create(PlayerModel.createMesh(SLIME_INFLATE, false), 64, 64));
        event.registerLayerDefinition(SLIME_SLIM,
                () -> LayerDefinition.create(PlayerModel.createMesh(SLIME_INFLATE, true), 64, 64));
    }

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                YellowTemperanceAddon.CONTROLLER.get(),
                NoopEntityRenderer::new);
        ClothesLookPolicies.register(
                YellowTemperanceAddon.id("disguise"),
                YellowTemperanceDisguiseLayer::clothesLook);
    }

    // 1.16 ClientInit added the erosion layer to every living renderer and the disguise layer to the
    // player's. Its YellowTemperanceLayer, the coating, was never added to anything; the slime layer here is the
    // manga's, by choice in the module's settings.
    @SubscribeEvent
    public static void addLayers(
            EntityRenderersEvent.AddLayers event) {
        YellowTemperanceDisguiseLayer.clearCache();
        EntityModelSet models = event.getEntityModels();
        // ModelPart stores normalized UVs. The original sheet dimensions live on the layer definition.
        Map<ModelLayerLocation, LayerDefinition> layers =
                ObfuscationReflectionHelper.getPrivateValue(EntityModelSet.class, models, "roots");
        for (var entityType : event.getEntityTypes()) {
            ModelLayerLocation body = new ModelLayerLocation(EntityType.getKey(entityType), "main");
            addErosionLayer(event.getRenderer(entityType), layers.get(body));
        }
        for (PlayerSkin.Model skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer == null) {
                continue;
            }
            addErosionLayer(renderer, layers.get(ModelLayers.PLAYER));
            renderer.addLayer(new YellowTemperanceDisguiseLayer(
                    renderer,
                    models.bakeLayer(ModelLayers.PLAYER),
                    models.bakeLayer(ModelLayers.PLAYER_SLIM)));
            boolean slim = skin == PlayerSkin.Model.SLIM;
            renderer.addLayer(new YellowTemperanceSlimeLayer<>(
                    renderer,
                    new PlayerModel<>(models.bakeLayer(slim ? SLIME_SLIM : SLIME_DEFAULT), slim)));
        }
    }

    @SubscribeEvent
    public static void registerHud(
            RegisterGuiLayersEvent event) {
        event.wrapLayer(
                VanillaGuiLayers.FOOD_LEVEL,
                YellowTemperanceFoodHud::new);
        event.registerAboveAll(
                YellowTemperanceAddon.id("doll_hud"),
                new YellowTemperanceDollHud());
        HudLayout.register(HudSpec.builder(YellowTemperanceFoodHud.FOOD_ROW, YellowTemperanceAddon.MOD_ID)
                .anchor(new HudAnchor(HudRef.STATUS_RIGHT, 1, 0, 1, 1, false)).statusRow(HudRef.STATUS_RIGHT)
                .tags("stand:yellow_temperance")
                .box(frame -> YellowTemperanceFoodHud.rowBox(frame.width() / 2 + 91, frame.height() - HudRefs.STATUS_BASE))
                .visible(YellowTemperanceFoodHud::shown).relevant(YellowTemperanceFoodHud::yellowTemperanceUser)
                .preview((graphics, frame, box) -> YellowTemperanceFoodHud.preview(graphics, box))
                .build());
        HudLayout.register(HudSpec.builder(YellowTemperanceDollHud.DOLL, YellowTemperanceAddon.MOD_ID)
                .anchor(HudAnchor.above(HudRef.HOTBAR)).tags("stand:yellow_temperance")
                .box(frame -> YellowTemperanceDollHud.box(frame.width(), frame.height()))
                .visible(YellowTemperanceDollHud::shown).relevant(YellowTemperanceFoodHud::yellowTemperanceUser)
                .preview((graphics, frame, box) -> YellowTemperanceDollHud.preview(graphics, box))
                .build());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void addErosionLayer(EntityRenderer<?> renderer, LayerDefinition body) {
        if (renderer instanceof LivingEntityRenderer livingRenderer) {
            livingRenderer.addLayer(
                    new YellowTemperanceErosionLayer<>(livingRenderer, body));
        }
    }
}
