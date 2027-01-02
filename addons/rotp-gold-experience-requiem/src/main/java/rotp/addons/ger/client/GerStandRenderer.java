package rotp.addons.ger.client;

import rotp.core.client.entityrender.parsemodel.loader.RotpGeckoModelLoader;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.client.ControllerSoul;
import rotp.core.util.objects_java.LazyNullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.evolution.EvolutionPicture;
import rotp.addons.ger.entity.GerStandEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class GerStandRenderer extends StandEntityRenderer<
        GerStandEntity,
        StandEntityRenderState,
        StandEntityModel<GerStandEntity, StandEntityRenderState>> {
    private static final ResourceLocation DONOR_TEXTURE =
            GoldExperienceRequiemAddon.id(
                    "textures/entity/stand/ger_stand.png");

    public GerStandRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        // GER validation must not run against the core fallback model.
        this.missingSkinModel = LazyNullable.of(() -> {
            LayerDefinition defaultModel =
                    RotpGeckoModelLoader.getInstance()
                            .getModelDefinition(JojoMod.resLoc(
                                    "stand_default"));
            return defaultModel != null
                    ? super.createStandModel(defaultModel)
                    : null;
        });
    }

    @Override
    public GerStandModel createStandModel(
                    LayerDefinition definition) {
        return new GerStandModel(
                GerStandModelValidator.bakeAndValidate(definition));
    }

    @Override
    public ResourceLocation getTextureLocation(
            StandEntityRenderState renderState) {
        return texture(renderState.skin);
    }

    @Override
    public ResourceLocation getTextureLocation(
            GerStandEntity entity) {
        return texture(getStandSkin(entity));
    }

    /** Coming out of an evolution she keeps the look its picture had until the server has put it on her. */
    @Override
    public StandSkin getStandSkin(GerStandEntity entity) {
        StandSkin pictured = entity.getStandSkin().isEmpty() ? EvolutionPicture.lookOf(entity) : null;
        return pictured != null ? pictured : super.getStandSkin(entity);
    }

    /** Nor does she flash white, as a Stand does that is summoned: she has been there. */
    @Override
    protected float getWhiteOverlayProgress(GerStandEntity entity, float partialTick) {
        return EvolutionPicture.comesOutOfIt(entity) ? 0.0F : super.getWhiteOverlayProgress(entity, partialTick);
    }

    @Override
    public Vec3 getRenderOffset(
            GerStandEntity entity,
            float partialTicks) {
        return super.getRenderOffset(entity, partialTicks)
                .add(EvolutionPicture.shiftOf(entity, partialTicks))
                .add(entity.guardShift(partialTicks, ClientUtil.partialTickOfOther(entity.getUser(), partialTicks)));
    }

    /**
     * On guard for the Disabler she is opaque in her user's own view: without the fade of what stands in the way, and without
     * the transparency every Stand has by the player's settings, 25 % unless they change it.
     */
    @Override
    public void extractRenderState(
            GerStandEntity entity,
            StandEntityRenderState renderState,
            float partialTick) {
        super.extractRenderState(entity, renderState, partialTick);
        if (entity.guardTime(partialTick) >= 0.0F
                && renderState.visualContext != null
                && !renderState.visualContext.classicObstruction()
                && !ControllerSoul.isCameraEntityPlayerSoul()) {
            renderState.resetObstruction();
            if (isSeenByItsUser(entity)) {
                float opacity = renderState.visualContext.lifecycleAlpha();
                renderState.visualContext = new StandVisualContext(opacity, 1.0F, opacity,
                        renderState.visualContext.ownStand(), false, false);
                renderState.alpha = opacity;
            }
        }
    }

    /** Nor does she fade at the camera on guard, in whatever look she stands in the view. */
    @Override
    protected boolean fadesAtTheCamera(GerStandEntity entity) {
        return entity.guardTime(1.0F) < 0.0F && super.fadesAtTheCamera(entity);
    }

    private static boolean isSeenByItsUser(GerStandEntity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.options.getCameraType().isFirstPerson()
                && minecraft.getCameraEntity() != null
                && minecraft.getCameraEntity() == entity.getUser();
    }

    @Override
    public void doRender(
            GerStandEntity entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int light) {
        String diagnosticPhase = entity.tickCount >= 500
                ? "rtz"
                : entity.tickCount >= 25
                ? "idle"
                : null;
        GerStandModel.DiagnosticContext previousDiagnostic =
                diagnosticPhase != null
                        ? GerStandModel.pushDiagnostic(
                                diagnosticPhase,
                                entity.getId(),
                                entity.tickCount)
                        : null;
        try {
            super.doRender(
                    entity,
                    entityYaw,
                    partialTicks,
                    poseStack,
                    bufferSource,
                    light);
        }
        finally {
            if (diagnosticPhase != null) {
                GerStandModel.restoreDiagnostic(previousDiagnostic);
            }
        }
    }

    /**
     * Requiem's picture in this look: it does not lie where the core looks for a Stand's, so
     * {@code skin.getStandTexture} does not find it. Render thread.
     */
    public static ResourceLocation texture(StandSkin skin) {
        return skin != null
                ? skin.getTexture(DONOR_TEXTURE, DONOR_TEXTURE)
                : DONOR_TEXTURE;
    }
}
