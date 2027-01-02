package rotp.addons.killerqueen.client;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.client.btd.BtdLook;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * The core's Stand renderer for Killer Queen, plus Bites the Dust's looks (DESIGN-btd.md 4.2, 4.3, 3.18): the shrink,
 * fade and move with which it enters a host, and a Killer Queen drawn with no Stand entity behind it (the guard, the
 * tiny Killer Queen). With no such look running it draws exactly as the core's does.
 */
public final class KillerQueenStandEntityRenderer extends StandEntityRenderer<
        StandEntity,
        StandEntityRenderState,
        StandEntityModel<StandEntity, StandEntityRenderState>> {
    private static final ResourceLocation STAND_ID = KillerQueenAddon.id("killer_queen");
    // the renderers are rebuilt at every resource reload; the guard and the tiny Killer Queen draw through the newest
    @Nullable
    private static volatile KillerQueenStandEntityRenderer latest;

    public KillerQueenStandEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        latest = this;
    }

    @Nullable
    public static KillerQueenStandEntityRenderer latest() {
        return latest;
    }

    @Override
    public void render(StandEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
            MultiBufferSource bufferSource, int light) {
        Vec3 offset = BtdLook.standOffset(entity, partialTicks);
        if (offset == null) {
            super.render(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
            return;
        }
        poseStack.pushPose();
        poseStack.translate(offset.x, offset.y, offset.z);
        super.render(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
        poseStack.popPose();
    }

    @Override
    public void extractRenderState(StandEntity entity, StandEntityRenderState renderState, float partialTick) {
        super.extractRenderState(entity, renderState, partialTick);
        // arms alone are drawn in first person too, without doRender
        if (entity.isArmsOnlyMode()) {
            fadeIntoHost(entity, renderState, partialTick);
        }
    }

    /**
     * Each pass by itself: right at the camera the core draws the arms apart from the body, with the opacity from before
     * its own fade, and sets the state's back after each pass.
     */
    @Override
    public void doRender(StandEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
            MultiBufferSource bufferSource, int light) {
        StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
        if (renderState != null && !entity.isArmsOnlyMode()) {
            fadeIntoHost(entity, renderState, partialTicks);
        }
        super.doRender(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
    }

    private static void fadeIntoHost(StandEntity entity, StandEntityRenderState renderState, float partialTick) {
        float alpha = BtdLook.standAlpha(entity.getId(), partialTick);
        if (alpha < 1.0F) {
            renderState.alpha *= alpha;
        }
    }

    @Override
    protected void scale(StandEntity entity, PoseStack poseStack, float partialTick) {
        super.scale(entity, poseStack, partialTick);
        float scale = BtdLook.standScale(entity.getId(), partialTick);
        if (scale < 1.0F) {
            // shrink towards the middle of the body, where the host's chest is; the pose is already flipped here
            // (LivingEntityRenderer scales by -1 before this hook), so up is negative y
            float height = entity.getBbHeight();
            poseStack.translate(0.0F, -height * 0.5F * (1.0F - scale), 0.0F);
            poseStack.scale(scale, scale, scale);
        }
    }

    /** The user's Killer Queen skin from its id ("" or unknown: the default skin). */
    @Nullable
    public static StandSkin skin(String skinId) {
        ResourceLocation id = skinId == null || skinId.isEmpty() ? null
                : skinId.indexOf(':') >= 0 ? ResourceLocation.tryParse(skinId) : KillerQueenAddon.id(skinId);
        StandSkin skin = StandSkinsLoader.getInstance().getSkinFromId(STAND_ID, Optional.ofNullable(id));
        return skin != null ? skin : StandSkinsLoader.getInstance().getDefaultSkin(STAND_ID);
    }

    /**
     * Draws Killer Queen where no Stand entity is (DESIGN 3.18), through the core's {@code renderWithRenderState}: the
     * pose stack's origin is its feet, turned to {@code bodyYaw}, the named clip at {@code clipTicks}, at
     * {@code scale} of its size about its middle, with the given light.
     */
    public void renderOutOfLevel(@Nullable StandSkin skin, String clip, float clipTicks, float headPitch,
            float headYaw, float bodyYaw, float scale, PoseStack poseStack, MultiBufferSource bufferSource,
            int light) {
        if (skin == null || scale <= 0.001F) {
            return;
        }
        RotpAnimDefinition anim = clip(skin, clip);
        poseStack.pushPose();
        try {
            // The entity pass scales by the skin inside its flipped frame; renderWithRenderState does not, and a
            // scale even in x and z commutes with its turn and flip, so both scales are applied here, before it
            if (skin.hasModelScale()) {
                float[] skinScale = skin.getModelScale();
                poseStack.scale(skinScale[0], skinScale[1], skinScale[0]);
            }
            if (scale < 1.0F) {
                poseStack.translate(0.0F, 0.9F * (1.0F - scale), 0.0F);
                poseStack.scale(scale, scale, scale);
            }
            renderWithRenderState(renderState -> {
                extractSkinMenuRenderState(renderState, skin, STAND_ID, 0.0F, 0xFFFFFFFF, MenuType.STAND_SKINS);
                // calcAnimPose hands back the core's shared pose, so it is computed last, just before the draw
                renderState.action.pose = anim != null
                        ? anim.calcAnimPose(AnimMolangVariables.set(headPitch, headYaw, 0.0F), null,
                                anim.getAnimTime(clipTicks), 1.0F)
                        : null;
            }, bodyYaw, poseStack, bufferSource, light);
        }
        finally {
            poseStack.popPose();
        }
    }

    @Nullable
    private static RotpAnimDefinition clip(StandSkin skin, String clip) {
        AnimationSet animations = skin.getAnimations();
        if (animations == null) {
            return null;
        }
        boolean idle = "idle".equals(clip);
        RotpAnimDefinition named = animations.getNamedAnim(ActionAnimIdentifier.getOrCreate(clip, idle));
        if (named != null) {
            return named;
        }
        var resolved = PreFrameEntityAnimCalc.getStandAnim(skin, ActionAnimIdentifier.getOrCreate(clip, idle),
                IDLE_ANIM);
        return resolved != null ? resolved.anim : null;
    }
}
