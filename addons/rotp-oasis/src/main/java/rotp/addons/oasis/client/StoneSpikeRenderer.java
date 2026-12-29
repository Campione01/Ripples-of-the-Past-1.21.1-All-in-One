package rotp.addons.oasis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.oasis.entity.StoneSpikeEntity;

/** A spike of the block it was bitten from: cubes that get thinner towards its point, which is down. */
public final class StoneSpikeRenderer extends EntityRenderer<StoneSpikeEntity> {
    private static final int TEXTURE_SIZE = 32;
    /** Width and height of each cube from the point up, in pixels. */
    private static final int[][] CUBES = { { 1, 4 }, { 3, 5 }, { 5, 5 }, { 7, 4 } };
    /** How deep the point is in the ground once it stands. */
    private static final double IN_GROUND_BLOCKS = 0.25;

    private final ModelPart spike;

    public StoneSpikeRenderer(EntityRendererProvider.Context context) {
        super(context);
        CubeListBuilder cubes = CubeListBuilder.create();
        int y = 0;
        for (int[] cube : CUBES) {
            cubes.texOffs(0, 0).addBox(-cube[0] / 2F, y, -cube[0] / 2F, cube[0], cube[1], cube[0]);
            y += cube[1];
        }
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("spike", cubes, PartPose.ZERO);
        spike = LayerDefinition.create(mesh, TEXTURE_SIZE, TEXTURE_SIZE).bakeRoot();
    }

    @Override
    public ResourceLocation getTextureLocation(StoneSpikeEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public void render(StoneSpikeEntity entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        if (entity.waits()) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper()
                .getBlockModel(entity.getBlock()).getParticleIcon(ModelData.EMPTY);
        poseStack.pushPose();
        if (entity.stands()) {
            poseStack.translate(0, -IN_GROUND_BLOCKS, 0);
        }
        float size = entity.getSizeScale();
        poseStack.scale(size, size, size);
        VertexConsumer to = sprite.wrap(buffer.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS)));
        spike.render(poseStack, to, light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }
}
