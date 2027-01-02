package rotp.addons.lonesomeme.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeCurve;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.client.util.functions.ClientUtil;

public final class LonesomeRopeRenderer extends EntityRenderer<LonesomeRopeEntity> {
    private static final float HALF_WIDTH = 0.03F;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 X_AXIS = new Vec3(1, 0, 0);
    private static final float[] DARK = {0.42F, 0.29F, 0.15F};
    private static final float[] LIGHT = {0.66F, 0.49F, 0.27F};
    private static final double TIP_RENDER_DISTANCE_SQR = 192.0 * 192.0;

    public LonesomeRopeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(LonesomeRopeEntity rope, Frustum frustum, double camX, double camY, double camZ) {
        if (rope.getOwner() == null || rope.distanceToSqr(camX, camY, camZ) >= TIP_RENDER_DISTANCE_SQR) {
            return false;
        }
        Vec3 hand = rope.getStartPos(1.0F);
        Vec3 end = rope.getEndPos(1.0F);
        double slack = Math.max(0.0, rope.getDeployedLength() - hand.distanceTo(end));
        return frustum.isVisible(new AABB(hand, end).inflate(2.0 + slack * 0.6));
    }

    @Override
    public void render(LonesomeRopeEntity rope, float yaw, float partialTick, PoseStack matrices,
            MultiBufferSource buffers, int packedLight) {
        if (rope.getOwner() == null) {
            return;
        }
        Vec3 hand = rope.getStartPos(ClientUtil.partialTick(rope.getOwner()));
        Vec3 end = rope.getEndPos(partialTick);
        if (end.distanceToSqr(hand) < 0.0025) {
            return;
        }

        // LevelRenderer places the render origin at xOld, while the rope endpoints use getPosition interpolation.
        Vec3 origin = new Vec3(Mth.lerp((double) partialTick, rope.xOld, rope.getX()),
                Mth.lerp((double) partialTick, rope.yOld, rope.getY()),
                Mth.lerp((double) partialTick, rope.zOld, rope.getZ()));
        Vec3[] points = renderPoints(rope, end, hand, partialTick);
        VertexConsumer vertices = buffers.getBuffer(RopeRenderType.ROPE);
        PoseStack.Pose pose = matrices.last();
        Vec3 previous = points[0].subtract(origin);
        for (int i = 1; i < points.length; i++) {
            Vec3 next = points[i].subtract(origin);
            Vec3 direction = next.subtract(previous);
            if (direction.lengthSqr() < 1.0E-8) {
                continue;
            }
            Vec3 side = direction.cross(UP);
            if (side.lengthSqr() < 1.0E-8) {
                side = direction.cross(X_AXIS);
            }
            side = side.normalize().scale(HALF_WIDTH);
            Vec3 crossSide = direction.cross(side).normalize().scale(HALF_WIDTH);
            float[] color = i % 2 == 0 ? DARK : LIGHT;
            quad(vertices, pose, previous, next, side, color, packedLight);
            quad(vertices, pose, previous, next, crossSide, color, packedLight);
            previous = next;
        }
        super.render(rope, yaw, partialTick, matrices, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(LonesomeRopeEntity rope) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    private static Vec3[] renderPoints(LonesomeRopeEntity rope, Vec3 end, Vec3 hand, float partialTick) {
        RopeCurve curve = rope.getCurve();
        boolean straight = curve == null || curve.isStraight() || rope.isPulledStraight();
        BodyTravelEffect travel = curve == null || rope.isPulledStraight() ? null : BodyTravelEffect.current(rope.getOwner());
        if (travel != null && travel.followsRope()) {
            return journeyPoints(travel, curve, straight, end, hand, partialTick);
        }
        if (straight) {
            int segments = Mth.clamp((int) (end.distanceTo(hand) * 2.0), 2, 80);
            Vec3[] points = new Vec3[segments + 1];
            for (int i = 0; i <= segments; i++) {
                points[i] = end.lerp(hand, (double) i / segments);
            }
            return points;
        }

        return hangingPoints(curve, false, end, hand, partialTick);
    }

    private static Vec3[] hangingPoints(RopeCurve curve, boolean straight, Vec3 end, Vec3 hand, float partialTick) {
        Vec3[] points = new Vec3[curve.nodes()];
        points[0] = end;
        for (int i = 1; i < points.length - 1; i++) {
            points[i] = straight ? end.lerp(hand, (double) i / (points.length - 1)) : curve.node(i, partialTick);
        }
        points[points.length - 1] = hand;
        return points;
    }

    // The hand flies along the rope faster than a slack line can follow, which whips and sags. So while the body is in parts
    // its rope lies where the journey still leads, and goes over from the hanging rope and back as the body comes apart and together.
    private static Vec3[] journeyPoints(BodyTravelEffect travel, RopeCurve curve, boolean straight, Vec3 end, Vec3 hand,
            float partialTick) {
        float ticks = travel.tickCount + partialTick;
        double done = travel.getProgress(ticks);
        double hanging = travel.getAssembled(ticks);
        Vec3 hookMoved = end.subtract(travel.getRope(1.0));
        Vec3[] points = hangingPoints(curve, straight, end, hand, partialTick);
        for (int i = 1; i < points.length; i++) {
            double place = Math.max(done, 1.0 - (double) i / (points.length - 1));
            double towardHook = done < 1.0 ? (place - done) / (1.0 - done) : 0.0;
            points[i] = travel.getRope(place).add(hookMoved.scale(towardHook)).lerp(points[i], hanging);
        }
        return points;
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 side,
            float[] color, int light) {
        vertex(vertices, pose, from.add(side), color, light);
        vertex(vertices, pose, from.subtract(side), color, light);
        vertex(vertices, pose, to.subtract(side), color, light);
        vertex(vertices, pose, to.add(side), color, light);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Vec3 point, float[] color, int light) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor(color[0], color[1], color[2], 1.0F).setLight(light);
    }

    // 1.16 getLeash drew GL quads; 1.21 leash() is a triangle strip, so the same state is rebuilt with quads.
    private abstract static class RopeRenderType extends RenderType {
        static final RenderType ROPE = create("rotp_lonesomeme_rope", DefaultVertexFormat.POSITION_COLOR_LIGHTMAP,
                VertexFormat.Mode.QUADS, 1536, false, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_LEASH_SHADER)
                        .setTextureState(NO_TEXTURE)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .createCompositeState(false));

        private RopeRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }
}
