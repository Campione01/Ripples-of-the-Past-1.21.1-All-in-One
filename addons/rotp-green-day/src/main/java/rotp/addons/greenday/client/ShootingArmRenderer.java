package rotp.addons.greenday.client;

import java.util.List;

import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.client.ClientGlobals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import rotp.addons.greenday.entity.ShootingArmEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class ShootingArmRenderer
        extends EntityRenderer<ShootingArmEntity> {
    private final ShootingArmModel model;

    public ShootingArmRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        model = new ShootingArmModel(
                createLayer().bakeRoot());
        shadowRadius = 0.15F;
    }

    @Override
    public ResourceLocation getTextureLocation(
            ShootingArmEntity entity) {
        LivingEntity owner = entity.getOwner();
        if (owner instanceof AbstractClientPlayer player) {
            return ClothesLookPolicies.shownSkin(player).texture();
        }
        if (owner != null) {
            return rendererTexture(owner);
        }
        return DefaultPlayerSkin.get(entity.getUUID())
                .texture();
    }

    @Override
    public void render(
            ShootingArmEntity entity,
            float yRotation,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        if (!ClientGlobals.canSeeStands) {
            return;
        }
        LivingEntity owner = entity.getOwner();
        boolean slim = owner instanceof AbstractClientPlayer player
                && ClothesLookPolicies.shownSkin(player).model()
                        == PlayerSkin.Model.SLIM;
        BodyPartLayers.Part part = entity.isRight()
                ? BodyPartLayers.Part.RIGHT_ARM
                : BodyPartLayers.Part.LEFT_ARM;
        model.select(
                entity.isRight(),
                slim,
                owner == null || BodyPartLayers.showsOuterLayer(
                        owner, part));

        poseStack.pushPose();
        pointHandAlongFlight(
                poseStack,
                yRotation,
                Mth.lerp(
                        partialTick,
                        entity.xRotO,
                        entity.getXRot()));
        VertexConsumer vertices = buffer.getBuffer(
                RenderType.entityCutoutNoCull(
                        getTextureLocation(entity)));
        model.render(
                poseStack,
                vertices,
                packedLight,
                OverlayTexture.NO_OVERLAY);
        if (owner != null) {
            enterPlayerArm(poseStack, entity.isRight(), slim);
            BodyPartLayers.render(
                    owner,
                    part,
                    poseStack,
                    buffer,
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    0xFFFFFFFF,
                    partialTick);
        }
        poseStack.popPose();
        super.render(
                entity,
                yRotation,
                partialTick,
                poseStack,
                buffer,
                packedLight);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResourceLocation rendererTexture(Entity entity) {
        EntityRenderer renderer =
                entityRenderDispatcher.getRenderer(entity);
        return renderer.getTextureLocation(entity);
    }

    /**
     * As 1.16 turned it (SimpleEntityRenderer, ShootingHandModel): the flip already mirrors the turn about y, so the
     * entity's yaw goes in with its own sign.
     */
    private static void pointHandAlongFlight(
            PoseStack poseStack, float yawDegrees, float pitchDegrees) {
        poseStack.scale(1.0F, -1.0F, -1.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDegrees));
        poseStack.mulPose(Axis.XP.rotationDegrees(
                pitchDegrees - 90.0F));
    }

    /** From this arm, which turns near its hand as in 1.16, to the player model's, which hangs from the shoulder. */
    private static void enterPlayerArm(
            PoseStack poseStack, boolean right, boolean slim) {
        float inwards = slim ? 0.5F : 1.0F;
        poseStack.translate(
                (right ? inwards : -inwards) / 16.0F,
                -8.0F / 16.0F,
                0.0F);
    }

    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // A 64x64 skin draws the left arm from a corner of its own, as the player model does; only the old 64x32
        // skins mirrored the right arm there.
        addArm(root, "right_arm", 40, 16, 4.0F);
        addArm(root, "left_arm", 32, 48, 4.0F);
        addArm(
                root,
                "right_arm_slim",
                40,
                16,
                3.0F);
        addArm(
                root,
                "left_arm_slim",
                32,
                48,
                3.0F);
        addOuterArm(
                root,
                "right_sleeve",
                40,
                32,
                4.0F);
        addOuterArm(
                root,
                "left_sleeve",
                48,
                48,
                4.0F);
        addOuterArm(
                root,
                "right_sleeve_slim",
                40,
                32,
                3.0F);
        addOuterArm(
                root,
                "left_sleeve_slim",
                48,
                48,
                3.0F);
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static void addArm(
            PartDefinition root,
            String name,
            int textureU,
            int textureV,
            float width) {
        root.addOrReplaceChild(
                name,
                box(
                        textureU,
                        textureV,
                        width,
                        0.0F),
                PartPose.ZERO);
    }

    private static void addOuterArm(
            PartDefinition root,
            String name,
            int textureU,
            int textureV,
            float width) {
        root.addOrReplaceChild(
                name,
                box(
                        textureU,
                        textureV,
                        width,
                        0.25F),
                PartPose.ZERO);
    }

    private static CubeListBuilder box(
            int textureU,
            int textureV,
            float width,
            float deformation) {
        return CubeListBuilder.create()
                .texOffs(textureU, textureV)
                .addBox(
                        -width * 0.5F,
                        -10.0F,
                        -2.0F,
                        width,
                        12.0F,
                        4.0F,
                        new CubeDeformation(deformation));
    }

    private static final class ShootingArmModel {
        private final ModelPart root;
        private final ModelPart rightArm;
        private final ModelPart leftArm;
        private final ModelPart rightArmSlim;
        private final ModelPart leftArmSlim;
        private final ModelPart rightSleeve;
        private final ModelPart leftSleeve;
        private final ModelPart rightSleeveSlim;
        private final ModelPart leftSleeveSlim;
        private final List<ModelPart> allParts;

        private ShootingArmModel(ModelPart root) {
            this.root = root;
            rightArm = root.getChild("right_arm");
            leftArm = root.getChild("left_arm");
            rightArmSlim =
                    root.getChild("right_arm_slim");
            leftArmSlim = root.getChild("left_arm_slim");
            rightSleeve = root.getChild("right_sleeve");
            leftSleeve = root.getChild("left_sleeve");
            rightSleeveSlim =
                    root.getChild("right_sleeve_slim");
            leftSleeveSlim =
                    root.getChild("left_sleeve_slim");
            allParts = List.of(
                    rightArm,
                    leftArm,
                    rightArmSlim,
                    leftArmSlim,
                    rightSleeve,
                    leftSleeve,
                    rightSleeveSlim,
                    leftSleeveSlim);
        }

        private void select(
                boolean right, boolean slim, boolean sleeve) {
            allParts.forEach(part -> part.visible = false);
            if (right && slim) {
                rightArmSlim.visible = true;
                rightSleeveSlim.visible = sleeve;
            }
            else if (right) {
                rightArm.visible = true;
                rightSleeve.visible = sleeve;
            }
            else if (slim) {
                leftArmSlim.visible = true;
                leftSleeveSlim.visible = sleeve;
            }
            else {
                leftArm.visible = true;
                leftSleeve.visible = sleeve;
            }
        }

        private void render(
                PoseStack poseStack,
                VertexConsumer vertices,
                int packedLight,
                int packedOverlay) {
            root.render(
                    poseStack,
                    vertices,
                    packedLight,
                    packedOverlay);
        }
    }
}
