package rotp.addons.tusk.client.render.nail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.entity.NailAirBladeEntity;

/** The thrown air blade: two crescent waves (0.8.0 NailAirBladeRenderer, redrawn as pixel steps). */
public final class NailAirBladeRenderer extends EntityRenderer<NailAirBladeEntity> {
    private static final ResourceLocation TEXTURE = TuskAddon.id("textures/reference/nail.png");
    private static final float HALF_SPAN = 0.24F;
    private static final float CELL = HALF_SPAN * 2.0F / 32.0F;
    private static final int CORE = 0x7FC2F9;
    private static final Vector3f ORIGIN = new Vector3f();
    private static final Vector3f U = new Vector3f(1, 0, 0);
    private static final Vector3f V = new Vector3f(0, 1, 0);

    public NailAirBladeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(NailAirBladeEntity blade) {
        return TEXTURE;
    }

    @Override
    public void render(NailAirBladeEntity blade, float yaw, float partial, PoseStack stack, MultiBufferSource buffers,
            int light) {
        if (blade.leapBurst() || blade.chargeBurst() || blade.visualOnly()) {
            return;
        }
        Vec3 motion = blade.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-8) {
            return;
        }
        float distance = (float) Math.min(blade.range(), blade.distance() + partial * (float) motion.length());
        float fade = Math.max(0.0F, Math.min(1.0F, ((float) blade.range() - distance) / 0.65F));
        fade = fade * fade * (3.0F - 2.0F * fade);
        stack.pushPose();
        stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0.0F, 0.0F, 1.0F),
                new Vector3f((float) motion.x, (float) motion.y, (float) motion.z).normalize()));
        stack.mulPose(Axis.ZP.rotationDegrees(blade.getId() * 137.5F));
        stack.scale(blade.visualScale(), blade.visualScale(), blade.visualScale());
        wave(stack, buffers.getBuffer(TuskRenderTypes.glow()), fade);
        stack.popPose();
        super.render(blade, yaw, partial, stack, buffers, light);
    }

    public static void scratchPlane(PoseStack stack, float yaw) {
        stack.mulPose(Axis.YP.rotationDegrees(-yaw - 90.0F));
    }

    /**
     * 0.8.0's two parabolic crescents (the second 0.045 lower, at 65 percent), drawn as one pixel per column: two
     * cells thick in the middle half, one at the tips, with a one-cell outer tier at a quarter alpha.
     */
    public static void wave(PoseStack stack, VertexConsumer consumer, float fade) {
        Matrix4f pose = stack.last().pose();
        int columns = Math.round(HALF_SPAN * 2.0F / CELL);
        for (int wave = 0; wave < 2; wave++) {
            float alpha = fade * (wave == 0 ? 1.0F : 0.65F);
            int core = PixelFx.color(CORE, alpha);
            int glow = PixelFx.color(CORE, fade * 0.25F);
            int previous = Integer.MIN_VALUE;
            for (int column = 0; column < columns; column++) {
                float x = -HALF_SPAN + (column + 0.5F) * CELL;
                float a = x / HALF_SPAN;
                float y = 0.1F * (1.0F - a * a) - wave * 0.045F;
                int row = Math.round(y / CELL);
                int thick = Math.abs(a) < 0.5F ? 2 : 1;
                float left = -HALF_SPAN + column * CELL;
                int from = previous == Integer.MIN_VALUE ? row : Math.min(row, previous + (row > previous ? 1 : 0));
                int to = previous == Integer.MIN_VALUE ? row : Math.max(row, previous - (row < previous ? 1 : 0));
                for (int r = from; r <= to + thick - 1; r++) {
                    PixelFx.cellQuad(pose, consumer, ORIGIN, U, V, left, r * CELL, CELL, core);
                }
                PixelFx.cellQuad(pose, consumer, ORIGIN, U, V, left, (to + thick) * CELL, CELL, glow);
                PixelFx.cellQuad(pose, consumer, ORIGIN, U, V, left, (from - 1) * CELL, CELL, glow);
                previous = row;
            }
        }
    }
}
