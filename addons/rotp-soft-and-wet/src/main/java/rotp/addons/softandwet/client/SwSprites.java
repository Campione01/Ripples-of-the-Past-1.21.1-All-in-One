package rotp.addons.softandwet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;

/**
 * The bubbles' sprite sheets (tools: fe\tools\gen_world_art.py) and how a sheet cell is drawn as a quad facing the camera.
 * Each bubble is two layers: an opaque rim in a cutout render type, lit with a floor so it reads at night and under a
 * shader pack's dark scenes, and a translucent fill in the world's own light (DESIGN.md 6.1), which casts no
 * shadow under a shader pack (SwTranslucent).
 */
public final class SwSprites {
    public static final ResourceLocation PLUNDER = SoftAndWetAddon.id("textures/entity/projectiles/plunder_bubble.png");
    public static final ResourceLocation COMBAT = SoftAndWetAddon.id("textures/entity/projectiles/combat_bubble.png");
    public static final ResourceLocation ENCASEMENT =
            SoftAndWetAddon.id("textures/entity/projectiles/encasement_bubble.png");
    public static final ResourceLocation GO_BEYOND = SoftAndWetAddon.id("textures/entity/projectiles/go_beyond.png");

    /** Block light given at least to a rim, out of 15. */
    private static final int RIM_LIGHT_FLOOR = 11;
    /** How much nearer to the camera each later layer of one bubble is drawn, in blocks. */
    public static final float LAYER_STEP = 0.004F;

    private SwSprites() {}

    public static RenderType rim(ResourceLocation sheet) {
        return RenderType.entityCutoutNoCull(sheet);
    }

    public static RenderType fill(ResourceLocation sheet) {
        return RenderType.entityTranslucent(sheet);
    }

    public static int rimLight(int packedLight) {
        return LightTexture.pack(Math.max(LightTexture.block(packedLight), RIM_LIGHT_FLOOR),
                LightTexture.sky(packedLight));
    }

    /**
     * Turns the pose to face the camera (as the vanilla dragon fireball does) after moving it {@code nearer} blocks toward
     * the camera, so the layers of one bubble keep their order without fighting for depth.
     */
    public static void faceCamera(PoseStack pose, EntityRenderDispatcher dispatcher, Vec3 worldCentre, float nearer) {
        Camera camera = dispatcher.camera;
        if (nearer != 0 && camera != null) {
            Vec3 toCamera = camera.getPosition().subtract(worldCentre);
            if (toCamera.lengthSqr() > 1.0E-6) {
                Vec3 step = toCamera.normalize().scale(nearer);
                pose.translate(step.x, step.y, step.z);
            }
        }
        pose.mulPose(dispatcher.cameraOrientation());
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
    }

    /**
     * One cell of a sheet as a square of side {@code size} centred on the pose. Cells are counted in 16-pixel steps
     * unless {@code cell} says otherwise; {@code sheetW}/{@code sheetH} are the sheet's pixel size.
     */
    public static void cell(PoseStack pose, VertexConsumer out, float size, int col, int row, int cell,
            int sheetW, int sheetH, int argb, int light) {
        float u0 = (float) (col * cell) / sheetW;
        float v0 = (float) (row * cell) / sheetH;
        float u1 = (float) ((col + 1) * cell) / sheetW;
        float v1 = (float) ((row + 1) * cell) / sheetH;
        quad(pose, out, size / 2, size / 2, u0, v0, u1, v1, argb, light);
    }

    public static void quad(PoseStack pose, VertexConsumer out, float halfW, float halfH,
            float u0, float v0, float u1, float v1, int argb, int light) {
        PoseStack.Pose last = pose.last();
        vertex(out, last, -halfW, -halfH, u0, v1, argb, light);
        vertex(out, last, halfW, -halfH, u1, v1, argb, light);
        vertex(out, last, halfW, halfH, u1, v0, argb, light);
        vertex(out, last, -halfW, halfH, u0, v0, argb, light);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float u, float v,
            int argb, int light) {
        out.addVertex(pose.pose(), x, y, 0.0F)
                .setColor(argb)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /**
     * Draws a bubble's fill and rim cells (same size, same place) with the rim in front, on a plane `front` blocks
     * nearer the camera than the centre (a bubble holding something puts its skin in front of what it holds).
     */
    public static void bubble(PoseStack pose, MultiBufferSource buffers, EntityRenderDispatcher dispatcher,
            Vec3 worldCentre, ResourceLocation sheet, int sheetW, int sheetH, float size,
            int rimCol, int rimRow, int fillCol, int fillRow, int light, float front) {
        if (fillCol >= 0) {
            pose.pushPose();
            faceCamera(pose, dispatcher, worldCentre, front);
            cell(pose, SwTranslucent.buffer(buffers, fill(sheet)), size, fillCol, fillRow, 16, sheetW, sheetH,
                    0xFFFFFFFF, light);
            pose.popPose();
        }
        pose.pushPose();
        faceCamera(pose, dispatcher, worldCentre, front + LAYER_STEP * 2);
        cell(pose, buffers.getBuffer(rim(sheet)), size, rimCol, rimRow, 16, sheetW, sheetH, 0xFFFFFFFF,
                rimLight(light));
        pose.popPose();
    }
}
