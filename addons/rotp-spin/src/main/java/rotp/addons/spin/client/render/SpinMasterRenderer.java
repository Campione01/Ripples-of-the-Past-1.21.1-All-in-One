package rotp.addons.spin.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.SpinMasterEntity;

public final class SpinMasterRenderer extends MobRenderer<SpinMasterEntity, HumanoidModel<SpinMasterEntity>> {
    private static final ResourceLocation TEXTURE = SpinAddon.id("textures/entity/spin_master.png");

    public SpinMasterRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(layer().bakeRoot()), 0.5F);
    }

    @Override
    public ResourceLocation getTextureLocation(SpinMasterEntity entity) {
        return TEXTURE;
    }

    // 128px atlas at one texel per model unit, matching vanilla humanoids and core hamon_master.
    private static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4F, -8F, -4F, 8F, 8F, 8F)
                .texOffs(32, 0).addBox(-2F, -2.25F, -4.5F, 4F, 1F, 0.5F),
                PartPose.offset(0F, 0F, 0F));
        root.addOrReplaceChild("hat", CubeListBuilder.create()
                .texOffs(41, 0).addBox(-4.25F, -7.3F, -4.25F, 8.5F, 1.5F, 8.5F)
                .texOffs(75, 0).addBox(-4.5F, -6.4F, -5.8F, 9F, 0.5F, 3F)
                .texOffs(0, 16).addBox(-4.75F, -8.55F, -5F, 9.5F, 1.5F, 9.5F)
                .texOffs(38, 16).addBox(-4F, -9.25F, -4F, 8F, 1F, 8F)
                .texOffs(70, 16).addBox(-3.75F, -8.4F, -5.3F, 1.5F, 1.5F, 0.5F),
                PartPose.offset(0F, 0F, 0F));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(74, 16).addBox(-4F, 0F, -2F, 8F, 12F, 4F)
                .texOffs(98, 16).addBox(-4.3F, -0.3F, -2.45F, 8.5F, 1.5F, 5F)
                .texOffs(0, 32).addBox(-1.25F, 0.65F, -2.75F, 2.5F, 3.5F, 1F)
                .texOffs(7, 32).addBox(-0.75F, 1.35F, -3F, 1.5F, 1F, 0.5F)
                .texOffs(11, 32).addBox(-4.25F, 9F, -2.3F, 8.5F, 2F, 4.5F)
                .texOffs(37, 32).addBox(-1.5F, 9F, -2.6F, 3F, 2F, 0.5F)
                .texOffs(44, 32).addBox(2F, 8.6F, -3.2F, 2.5F, 3.5F, 1.5F)
                .texOffs(52, 32).addBox(-4.4F, 8.85F, -3.35F, 3F, 3F, 1.5F),
                PartPose.offset(0F, 0F, 0F));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(69, 32).addBox(-3F, -2F, -2F, 4F, 12F, 4F)
                .texOffs(85, 32).addBox(-3.2F, -2.25F, -2.25F, 4.5F, 2F, 4.5F)
                .texOffs(103, 32).addBox(-3.2F, 2.5F, -2.25F, 4.5F, 1.5F, 4.5F)
                .texOffs(0, 48).addBox(-3.1F, 6.45F, -2.2F, 4.5F, 1F, 4.5F),
                PartPose.offset(-5F, 2F, 0F));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(61, 48).addBox(-1F, -2F, -2F, 4F, 12F, 4F)
                .texOffs(77, 48).addBox(-1.2F, -2.25F, -2.25F, 4.5F, 2F, 4.5F)
                .texOffs(95, 48).addBox(-1.2F, 2.5F, -2.25F, 4.5F, 1.5F, 4.5F)
                .texOffs(0, 64).addBox(-1.1F, 6.45F, -2.2F, 4.5F, 1F, 4.5F),
                PartPose.offset(5F, 2F, 0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(18, 48).addBox(-2F, 0F, -2F, 4F, 12F, 4F)
                .texOffs(34, 48).addBox(-2.125F, 5F, -2.25F, 4F, 1F, 4.5F)
                .texOffs(51, 48).addBox(-2F, 10.5F, -2.6F, 4F, 1.5F, 1F),
                PartPose.offset(-2F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(18, 64).addBox(-2F, 0F, -2F, 4F, 12F, 4F)
                .texOffs(34, 64).addBox(-1.875F, 5F, -2.25F, 4F, 1F, 4.5F)
                .texOffs(51, 64).addBox(-2F, 10.5F, -2.6F, 4F, 1.5F, 1F),
                PartPose.offset(2F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
