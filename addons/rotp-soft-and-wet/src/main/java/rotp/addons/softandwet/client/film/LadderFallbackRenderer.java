package rotp.addons.softandwet.client.film;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.client.SwTranslucent;
import rotp.addons.softandwet.ladder.BubbleScaffoldBlockEntity;

/**
 * The bubble ladder's step in its original pixel picture while the realistic films cannot be drawn (after a GL
 * failure): the block itself keeps only a faint sheen, and a step one can stand on must never go unseen.
 */
public final class LadderFallbackRenderer implements BlockEntityRenderer<BubbleScaffoldBlockEntity> {
    static final ResourceLocation PIXEL = SoftAndWetAddon.id("textures/block/bubble_scaffold_pixel.png");

    // per face: its normal, then the corners bottom-left, bottom-right, top-right, top-left as seen from outside
    private static final float[][] FACES = {
            {0, 0, -1, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0},
            {0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
            {-1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0},
            {1, 0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1},
            {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 0},
            {0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1}};
    private static final float[][] UV = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};

    @Override
    public void render(BubbleScaffoldBlockEntity step, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        if (FilmPass.active()) {
            return;
        }
        VertexConsumer out = SwTranslucent.buffer(buffers, RenderType.entityTranslucent(PIXEL));
        PoseStack.Pose last = pose.last();
        for (float[] face : FACES) {
            for (int corner = 0; corner < 4; corner++) {
                int at = 3 + corner * 3;
                out.addVertex(last.pose(), face[at], face[at + 1], face[at + 2])
                        .setColor(0xFFFFFFFF)
                        .setUv(UV[corner][0], UV[corner][1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(packedLight)
                        .setNormal(last, face[0], face[1], face[2]);
            }
        }
    }
}
