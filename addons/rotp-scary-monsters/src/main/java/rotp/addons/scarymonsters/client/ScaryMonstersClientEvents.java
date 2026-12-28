package rotp.addons.scarymonsters.client;

import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.api.client.time.ClientRegionalTimeDilationPolicies;
import rotp.core.api.client.time.ClientRegionalTimeDilationQuery;
import rotp.core.api.client.time.ClientRegionalTimeDilationSurface;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.client.tool.DinosaurGlint;
import rotp.addons.scarymonsters.client.tool.TeethOverlays;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@EventBusSubscriber(
        modid = ScaryMonstersAddon.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class ScaryMonstersClientEvents {
    private static final ResourceLocation INFECTION_ICON =
            ScaryMonstersAddon.id("textures/mob_effect/dinosaur_infection.png");
    private static volatile boolean infectionIconAvailable;

    private ScaryMonstersClientEvents() {}

    @SubscribeEvent
    public static void registerEffectIcons(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
                    GuiGraphics graphics, int x, int y, int blitOffset) {
                drawIcon(graphics, x, y + 7);
                return true;
            }

            @Override
            public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics graphics,
                    int x, int y, float z, float alpha) {
                Minecraft minecraft = Minecraft.getInstance();
                graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
                drawIcon(graphics, x + 3, y + 3);
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                graphics.drawCenteredString(minecraft.font,
                        MobEffectUtil.formatDuration(instance, 1.0F, minecraft.level.tickRateManager().tickrate()),
                        x + 12, y + 15, 0xFFFFFFFF);
                return true;
            }

            private void drawIcon(GuiGraphics graphics, int x, int y) {
                graphics.blit(x, y, 0, 18, 18, infectionIcon());
            }
        }, ScaryMonstersAddon.DINOSAUR_INFECTION);
    }

    public static TextureAtlasSprite infectionIcon() {
        var effect = infectionIconAvailable ? ScaryMonstersAddon.DINOSAUR_INFECTION : MobEffects.POISON;
        return Minecraft.getInstance().getMobEffectTextures().get(effect);
    }

    public static void registerConfigScreen(ModContainer modContainer) {
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ClientRegionalTimeDilationPolicies.register(
                    ScaryMonstersAddon.id("dynamic_vision"),
                    ScaryMonstersClientEvents::dynamicVisionDilation);
            ClothesLookPolicies.registerCover(ScaryMonstersAddon.id("suit"), ScaryPlayerView::coveredClothes);
            DinosaurFormMorph.register();
        });
    }

    /**
     * 1.16 DynamicVisionClientHandler: while the vision is on, the client timer runs at 100 ms per tick instead of 50,
     * so the whole world moves at half speed around the user (the Speed VI it grants makes up for their own pace).
     * The core's TIMER surface is that timer; particles and sounds follow it as they did in 1.16.
     */
    private static float dynamicVisionDilation(ClientRegionalTimeDilationQuery query) {
        LocalPlayer player = query.localPlayer();
        return query.surface() == ClientRegionalTimeDilationSurface.TIMER
                && player != null
                && player.isAlive()
                && ScaryMonstersAddon.state(player).dynamicVision()
                ? 0.5F : 1.0F;
    }

    @SubscribeEvent
    public static void registerDinosaurArt(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ScaryDinosaurRenderer::reloadTypeModels);
        event.registerReloadListener((ResourceManagerReloadListener) CyanBarSprites::reload);
        event.registerReloadListener((ResourceManagerReloadListener) TeethOverlays::reload);
        event.registerReloadListener((ResourceManagerReloadListener) resources ->
                infectionIconAvailable = resources.getResource(INFECTION_ICON).isPresent());
    }

    @SubscribeEvent
    public static void registerGlintBuffers(RegisterRenderBuffersEvent event) {
        DinosaurGlint.registerBuffers(event::registerRenderBuffer);
    }

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                ScaryMonstersAddon.STAND_ENTITY.get(),
                ScaryMonstersStandRenderer::new);
        event.registerEntityRenderer(
                ScaryMonstersAddon.DINOSAUR.get(),
                ScaryDinosaurRenderer::new);
        event.<ScaryDinosaurEntity>registerEntityRenderer(ScaryMonstersAddon.FLYING_DINOSAUR.get(),
                ScaryDinosaurRenderer::new);
        event.<ScaryDinosaurEntity>registerEntityRenderer(ScaryMonstersAddon.AQUATIC_DINOSAUR.get(),
                ScaryDinosaurRenderer::new);
        event.registerEntityRenderer(
                ScaryMonstersAddon.TEMPLATE_PICKAXE.get(),
                context -> new ThrownItemRenderer<>(context, 1.0F, true));
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(
            EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(
                ScaryMonstersSuitModel.SUIT_DEFAULT,
                ScaryMonstersSuitModel::createDefaultLayer);
        event.registerLayerDefinition(
                ScaryMonstersSuitModel.SUIT_SLIM,
                ScaryMonstersSuitModel::createSlimLayer);
        event.registerLayerDefinition(
                ScaryMonstersTailModel.LAYER,
                ScaryMonstersTailModel::createLayer);
    }

    /** 1.16 order: suit (WhiteAlbumLayer), dragon retexture (DragonLayer), tail (TailLayer). */
    @SubscribeEvent
    public static void addPlayerLayers(
            EntityRenderersEvent.AddLayers event) {
        EntityModelSet models = event.getEntityModels();
        for (PlayerSkin.Model skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            boolean slim = skin == PlayerSkin.Model.SLIM;
            renderer.addLayer(new ScaryMonstersSuitLayer(
                    renderer,
                    new ScaryMonstersSuitModel<>(
                            models.bakeLayer(slim
                                    ? ScaryMonstersSuitModel.SUIT_SLIM
                                    : ScaryMonstersSuitModel.SUIT_DEFAULT),
                            slim),
                    slim));
            renderer.addLayer(new DragonPlayerLayer(renderer, slim));
            renderer.addLayer(new ScaryMonstersTailLayer(
                    renderer,
                    new ScaryMonstersTailModel(
                            models.bakeLayer(ScaryMonstersTailModel.LAYER))));
        }
    }

    @SubscribeEvent
    public static void registerOverlay(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ScaryMonstersAddon.id("forms"),
                new ScaryMonstersOverlay());
        HudLayout.register(HudSpec.builder(ScaryMonstersOverlay.CHANNEL_BAR, ScaryMonstersAddon.MOD_ID)
                .anchor(HudAnchor.above(HudRef.HOTBAR)).xpSlot(6)
                .box(frame -> ScaryMonstersOverlay.barBox(frame.width(), frame.height()))
                .visible(() -> ScaryMonstersOverlay.barShown(Minecraft.getInstance()))
                .preview((graphics, frame, box) -> ScaryMonstersOverlay.previewBar(graphics, box))
                .tags("any").build());
    }
}
