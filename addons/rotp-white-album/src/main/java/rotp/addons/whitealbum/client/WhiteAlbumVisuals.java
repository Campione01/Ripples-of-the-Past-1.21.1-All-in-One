package rotp.addons.whitealbum.client;

import java.util.EnumSet;
import java.util.Set;

import rotp.core.api.client.render.WornPose;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.whitealbum.WhiteAlbumAddon;
import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

final class WhiteAlbumVisuals {
    static final ResourceLocation SUIT_DEFAULT =
            WhiteAlbumAddon.id(
                    "textures/entity/stand/white_album.png");
    static final ResourceLocation SUIT_SLIM =
            WhiteAlbumAddon.id(
                    "textures/entity/stand/white_album_slim.png");
    static final ResourceLocation SHIELD_DEFAULT =
            WhiteAlbumAddon.id(
                    "textures/entity/stand/ice_shield.png");

    private WhiteAlbumVisuals() {}

    /**
     * The suit. It comes and goes with the Stand, but the player's Stand transparency does not reach it: skin and clothes
     * would show through the white. What its sheet leaves see-through, the visor, stays so.
     */
    static RenderState resolve(
            LivingEntity user,
            float partialTick) {
        return ClientGlobals.canSeeStands ? resolveWorn(user, partialTick, true) : null;
    }

    /** The suit as it lies on the first-person arm; null while its user guards, when the shield is drawn there instead. */
    static RenderState resolveSuitArm(
            LivingEntity user,
            float partialTick) {
        RenderState state = resolve(user, partialTick);
        return state == null || state.controller().isStandBlocking()
                ? null
                : state;
    }

    // The physical shield and the suit share lifecycle opacity. Only the suit requires Stand vision.
    static RenderState resolveWearable(
            LivingEntity user,
            float partialTick) {
        return resolveWorn(user, partialTick, false);
    }

    private static RenderState resolveWorn(
            LivingEntity user,
            float partialTick,
            boolean opaque) {
        if (user.isInvisible() || user.isSpectator()) {
            return null;
        }
        WhiteAlbumControllerEntity controller =
                WhiteAlbumAddon.controller(user);
        if (controller == null
                || controller.clientStuff == null) {
            return null;
        }
        float lifecycleAlpha =
                controller.clientStuff.getAlpha(
                        controller, partialTick);
        StandVisualContext context =
                StandVisualContext.world(
                        controller, lifecycleAlpha);
        if (opaque) {
            context = new StandVisualContext(
                    lifecycleAlpha,
                    1.0F,
                    Mth.clamp(lifecycleAlpha, 0.0F, 1.0F),
                    context.ownStand(),
                    context.classicObstruction(),
                    context.classicOutline());
        }
        return context.effectiveAlpha() > 0.0F
                ? new RenderState(controller, context)
                : null;
    }

    /**
     * The suit covers the whole body. While it still comes or goes it covers nothing yet, and on the first-person arm the
     * shield is drawn in its place.
     */
    static Set<ClothesSlotType> coveredClothes(
            LivingEntity wearer,
            boolean firstPerson) {
        RenderState state = wearer instanceof AbstractClientPlayer
                ? resolve(wearer, 1.0F)
                : null;
        return state == null
                || state.context().lifecycleAlpha() < 1.0F
                || firstPerson && state.controller().isStandBlocking()
                        ? Set.of()
                        : EnumSet.allOf(ClothesSlotType.class);
    }

    static ResourceLocation resolveTexture(
            WhiteAlbumControllerEntity controller,
            ResourceLocation baseTexture) {
        StandSkin skin =
                StandSkinsLoader.getInstance().getSkin(controller);
        return skin != null
                ? skin.getTexture(baseTexture)
                : baseTexture;
    }

    /**
     * The wearer's pose as it is drawn this frame. The core lays its clips on the wearer's model after setupAnim,
     * so a setupAnim of the suit's own would take them off its head and limbs again.
     */
    static <T extends LivingEntity, M extends HumanoidModel<T>>
            void prepareThirdPerson(
                    PlayerModel<T> model,
                    M parent) {
        parent.copyPropertiesTo(model);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
        copyVisibility(model, parent);
    }

    static void renderModel(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            LivingEntity entity,
            WhiteAlbumControllerEntity controller,
            WhiteAlbumWearableModel<?> model,
            ResourceLocation texture,
            StandVisualContext context) {
        MultiBufferSource alphaBuffer =
                AlphaMultiBufferSource.wrap(
                        buffer,
                        context.effectiveAlpha());
        VertexConsumer vertices = alphaBuffer.getBuffer(
                ModRenderTypes.standTranslucent(
                        texture,
                        context.classicOutline()));
        model.renderToBuffer(
                poseStack,
                vertices,
                packedLight,
                LivingEntityRenderer.getOverlayCoords(
                        entity, 0.0F),
                model.donorLayer() == WhiteAlbumWearableModel.DonorLayer.SHIELD
                        ? 0x80FFFFFF : 0xFFFFFFFF);
        WhiteAlbumRenderDiagnostics.recordLayerDraw(
                entity,
                controller,
                model,
                texture,
                context);
    }

    /** The cubes that stand off the suit, in the pose and visibility {@link #prepareThirdPerson} has given them. */
    static void renderRaised(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            LivingEntity entity,
            WhiteAlbumRaisedModel<?> model,
            ResourceLocation texture,
            StandVisualContext context) {
        model.hideUnderArmor(entity);
        model.renderToBuffer(
                poseStack,
                AlphaMultiBufferSource.wrap(buffer, context.effectiveAlpha())
                        .getBuffer(ModRenderTypes.standTranslucent(texture, context.classicOutline())),
                packedLight,
                LivingEntityRenderer.getOverlayCoords(entity, 0.0F),
                0xFFFFFFFF);
    }

    /**
     * Lays the arm of {@code model} on the wearer's arm as it has just been drawn: vanilla's hand stays out of the core's
     * clips, so an arm that asked for the clip itself would stand beside it.
     */
    static void renderFirstPersonArm(
            HumanoidArm side,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int light,
            LivingEntity entity,
            LivingEntityRenderer<?, ?> entityRenderer,
            PlayerModel<?> model,
            ResourceLocation texture,
            StandVisualContext context) {
        if (!(entityRenderer.getModel() instanceof HumanoidModel<?> wearer)) {
            return;
        }
        model.setAllVisible(true);
        if (model instanceof WhiteAlbumRaisedModel<?> raised) {
            raised.hideUnderArmor(entity);
        }
        WornPose.copy(wearer, model);
        MultiBufferSource alphaBuffer =
                AlphaMultiBufferSource.wrap(
                        buffer,
                        context.effectiveAlpha());
        VertexConsumer vertices = alphaBuffer.getBuffer(
                ModRenderTypes.standTranslucent(
                        texture,
                        context.classicOutline()));
        FirstPersonModelLayer.renderArmAndOuter(
                model,
                side,
                poseStack,
                vertices,
                light,
                OverlayTexture.NO_OVERLAY,
                0xFFFFFFFF,
                true);
    }

    private static void copyVisibility(
            PlayerModel<?> model,
            HumanoidModel<?> parent) {
        model.head.visible = parent.head.visible;
        model.hat.visible = parent.hat.visible;
        model.body.visible = parent.body.visible;
        model.jacket.visible = parent.body.visible;
        model.rightArm.visible = parent.rightArm.visible;
        model.rightSleeve.visible = parent.rightArm.visible;
        model.leftArm.visible = parent.leftArm.visible;
        model.leftSleeve.visible = parent.leftArm.visible;
        model.rightLeg.visible = parent.rightLeg.visible;
        model.rightPants.visible = parent.rightLeg.visible;
        model.leftLeg.visible = parent.leftLeg.visible;
        model.leftPants.visible = parent.leftLeg.visible;
    }

    record RenderState(
            WhiteAlbumControllerEntity controller,
            StandVisualContext context) {}
}
