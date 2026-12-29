package rotp.addons.whitealbum.client;

import java.util.List;

import rotp.core.client.rendertype.ModRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.whitealbum.WhiteAlbumAddon;
import rotp.addons.whitealbum.WhiteAlbumRaisedPart;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.EntityType;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.client.event.types.registry.RegisterPatchedRenderersEvent;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.entity.PPlayerRenderer;
import yesman.epicfight.client.renderer.patched.layer.PatchedLayer;
import yesman.epicfight.client.world.capabilites.entitypatch.player.AbstractClientPlayerPatch;
import yesman.epicfight.model.armature.HumanoidArmature;

public final class WhiteAlbumEpicFightCompat {
    private static final String SUBSCRIPTION =
            WhiteAlbumAddon.MOD_ID + ":player_layers";

    public static void register() {
        EpicFightClientEventHooks.Registry.MODIFY_PATCHED_ENTITY
                .registerEvent(
                        WhiteAlbumEpicFightCompat::addPlayerLayers,
                        SUBSCRIPTION,
                        0);
    }

    private static void addPlayerLayers(
            RegisterPatchedRenderersEvent.ModifyEntity event) {
        if (event.get(EntityType.PLAYER)
                instanceof PPlayerRenderer renderer) {
            renderer.addCustomLayer(
                    new WhiteAlbumPatchedLayer(false));
            renderer.addCustomLayer(
                    new WhiteAlbumPatchedLayer(true));
        }
    }

    private static final class WhiteAlbumPatchedLayer
            extends PatchedLayer<
                    AbstractClientPlayer,
                    AbstractClientPlayerPatch<
                            AbstractClientPlayer>,
                    PlayerModel<AbstractClientPlayer>,
                    RenderLayer<
                            AbstractClientPlayer,
                            PlayerModel<AbstractClientPlayer>>> {
        /** Height of the player model's origin, the neck, over its soles: 24 units. */
        private static final float MODEL_TOP_BLOCKS = 1.5F;

        private final boolean shield;
        // Never posed: the joints carry the cubes.
        private final WhiteAlbumRaisedModel<AbstractClientPlayer> raisedDefault = new WhiteAlbumRaisedModel<>(false);
        private final WhiteAlbumRaisedModel<AbstractClientPlayer> raisedSlim = new WhiteAlbumRaisedModel<>(true);

        private WhiteAlbumPatchedLayer(boolean shield) {
            this.shield = shield;
        }

        @Override
        public void renderLayer(
                AbstractClientPlayerPatch<
                        AbstractClientPlayer> patch,
                AbstractClientPlayer entity,
                RenderLayer<
                        AbstractClientPlayer,
                        PlayerModel<AbstractClientPlayer>>
                        vanillaLayer,
                PoseStack poseStack,
                MultiBufferSource buffer,
                int packedLight,
                OpenMatrix4f[] poses,
                float bob,
                float yRot,
                float xRot,
                float partialTick) {
            WhiteAlbumVisuals.RenderState state = shield
                    ? WhiteAlbumVisuals.resolveWearable(entity, partialTick)
                    : WhiteAlbumVisuals.resolve(entity, partialTick);
            if (state == null
                    || state.controller().isStandBlocking()
                            != shield) {
                return;
            }

            boolean slim =
                    entity.getSkin().model()
                            == PlayerSkin.Model.SLIM;
            SkinnedMesh mesh = (
                    slim ? Meshes.ALEX : Meshes.BIPED).get();
            ResourceLocation texture = shield
                    ? WhiteAlbumVisuals.SHIELD_DEFAULT
                    : slim
                            ? WhiteAlbumVisuals.SUIT_SLIM
                            : WhiteAlbumVisuals.SUIT_DEFAULT;
            texture = WhiteAlbumVisuals.resolveTexture(
                    state.controller(), texture);
            mesh.draw(
                    poseStack,
                    buffer,
                    ModRenderTypes.standTranslucent(
                            texture,
                            state.context().classicOutline()),
                    packedLight,
                    1.0F,
                    1.0F,
                    1.0F,
                    state.context().effectiveAlpha(),
                    LivingEntityRenderer.getOverlayCoords(
                            entity, 0.0F),
                    patch.getArmature(),
                    poses);
            if (!shield && patch.getArmature() instanceof HumanoidArmature body) {
                VertexConsumer vertices = buffer.getBuffer(ModRenderTypes.standTranslucent(
                        texture, state.context().classicOutline()));
                int color = FastColor.ARGB32.color(FastColor.as8BitChannel(state.context().effectiveAlpha()), 0xFFFFFF);
                renderRaised(slim ? raisedSlim : raisedDefault, entity, body, poses, poseStack, vertices, packedLight,
                        LivingEntityRenderer.getOverlayCoords(entity, 0.0F), color);
            }
        }

        private static void renderRaised(WhiteAlbumRaisedModel<AbstractClientPlayer> model, AbstractClientPlayer wearer,
                HumanoidArmature body, OpenMatrix4f[] poses, PoseStack poseStack, VertexConsumer vertices,
                int light, int overlay, int color) {
            for (WhiteAlbumRaisedPart part : WhiteAlbumRaisedPart.values()) {
                if (!part.shownOn(wearer)) {
                    continue;
                }
                List<Joint> joints = switch (part) {
                    case EARS -> List.of(body.head);
                    case NAPE -> List.of(body.chest);
                    case SHOULDERS -> List.of(body.armR, body.armL);
                    case ELBOWS -> List.of(body.handR, body.handL);
                    case KNEES, BLADES -> List.of(body.legR, body.legL);
                };
                List<ModelPart> cubes = model.parts(part);
                for (int side = 0; side < joints.size(); side++) {
                    Joint joint = joints.get(side);
                    poseStack.pushPose();
                    // As SkinnedMesh moves the vertices bound to one joint; its rest space is the player's own, feet at 0, y up.
                    MathUtils.mulStack(poseStack, new OpenMatrix4f(poses[joint.getId()]).mulBack(joint.getToOrigin()));
                    poseStack.translate(0.0F, MODEL_TOP_BLOCKS, 0.0F);
                    poseStack.scale(-1.0F, -1.0F, 1.0F);
                    cubes.get(side).render(poseStack, vertices, light, overlay, color);
                    poseStack.popPose();
                }
            }
        }
    }

    private WhiteAlbumEpicFightCompat() {}
}
