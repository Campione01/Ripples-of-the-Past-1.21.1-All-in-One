package rotp.addons.chocolatedisco.bracer;

import static rotp.addons.chocolatedisco.bracer.BracerPose.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Two straps and a permanently exposed keypad. Two atlas pixels span one model unit. */
final class BracerModel {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(
            BracerClient.id("chocolate_disco_bracer"), "main");

    private static final int ATLAS = 64;
    private static final int FINISHES = 5;
    private final ModelPart base;
    private final ModelPart[] keys = new ModelPart[FINISHES];

    BracerModel(ModelPart root) {
        base = root.getChild("base");
        for (int i = 0; i < keys.length; i++) {
            keys[i] = root.getChild("key_" + i);
        }
    }

    static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        CubeListBuilder cuff = CubeListBuilder.create()
                .texOffs(0, 0).addBox(-6, -7.5F, -4.6F, 12, 15, 1);
        for (float y : new float[] {-7.5F, 4.5F}) {
            cuff.texOffs(32, 0).addBox(-5.5F, y, -4.5F, 1, 3, 9)
                    .texOffs(32, 0).addBox(4.5F, y, -4.5F, 1, 3, 9)
                    .texOffs(0, 25).addBox(-5.5F, y, 4.5F, 11, 3, 1);
        }
        root.addOrReplaceChild("base", cuff, PartPose.ZERO);
        // Keep a whole 2 x 2 UV island while shrinking each cap to 1.7 x 1.7 x 0.8.
        CubeDeformation inset = new CubeDeformation(-0.15F, -0.15F, -0.1F);
        for (int i = 0; i < FINISHES; i++) {
            root.addOrReplaceChild("key_" + i, CubeListBuilder.create()
                    .texOffs(26, i * 4).addBox(-1, -1, -0.5F, 2, 2, 1, inset), PartPose.ZERO);
        }
        return LayerDefinition.create(mesh, ATLAS, ATLAS);
    }

    /** From the cuff's frame to the plate's half units. */
    static void toPlate(PoseStack stack, boolean slim) {
        stack.scale((slim ? SLIM_WIDTH : 1) * 0.5F, 0.5F, 0.5F);
    }

    void render(PoseStack stack, VertexConsumer vertices, int light, BracerPose pose, boolean slim) {
        toPlate(stack, slim);
        base.render(stack, vertices, light, OverlayTexture.NO_OVERLAY);
        int selected = pose.keyIndex();
        for (int i = 0; i < COLUMNS * ROWS; i++) {
            ModelPart key = keys[switch (i) {
                case 2 -> 1;
                case 6, 22 -> 2;
                case 12 -> 3;
                case 18 -> 4;
                default -> 0;
            }];
            key.setPos(keyX(i), keyY(i), i == selected ? pose.keyZ() : CAP_Z);
            key.render(stack, vertices, light, OverlayTexture.NO_OVERLAY);
        }
        if (selected >= 0) {
            tick(stack.last(), vertices, light, LEFT + selected % COLUMNS * PITCH, TOP - 1, 2, 1);
            tick(stack.last(), vertices, light, LEFT - 1, TOP + selected / COLUMNS * PITCH, 1, 2);
        }
    }

    // Both indicators sample the vermilion patch at (26, 20) at one texel per half unit.
    private static void tick(PoseStack.Pose pose, VertexConsumer out, int light,
            float x, float y, int width, int height) {
        for (int i = 0; i < 4; i++) {
            int dx = i >= 2 ? width : 0;
            int dy = i == 1 || i == 2 ? height : 0;
            out.addVertex(pose, (x + dx) / 16, (y + dy) / 16, (CAP_Z - 0.025F) / 16)
                    .setColor(0xFFFFFFFF).setUv((26F + dx) / ATLAS, (20F + dy) / ATLAS)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, -1);
        }
    }
}
