package rotp.addons.whitealbum.client;

import java.util.List;
import java.util.Set;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.LivingEntity;

import rotp.addons.whitealbum.WhiteAlbumRaisedPart;

/**
 * The cubes that stand off the suit, on the suit's own sheet. They read places that the player model leaves unused, so a
 * look whose sheet is empty there shows none of them. The suit itself keeps the original's geometry
 * ({@link WhiteAlbumWearableModel}).
 */
public final class WhiteAlbumRaisedModel<T extends LivingEntity> extends PlayerModel<T> {
    /** The core bends a limb and the trunk at half the height of their first cube (PlayerModelBends.getLimbHeight). */
    private static final float LIMB_HEIGHT = 12.0F;

    public WhiteAlbumRaisedModel(boolean slim) {
        super(createLayer(slim).bakeRoot(), slim);
    }

    public static LayerDefinition createLayer(boolean slim) {
        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
        PartDefinition root = mesh.getRoot();
        float armY = slim ? 2.5F : 2.0F;
        // The slim arm is one unit narrower on its outer side.
        float outer = slim ? 1.0F : 0.0F;

        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(56, 0).addBox(-4.9F, -9.6F, -2.0F, 2.5F, 1.5F, 1.5F)
                .texOffs(56, 3).addBox(-4.6F, -10.6F, -2.0F, 1.5F, 1.0F, 1.5F)
                .mirror()
                .texOffs(56, 0).addBox(2.4F, -9.6F, -2.0F, 2.5F, 1.5F, 1.5F)
                .texOffs(56, 3).addBox(3.1F, -10.6F, -2.0F, 1.5F, 1.0F, 1.5F), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        root.addOrReplaceChild("body", limb(0.0F)
                .texOffs(56, 16).addBox(-1.5F, 0.75F, 1.75F, 3.0F, 2.0F, 1.0F), PartPose.ZERO);
        root.addOrReplaceChild("jacket", CubeListBuilder.create(), PartPose.ZERO);

        PartPose rightArm = PartPose.offset(-5.0F, armY, 0.0F);
        PartPose leftArm = PartPose.offset(5.0F, armY, 0.0F);
        root.addOrReplaceChild("right_arm", limb(-2.0F)
                .texOffs(56, 24).addBox(-3.75F + outer, -0.75F, -1.25F, 1.0F, 2.5F, 2.5F), rightArm);
        root.addOrReplaceChild("left_arm", limb(-2.0F).mirror()
                .texOffs(56, 24).addBox(2.75F - outer, -0.75F, -1.25F, 1.0F, 2.5F, 2.5F), leftArm);
        root.addOrReplaceChild("right_sleeve", CubeListBuilder.create()
                .texOffs(56, 37).addBox(-2.0F + outer / 2.0F, 4.1F, 1.85F, 2.0F, 2.0F, 1.0F), rightArm);
        root.addOrReplaceChild("left_sleeve", CubeListBuilder.create().mirror()
                .texOffs(56, 37).addBox(-outer / 2.0F, 4.1F, 1.85F, 2.0F, 2.0F, 1.0F), leftArm);

        PartPose rightLeg = PartPose.offset(-1.9F, 12.0F, 0.0F);
        PartPose leftLeg = PartPose.offset(1.9F, 12.0F, 0.0F);
        root.addOrReplaceChild("right_leg", blade(limb(0.0F)), rightLeg);
        root.addOrReplaceChild("left_leg", blade(limb(0.0F).mirror()), leftLeg);
        root.addOrReplaceChild("right_pants", CubeListBuilder.create()
                .texOffs(56, 20).addBox(-1.35F, 6.1F, -2.75F, 2.5F, 2.5F, 1.0F), rightLeg);
        root.addOrReplaceChild("left_pants", CubeListBuilder.create().mirror()
                .texOffs(56, 20).addBox(-1.15F, 6.1F, -2.75F, 2.5F, 2.5F, 1.0F), leftLeg);
        return LayerDefinition.create(mesh, WhiteAlbumWearableModel.TEXTURE_SIZE, WhiteAlbumWearableModel.TEXTURE_SIZE);
    }

    /** Begins a limb with a cube of its full height that has no faces. */
    private static CubeListBuilder limb(float top) {
        return CubeListBuilder.create().addBox(0.0F, top, 0.0F, 0.0F, LIMB_HEIGHT, 0.0F, Set.of());
    }

    private static CubeListBuilder blade(CubeListBuilder leg) {
        return leg.texOffs(56, 32)
                .addBox(-0.5F, 11.25F, -4.75F, 1.0F, 1.5F, 3.0F)
                .addBox(-0.5F, 11.25F, -1.75F, 1.0F, 1.5F, 3.0F)
                .addBox(-0.5F, 11.25F, 1.25F, 1.0F, 1.5F, 3.0F);
    }

    /** The model parts a raised part is made of: the middle one, or the right and then the left one. */
    List<ModelPart> parts(WhiteAlbumRaisedPart part) {
        return switch (part) {
            case EARS -> List.of(head);
            case NAPE -> List.of(body);
            case SHOULDERS -> List.of(rightArm, leftArm);
            case ELBOWS -> List.of(rightSleeve, leftSleeve);
            case KNEES -> List.of(rightPants, leftPants);
            case BLADES -> List.of(rightLeg, leftLeg);
        };
    }

    void hideUnderArmor(LivingEntity wearer) {
        for (WhiteAlbumRaisedPart part : WhiteAlbumRaisedPart.values()) {
            if (!part.shownOn(wearer)) {
                parts(part).forEach(hidden -> hidden.visible = false);
            }
        }
    }
}
