package rotp.addons.rokakaka;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.client.render.FirstPersonPostArmLayers;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;

/**
 * Stone, rock disease and the split iris, redrawn over the renderer's posed base model. Player overlays follow the
 * skin layout (inner and outer layer) per zone and stage, with slim arms; other models take one stone tile at their
 * worst stage, so tamed pets and mobs show the exchange too. Draws are on the same geometry, so each later draw covers
 * the earlier one where it has pixels: the iris goes first and stone on the face hides it. The render types
 * ({@link PetrificationRenderTypes}) keep the overlays over the skin under a shader pack's batching too.
 */
final class PetrificationLayers {
    private PetrificationLayers() {}

    private static final ResourceLocation[][] ZONE = new ResourceLocation[7][3];
    private static final ResourceLocation[][] SLIM_ARM = new ResourceLocation[2][3];
    private static final ResourceLocation[] DISEASE = new ResourceLocation[5];
    private static final ResourceLocation[] MOB = new ResourceLocation[3];
    private static final ResourceLocation IRIS = RokakakaAddon.id("textures/entity/split_iris.png");

    static {
        for (int zone = 0; zone < 7; zone++) {
            for (int stage = 1; stage <= 2; stage++) {
                ZONE[zone][stage] = stone(Presentation.ZONES[zone] + "_" + stage);
                if (zone < 2) SLIM_ARM[zone][stage] = stone(Presentation.ZONES[zone] + "_" + stage + "_slim");
            }
        }
        for (int stage = 1; stage <= 4; stage++) DISEASE[stage] = stone("rock_disease_" + stage);
        MOB[1] = stone("mob_1");
        MOB[2] = stone("mob_2");
    }

    private static ResourceLocation stone(String name) {
        return RokakakaAddon.id("textures/entity/stone/" + name + ".png");
    }

    static void register() {
        LivingEntityRenderLayerExtensions.register(RokakakaAddon.id("petrification_layer"), 0, PetrificationLayers::body);
        FirstPersonPostArmLayers.register(RokakakaAddon.id("first_person_stone_arm"), 0, PetrificationLayers::arm);
    }

    private static boolean slim(LivingEntity entity) {
        return entity instanceof AbstractClientPlayer player && player.getSkin().model() == PlayerSkin.Model.SLIM;
    }

    private static ResourceLocation zone(int zone, int stage, boolean slim) {
        stage = Math.min(2, stage);
        return slim && zone < 2 ? SLIM_ARM[zone][stage] : ZONE[zone][stage];
    }

    private static ResourceLocation disease(int stage) {
        return DISEASE[Math.min(4, stage)];
    }

    private static void body(LivingEntityRenderLayerContext context) {
        LivingEntity entity = context.entity();
        if (entity.isInvisible()) return;
        var state = RokakakaState.peek(entity);
        boolean crumbling = RokakakaMoments.crumbling(entity);
        boolean iris = entity instanceof Player player && RokakakaClient.showSplitIris(player);
        if (state == null && !crumbling && !iris) return;
        int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
        if (entity instanceof Player) {
            boolean slim = slim(entity);
            if (iris) draw(context, PetrificationRenderTypes.skin(IRIS), overlay);
            for (int zone = 0; zone < 7; zone++) {
                int stage = crumbling ? 2 : state == null ? 0 : state.effective(zone);
                if (stage > 0) draw(context, PetrificationRenderTypes.skin(zone(zone, stage, slim)), overlay);
            }
            if (state != null && state.diseaseStage() > 0) {
                draw(context, PetrificationRenderTypes.skin(disease(state.diseaseStage())), overlay);
            }
            return;
        }
        int severity = crumbling ? 2 : state == null ? 0 : Presentation.severity(state);
        if (severity > 0) draw(context, PetrificationRenderTypes.mob(MOB[Math.min(2, severity)]), overlay);
    }

    private static void draw(LivingEntityRenderLayerContext context, RenderType type, int overlay) {
        context.renderModel(context.getBuffer(type), context.packedLight(), overlay, 0xFFFFFFFF);
    }

    private static void arm(FirstPersonPostArmLayers.Context context) {
        var state = RokakakaState.peek(context.entity());
        if (state == null) return;
        int zone = Presentation.armZone(context.handSide());
        int stage = state.effective(zone);
        if (stage > 0) armLayer(context, zone(zone, stage, slim(context.entity())));
        if (state.diseaseStage() > 0) armLayer(context, disease(state.diseaseStage()));
    }

    private static void armLayer(FirstPersonPostArmLayers.Context context, ResourceLocation texture) {
        context.renderArm(context.buffer().getBuffer(PetrificationRenderTypes.skin(texture)),
                OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
    }
}
