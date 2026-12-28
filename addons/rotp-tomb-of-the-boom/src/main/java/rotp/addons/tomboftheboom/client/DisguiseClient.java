package rotp.addons.tomboftheboom.client;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ResolvableProfile;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tomboftheboom.Disguise;
import rotp.addons.tomboftheboom.DisguiseSelectionPayload;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.client.render.ClothesLook;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.api.client.render.PlayerBaseModelVisibilityPolicies;
import rotp.core.api.client.render.ScopedPlayerModelVisibility.Part;
import rotp.core.api.client.render.WornPose;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.compat.v1_21_4.renderstate.ExtractRSExtensionManually;

@EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID, value = Dist.CLIENT)
public final class DisguiseClient {
    // The client caches a player's display name when first asked; a face that starts or ends later must reset it.
    private static final Map<Player, Optional<String>> SHOWN = new WeakHashMap<>();

    private DisguiseClient() {}

    @SubscribeEvent
    public static void faceChange(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide()) return;
        Optional<String> face = Disguise.profile(player).flatMap(ResolvableProfile::name);
        Optional<String> before = SHOWN.put(player, face);
        if (before != null && !before.equals(face)) player.refreshDisplayName();
    }

    /** Choose a player for the next skill activation, or choose yourself to drop the disguise. */
    public static void selectPlayer(UUID playerId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null) return;
        PacketDistributor.sendToServer(new DisguiseSelectionPayload(playerId));
    }

    public static void selectNickname(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null) return;
        PacketDistributor.sendToServer(new rotp.addons.tomboftheboom.DisguiseNamePayload(name));
    }

    @SubscribeEvent
    public static void name(RenderNameTagEvent event) {
        if (event.getEntity() instanceof AbstractClientPlayer player && Disguise.active(player)) {
            Disguise.profile(player).flatMap(ResolvableProfile::name)
                    .ifPresent(name -> event.setContent(Component.literal(name)));
        }
    }

    @Nullable
    private static PlayerSkin skin(AbstractClientPlayer player) {
        if (player.isSpectator() || player.isInvisible()) return null;
        ResolvableProfile face = Disguise.profile(player).orElse(null);
        if (face == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != player.level() || mc.gameMode == null || mc.player == null || mc.getConnection() == null) {
            return null;
        }
        var info = mc.getConnection().getPlayerInfo(face.gameProfile().getId());
        return info != null ? info.getSkin() : mc.getSkinManager().getInsecureSkin(face.gameProfile());
    }

    /** The borrowed face wears its owner's clothes, as this client sees him wear them, and never the user's own. */
    @Nullable
    private static ClothesLook clothes(LivingEntity wearer) {
        if (!(wearer instanceof AbstractClientPlayer player)) return null;
        PlayerSkin skin = skin(player);
        if (skin == null) return null;
        return ClothesLook.ofPlayer(Disguise.profile(player).orElseThrow().gameProfile().getId(),
                skin.model() == PlayerSkin.Model.SLIM);
    }

    @EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layers {
        private static final Set<Part> BODY = Set.copyOf(EnumSet.allOf(Part.class));
        private static PlayerModel<AbstractClientPlayer> wide;
        private static PlayerModel<AbstractClientPlayer> slim;

        private Layers() {}

        @SubscribeEvent
        public static void register(EntityRenderersEvent.RegisterRenderers event) {
            PlayerBaseModelVisibilityPolicies.register(TombOfTheBoomAddon.id("disguise"),
                    query -> skin(query.player()) != null ? BODY : Set.of());
            ClothesLookPolicies.register(TombOfTheBoomAddon.id("disguise"), (wearer, firstPerson) -> clothes(wearer));
        }

        @SubscribeEvent
        public static void add(EntityRenderersEvent.AddLayers event) {
            EntityModelSet models = event.getEntityModels();
            wide = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
            for (PlayerSkin.Model shape : event.getSkins()) {
                PlayerRenderer renderer = event.getSkin(shape);
                if (renderer != null) renderer.addLayer(new SkinLayer(renderer));
            }
        }

        private static PlayerModel<AbstractClientPlayer> model(PlayerSkin skin) {
            return skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        }
    }

    @SubscribeEvent
    public static void arm(RenderArmEvent event) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = event.getPlayer();
        if (mc.player != player || mc.getCameraEntity() != player || !mc.options.getCameraType().isFirstPerson()) return;
        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(true);
        if (drawArm(player, event.getArm(), event.getPoseStack(), event.getMultiBufferSource(),
                event.getPackedLight(), partialTick)) {
            event.setCanceled(true);
            if (mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
                // The sleeve and the other layers take the pose of the player's own model, which vanilla's hand would have set.
                PlayerModel<AbstractClientPlayer> own = renderer.getModel();
                FirstPersonModelLayer.setupForFirstPersonRender(own, player, partialTick);
                ModelPart arm = FirstPersonModelLayer.getArm(own, event.getArm());
                arm.visible = true;
                if (!FirstPersonModelLayer.isRipplesAnimPlaying(own)) arm.xRot = 0;
                FirstPersonRender.renderLayers(renderer, player, event.getPoseStack(), event.getMultiBufferSource(),
                        event.getPackedLight(), event.getArm(), partialTick);
            }
        }
    }

    private static boolean drawArm(AbstractClientPlayer player, HumanoidArm side, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick) {
        PlayerSkin skin = skin(player);
        if (skin == null) return false;
        PlayerModel<AbstractClientPlayer> model = Layers.model(skin);
        FirstPersonModelLayer.setupForFirstPersonRender(model, player, partialTick);
        model.setAllVisible(true);
        ExtractRSExtensionManually.extractClothes(player, true);
        ClothesLookPolicies.hideCoveredOuterLayer(model);
        FirstPersonModelLayer.renderArmAndOuter(model, side, pose,
                buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light,
                LivingEntityRenderer.getOverlayCoords(player, 0), 0xFFFFFFFF,
                FirstPersonModelLayer.isRipplesAnimPlaying(model));
        return true;
    }

    private static final class SkinLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        SkinLayer(PlayerRenderer renderer) {
            super(renderer);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                float swing, float amount, float partialTick, float age, float yaw, float pitch) {
            PlayerSkin skin = skin(player);
            if (skin == null) return;
            PlayerModel<AbstractClientPlayer> model = Layers.model(skin);
            WornPose.copyToBody(player, getParentModel(), model);
            model.setAllVisible(true);
            ClothesLookPolicies.hideCoveredOuterLayer(model);
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())),
                    light, LivingEntityRenderer.getOverlayCoords(player, 0));
        }

    }
}
