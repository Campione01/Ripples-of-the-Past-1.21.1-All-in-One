package rotp.addons.sbrextras.client.wardrobe;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.sbrextras.wardrobe.SpinHolsterBridge;
import rotp.addons.sbrextras.wardrobe.SpinHolsterBridge.Ball;
import rotp.addons.sbrextras.wardrobe.SpinHolsterBridge.Balls;
import rotp.addons.sbrextras.wardrobe.SpinHolsterBridge.Kind;
import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesModel;

public final class HolsterRenderer {
    private static final ResourceLocation WRECKING = ResourceLocation.parse("rotp_spin:textures/item/wrecking_ball.png");
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("textures/block/stone.png");
    private static final ModelPart STONE_MODEL = ballModel(false);
    private static final ModelPart BRONZE = ballModel(true);

    // Only stone and wrecking balls need local geometry. Sample the bronze sprite's opaque centre.
    private static ModelPart ballModel(boolean bronze) {
        MeshDefinition mesh = new MeshDefinition();
        CubeListBuilder boxes = CubeListBuilder.create()
                .texOffs(bronze ? 20 : 0, bronze ? 26 : 0).addBox(-3, -3, -3, 6, 6, 6)
                .texOffs(bronze ? 20 : 24, bronze ? 26 : 0).addBox(-2, -2, -4, 4, 4, 8)
                .texOffs(bronze ? 24 : 0, bronze ? 26 : 12).addBox(-2, -4, -2, 4, 8, 4)
                .texOffs(bronze ? 20 : 16, bronze ? 26 : 12).addBox(-4, -2, -2, 8, 4, 4);
        mesh.getRoot().addOrReplaceChild("ball", boxes, PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, bronze ? 64 : 32).bakeRoot().getChild("ball");
    }

    private HolsterRenderer() {}

    public static void draw(Balls balls, HumanoidClothesModel model, ModelPart shirt, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        try {
            if (((IHumanoidAnimModel) model).jojo_rippes$isPlayingAnimation()) {
                // This is the same main-body and torso frame used by renderWithBends.
                PlayerModelBends.repositionCloak(model, (IPlayerBendModel) model, pose);
            }
            model.body.translateAndRotate(pose);
            shirt.translateAndRotate(pose);
            followWaist((IPlayerBendModel) model, pose);
            pocket(balls.right(), shirt, "holster_ball_right", pose, buffers, light, overlay);
            pocket(balls.left(), shirt, "holster_ball_left", pose, buffers, light, overlay);
        } finally {
            pose.popPose();
        }
    }

    // The cups hang below the waist, so the balls take the frame of the trunk's lower half (PlayerModelBends inverts this bend).
    private static void followWaist(IPlayerBendModel model, PoseStack pose) {
        ModelPart waist = model.jojo_ripples$animTorsoBend();
        if (waist.xRot == 0 && waist.yRot == 0 && waist.zRot == 0) return;
        waist.xRot = -waist.xRot;
        try {
            waist.translateAndRotate(pose);
        } finally {
            waist.xRot = -waist.xRot;
        }
        pose.translate(0, -waist.getInitialPose().y / 16, 0);
    }

    private static void pocket(Ball ball, ModelPart shirt, String name, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        if (ball.kind() == Kind.EMPTY || !shirt.hasChild(name)) return;
        ModelPart anchor = shirt.getChild(name);
        if (!anchor.visible) return;
        pose.pushPose();
        try {
            anchor.translateAndRotate(pose);
            if (ball.kind() == Kind.STEEL || ball.kind() == Kind.DYED_STEEL) {
                // Use the Spin Master's item transform, fitting the four-unit item to a three-unit pocket.
                var stack = SpinHolsterBridge.steelForRender(ball);
                pose.scale(0.75F, -0.75F, -0.75F);
                pose.translate(-0.5F, -0.5F, -0.5F);
                IClientItemExtensions.of(stack).getCustomRenderer().renderByItem(stack,
                        ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, pose, buffers, light, overlay);
                return;
            }
            boolean wrecking = ball.kind() == Kind.WRECKING;
            var out = buffers.getBuffer(RenderType.entityCutoutNoCull(wrecking ? WRECKING : STONE));
            // Eight atlas units across the widest points fit a three-unit pocket.
            pose.scale(0.375F, 0.375F, 0.375F);
            ModelPart model = wrecking ? BRONZE : STONE_MODEL;
            model.render(pose, out, light, overlay);
        } finally {
            pose.popPose();
        }
    }
}
