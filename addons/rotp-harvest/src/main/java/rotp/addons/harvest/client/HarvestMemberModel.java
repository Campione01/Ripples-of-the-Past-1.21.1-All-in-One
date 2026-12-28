package rotp.addons.harvest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.harvest.HarvestAddon;
import rotp.addons.harvest.entity.HarvestMemberEntity;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

public final class HarvestMemberModel
        extends EntityModel<HarvestMemberEntity>
        implements ArmedModel {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(
                    ResourceLocation.fromNamespaceAndPath(
                            HarvestAddon.MOD_ID, "harvest_member"),
                    "main");

    private final ModelPart defaultBody;
    private final ModelPart rabbit;
    private final ModelPart sukunaBody;
    private final ModelPart defaultRightArm;
    private final ModelPart defaultRightArmUpper;
    private final ModelPart defaultLeftArm;
    private final ModelPart defaultLeftArmUpper;
    private final ModelPart defaultRightLeg;
    private final ModelPart defaultLeftLeg;
    private final ModelPart tail;
    private final ModelPart rabbitUpper;
    private final ModelPart rabbitRightArm;
    private final ModelPart rabbitLeftArm;
    private final ModelPart rabbitRightLeg;
    private final ModelPart rabbitLeftLeg;
    private final ModelPart sukunaRightArm;
    private final ModelPart sukunaRightArmUpper;
    private final ModelPart sukunaLeftArm;
    private final ModelPart sukunaLeftArmUpper;
    private final ModelPart sukunaRightLeg;
    private final ModelPart sukunaLeftLeg;
    private boolean rabbitActive;
    private boolean sukunaActive;

    public HarvestMemberModel(ModelPart root) {
        defaultBody = root.getChild("default_body");
        rabbit = root.getChild("rabbit");
        sukunaBody = root.getChild("sukuna_body");
        defaultRightArm = defaultBody.getChild("right_arm");
        defaultRightArmUpper =
                defaultBody.getChild("right_arm_upper");
        defaultLeftArm = defaultBody.getChild("left_arm");
        defaultLeftArmUpper =
                defaultBody.getChild("left_arm_upper");
        defaultRightLeg = defaultBody.getChild("right_leg");
        defaultLeftLeg = defaultBody.getChild("left_leg");
        tail = defaultBody.getChild("tail");
        rabbitUpper = rabbit.getChild("upper");
        rabbitRightArm = rabbitUpper.getChild("right_arm");
        rabbitLeftArm = rabbitUpper.getChild("left_arm");
        rabbitRightLeg = rabbit.getChild("right_leg");
        rabbitLeftLeg = rabbit.getChild("left_leg");
        sukunaRightArm = sukunaBody.getChild("right_arm");
        sukunaRightArmUpper =
                sukunaBody.getChild("right_arm_upper");
        sukunaLeftArm = sukunaBody.getChild("left_arm");
        sukunaLeftArmUpper =
                sukunaBody.getChild("left_arm_upper");
        sukunaRightLeg = sukunaBody.getChild("right_leg");
        sukunaLeftLeg = sukunaBody.getChild("left_leg");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        addDefaultBody(root);
        addRabbit(root);
        addSukunaBody(root);
        // Donor cubes keep their 1.16 UVs in 128x128 texel units: the 256x256
        // atlases double every donor island, so the normalised UVs land on
        // the doubled islands.
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static void addDefaultBody(PartDefinition root) {
        CubeListBuilder torso = CubeListBuilder.create()
                .texOffs(0, 0)
                .addBox(-9.0F, -1.0F, -6.0F, 18, 11, 12)
                .texOffs(0, 44)
                .addBox(-7.0F, 10.0F, -5.0F, 14, 6, 10)
                .texOffs(50, 38)
                .addBox(-9.0F, -3.0F, -6.0F, 8, 2, 1)
                .texOffs(68, 38)
                .addBox(3.0F, -5.0F, -6.0F, 6, 2, 1)
                .texOffs(74, 18)
                .addBox(5.0F, -7.0F, -6.0F, 4, 2, 1)
                .texOffs(68, 41)
                .addBox(-9.0F, -7.0F, -6.0F, 4, 2, 1)
                .texOffs(60, 18)
                .addBox(-9.0F, -5.0F, -6.0F, 6, 2, 1)
                .texOffs(50, 41)
                .addBox(1.0F, -3.0F, -6.0F, 8, 2, 1)
                .texOffs(60, 0)
                .addBox(-9.0F, -8.0F, -5.0F, 1, 7, 11)
                .texOffs(0, 70)
                .addBox(8.0F, -8.0F, -5.0F, 1, 7, 11)
                .texOffs(47, 43)
                .addBox(-8.0F, -3.0F, -4.0F, 16, 2, 10)
                .texOffs(67, 110)
                .addBox(-7.0F, -6.0F, -4.0F, 14, 3, 10)
                .texOffs(77, 86)
                .addBox(-5.0F, -8.0F, -4.0F, 10, 2, 10)
                .texOffs(37, 28)
                .addBox(-1.0F, 1.5F, -11.0F, 2, 2, 5);
        PartDefinition body = root.addOrReplaceChild(
                "default_body", torso, PartPose.ZERO);
        body.addOrReplaceChild(
                "right_arm",
                limb(24, 77, 19, 116, -3.0F),
                PartPose.offset(-10.0F, 9.0F, 0.0F));
        body.addOrReplaceChild(
                "right_arm_upper",
                limb(40, 86, 19, 102, -3.0F),
                PartPose.offset(-10.0F, -1.0F, 0.0F));
        body.addOrReplaceChild(
                "left_arm",
                limb(84, 0, 38, 102, -1.0F),
                PartPose.offset(10.0F, 9.0F, 0.0F));
        body.addOrReplaceChild(
                "left_arm_upper",
                limb(56, 86, 38, 116, -1.0F),
                PartPose.offset(10.0F, -1.0F, 0.0F));
        body.addOrReplaceChild(
                "right_leg",
                CubeListBuilder.create()
                        .texOffs(54, 70)
                        .addBox(-2.0F, 0.0F, -2.0F, 4, 12, 4)
                        .texOffs(0, 112)
                        .addBox(
                                -2.05F,
                                0.0F,
                                -2.0F,
                                4,
                                12,
                                4,
                                new CubeDeformation(0.25F)),
                PartPose.offset(-6.9F, 12.0F, 0.0F));
        body.addOrReplaceChild(
                "left_leg",
                CubeListBuilder.create()
                        .texOffs(70, 70)
                        .addBox(-2.0F, 0.0F, -2.0F, 4, 12, 4)
                        .texOffs(0, 92)
                        .addBox(
                                -2.0F,
                                0.0F,
                                -2.0F,
                                4,
                                12,
                                4,
                                new CubeDeformation(0.25F)),
                PartPose.offset(6.9F, 12.0F, 0.0F));
        body.addOrReplaceChild(
                "tail",
                CubeListBuilder.create()
                        .texOffs(84, 12)
                        .addBox(-3.0F, -2.0F, 14.0F, 6, 4, 3)
                        .texOffs(48, 55)
                        .addBox(-4.0F, 2.0F, -1.0F, 8, 2, 13)
                        .texOffs(0, 23)
                        .addBox(-5.0F, -4.0F, -1.0F, 10, 6, 15)
                        .texOffs(50, 23)
                        .addBox(-4.0F, -6.0F, -1.0F, 8, 2, 13),
                PartPose.offset(0.0F, 14.0F, 6.0F));
    }

    private static CubeListBuilder limb(
            int u, int v, int outerU, int outerV, float x) {
        return CubeListBuilder.create()
                .texOffs(u, v)
                .addBox(x, -2.0F, -2.0F, 4, 8, 4)
                .texOffs(outerU, outerV)
                .addBox(
                        x,
                        -2.0F,
                        -2.0F,
                        4,
                        8,
                        4,
                        new CubeDeformation(0.25F));
    }

    private static void addRabbit(PartDefinition root) {
        PartDefinition rabbit = root.addOrReplaceChild(
                "rabbit",
                CubeListBuilder.create(),
                PartPose.offset(0.0F, 24.0F, 0.0F));
        PartDefinition head = rabbit.addOrReplaceChild(
                "head",
                CubeListBuilder.create()
                        .texOffs(48, 34)
                        .addBox(-4.0F, 5.0F, -4.0F, 8, 2, 8)
                        .texOffs(46, 47)
                        .addBox(-4.5F, -3.0F, -4.5F, 9, 8, 9)
                        .texOffs(46, 47)
                        .addBox(-5.0F, 0.0F, -6.0F, 2, 2, 2)
                        .texOffs(74, 47)
                        .mirror()
                        .addBox(3.0F, 0.0F, -6.0F, 2, 2, 2),
                PartPose.offset(0.0F, -21.0F, 0.0F));
        head.addOrReplaceChild(
                "left_ear",
                CubeListBuilder.create()
                        .texOffs(73, 27)
                        .addBox(-2.75F, -8.75F, -0.5F, 4, 7, 1)
                        .texOffs(74, 24)
                        .addBox(-2.25F, -9.75F, -0.5F, 3, 1, 1)
                        .texOffs(46, 37)
                        .addBox(-2.25F, -1.75F, -0.5F, 3, 2, 1),
                PartPose.offsetAndRotation(
                        -3.0F, -3.25F, 0.0F, 0.0F, 0.0F, -0.2182F));
        head.addOrReplaceChild(
                "right_ear",
                CubeListBuilder.create()
                        .texOffs(74, 37)
                        .mirror()
                        .addBox(-0.75F, -1.75F, -0.5F, 3, 2, 1)
                        .texOffs(45, 27)
                        .addBox(-1.25F, -8.75F, -0.5F, 4, 7, 1)
                        .texOffs(46, 24)
                        .addBox(-0.75F, -9.75F, -0.5F, 3, 1, 1),
                PartPose.offsetAndRotation(
                        3.0F, -3.25F, 0.0F, 0.0F, 0.0F, 0.2182F));
        rabbit.addOrReplaceChild(
                "body",
                CubeListBuilder.create(),
                PartPose.offset(0.0F, -15.0F, 0.0F));
        PartDefinition upper = rabbit.addOrReplaceChild(
                "upper",
                CubeListBuilder.create()
                        .texOffs(52, 68)
                        .addBox(-4.0F, -11.0F, -2.0F, 8, 2, 4)
                        .texOffs(50, 77)
                        .addBox(-4.5F, -9.0F, -3.0F, 9, 7, 5),
                PartPose.offset(0.0F, -3.0F, 0.0F));
        upper.addOrReplaceChild(
                "left_arm",
                CubeListBuilder.create()
                        .texOffs(78, 68)
                        .addBox(-2.0F, -0.5F, -1.0F, 3, 8, 3),
                PartPose.offset(6.0F, -10.0F, 0.0F));
        upper.addOrReplaceChild(
                "right_arm",
                CubeListBuilder.create()
                        .texOffs(38, 68)
                        .addBox(-1.0F, -0.5F, -1.0F, 3, 8, 3),
                PartPose.offset(-6.0F, -10.0F, 0.0F));
        rabbit.addOrReplaceChild(
                "left_leg",
                CubeListBuilder.create()
                        .texOffs(65, 91)
                        .addBox(-1.65F, -2.0F, -2.0F, 4, 5, 4),
                PartPose.offset(1.9F, -3.0F, 0.0F));
        rabbit.addOrReplaceChild(
                "right_leg",
                CubeListBuilder.create()
                        .texOffs(47, 91)
                        .addBox(-2.35F, -2.0F, -2.0F, 4, 5, 4),
                PartPose.offset(-1.9F, -3.0F, 0.0F));
    }

    private static void addSukunaBody(PartDefinition root) {
        PartDefinition body = root.addOrReplaceChild(
                "sukuna_body",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-9.0F, -8.0F, -6.0F, 18, 18, 12)
                        .texOffs(0, 30)
                        .addBox(
                                -9.0F,
                                -8.0F,
                                -6.0F,
                                18,
                                18,
                                12,
                                new CubeDeformation(0.25F))
                        .texOffs(0, 60)
                        .addBox(-8.0F, 10.0F, -5.0F, 16, 6, 10),
                PartPose.ZERO);
        body.addOrReplaceChild(
                "right_arm",
                skinLimb(52, 64, -3.0F, 68, 64),
                PartPose.offset(-10.0F, 9.0F, 0.0F));
        body.addOrReplaceChild(
                "right_arm_upper",
                skinLimb(0, 76, -3.0F, 76, 0),
                PartPose.offset(-10.0F, -1.0F, 0.0F));
        body.addOrReplaceChild(
                "left_arm",
                skinLimb(76, 12, -1.0F, 16, 76),
                PartPose.offset(10.0F, 9.0F, 0.0F));
        body.addOrReplaceChild(
                "left_arm_upper",
                skinLimb(76, 24, -1.0F, 32, 76),
                PartPose.offset(10.0F, -1.0F, 0.0F));
        body.addOrReplaceChild(
                "right_leg",
                skinLeg(60, 0, 60, 48, -2.05F),
                PartPose.offset(-6.9F, 12.0F, 0.0F));
        body.addOrReplaceChild(
                "left_leg",
                skinLeg(60, 16, 60, 32, -2.0F),
                PartPose.offset(6.9F, 12.0F, 0.0F));
    }

    private static CubeListBuilder skinLimb(
            int u, int v, float x, int outerU, int outerV) {
        return CubeListBuilder.create()
                .texOffs(u, v)
                .addBox(x, -2.0F, -2.0F, 4, 8, 4)
                .texOffs(outerU, outerV)
                .addBox(
                        x,
                        -2.0F,
                        -2.0F,
                        4,
                        8,
                        4,
                        new CubeDeformation(0.25F));
    }

    private static CubeListBuilder skinLeg(
            int u, int v, int outerU, int outerV, float outerX) {
        return CubeListBuilder.create()
                .texOffs(u, v)
                .addBox(-2.0F, 0.0F, -2.0F, 4, 12, 4)
                .texOffs(outerU, outerV)
                .addBox(
                        outerX,
                        0.0F,
                        -2.0F,
                        4,
                        12,
                        4,
                        new CubeDeformation(0.25F));
    }

    @Override
    public void setupAnim(
            HarvestMemberEntity entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        String skin = entity.getStandSkin()
                .map(id -> id.getPath())
                .orElse("");
        boolean rabbitSkin = "rabbit".equals(skin);
        boolean sukunaSkin = skin.equals("ryomen_sukuna")
                || skin.equals("sukuna_itadori")
                || skin.equals("sukuna_megumi");
        rabbitActive = rabbitSkin;
        sukunaActive = sukunaSkin;
        rabbit.visible = rabbitSkin;
        sukunaBody.visible = sukunaSkin;
        defaultBody.visible = !rabbitSkin && !sukunaSkin;

        float rightLeg = Mth.cos(limbSwing)
                * 1.4F * limbSwingAmount;
        float leftLeg = Mth.cos(limbSwing + Mth.PI)
                * 1.4F * limbSwingAmount;
        float rightArm = Mth.cos(limbSwing + Mth.PI)
                * 1.4F * limbSwingAmount;
        float leftArm = Mth.cos(limbSwing)
                * 1.4F * limbSwingAmount;
        defaultRightLeg.xRot = sukunaRightLeg.xRot =
                rabbitRightLeg.xRot = rightLeg;
        defaultLeftLeg.xRot = sukunaLeftLeg.xRot =
                rabbitLeftLeg.xRot = leftLeg;
        defaultRightArm.xRot = defaultRightArmUpper.xRot =
                sukunaRightArm.xRot = sukunaRightArmUpper.xRot =
                        rabbitRightArm.xRot = rightArm;
        defaultLeftArm.xRot = defaultLeftArmUpper.xRot =
                sukunaLeftArm.xRot = sukunaLeftArmUpper.xRot =
                        rabbitLeftArm.xRot = leftArm;
        tail.yRot = Mth.sin(ageInTicks * 0.1F) * 0.1F;

        if (entity.attackTicks() > 0) {
            defaultRightArmUpper.xRot =
                    sukunaRightArmUpper.xRot =
                            rabbitRightArm.xRot = -1.35F;
        }
    }

    @Override
    public void translateToHand(
            HumanoidArm side, PoseStack poseStack) {
        if (rabbitActive) {
            rabbit.translateAndRotate(poseStack);
            rabbitUpper.translateAndRotate(poseStack);
            ModelPart arm = side == HumanoidArm.LEFT
                    ? rabbitLeftArm
                    : rabbitRightArm;
            arm.translateAndRotate(poseStack);
            return;
        }
        ModelPart body = sukunaActive
                ? sukunaBody
                : defaultBody;
        ModelPart arm = side == HumanoidArm.LEFT
                ? (sukunaActive
                        ? sukunaLeftArmUpper
                        : defaultLeftArmUpper)
                : (sukunaActive
                        ? sukunaRightArmUpper
                        : defaultRightArmUpper);
        body.translateAndRotate(poseStack);
        arm.translateAndRotate(poseStack);
    }

    @Override
    public void renderToBuffer(
            PoseStack poseStack,
            VertexConsumer buffer,
            int packedLight,
            int packedOverlay,
            int color) {
        defaultBody.render(
                poseStack,
                buffer,
                packedLight,
                packedOverlay,
                color);
        rabbit.render(
                poseStack,
                buffer,
                packedLight,
                packedOverlay,
                color);
        sukunaBody.render(
                poseStack,
                buffer,
                packedLight,
                packedOverlay,
                color);
    }
}
