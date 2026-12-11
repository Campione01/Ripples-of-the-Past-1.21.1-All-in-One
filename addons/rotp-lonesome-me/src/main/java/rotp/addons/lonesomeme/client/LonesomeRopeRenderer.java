package rotp.addons.lonesomeme.client;

import java.util.IdentityHashMap;
import java.util.Map;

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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;

public final class LonesomeRopeRenderer extends EntityRenderer<LonesomeRopeEntity> {
    private static final float HALF_WIDTH = 0.03F;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 X_AXIS = new Vec3(1, 0, 0);
    private static final float[] DARK = {0.42F, 0.29F, 0.15F};
    private static final float[] LIGHT = {0.66F, 0.49F, 0.27F};
    private static final double TIP_RENDER_DISTANCE_SQR = 192.0 * 192.0;
    private static final Map<LonesomeRopeEntity, Simulation> SIMULATIONS = new IdentityHashMap<>();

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
        Vec3 hand = rope.getStartPos(partialTick);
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

    private static boolean forceStraight(LonesomeRopeEntity rope) {
        return rope.getRopeState() == LonesomeRopeEntity.State.FLYING || rope.isRetracting();
    }

    private static Vec3[] renderPoints(LonesomeRopeEntity rope, Vec3 end, Vec3 hand, float partialTick) {
        Simulation sim = SIMULATIONS.get(rope);
        if (sim == null || sim.straight || forceStraight(rope)) {
            int segments = Mth.clamp((int) (end.distanceTo(hand) * 2.0), 2, 80);
            Vec3[] points = new Vec3[segments + 1];
            for (int i = 0; i <= segments; i++) {
                points[i] = end.lerp(hand, (double) i / segments);
            }
            return points;
        }

        Vec3[] points = new Vec3[sim.position.length];
        points[0] = end;
        for (int i = 1; i < points.length - 1; i++) {
            points[i] = sim.last[i].lerp(sim.position[i], partialTick);
        }
        points[points.length - 1] = hand;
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

    @EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ClientTicks {
        private ClientTicks() {}

        @SubscribeEvent
        public static void afterEntityTick(EntityTickEvent.Post event) {
            if (event.getEntity() instanceof LonesomeRopeEntity rope && rope.level().isClientSide()) {
                if (rope.isAlive() && rope.getOwner() != null) {
                    SIMULATIONS.computeIfAbsent(rope, unused -> new Simulation()).tick(rope.level(),
                            rope.getEndPos(1.0F), rope.getStartPos(1.0F), rope.getDeployedLength(), forceStraight(rope));
                }
                else {
                    SIMULATIONS.remove(rope);
                }
            }
        }

        @SubscribeEvent
        public static void entityLeaves(EntityLeaveLevelEvent event) {
            if (event.getLevel().isClientSide() && event.getEntity() instanceof LonesomeRopeEntity rope) {
                SIMULATIONS.remove(rope);
            }
        }

        @SubscribeEvent
        public static void levelUnloads(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                SIMULATIONS.keySet().removeIf(rope -> rope.level() == event.getLevel());
            }
        }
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

    private static final class Simulation {
        private static final double SEGMENT = 0.45;
        private static final int MAX_NODES = 240;
        private static final int ITERATIONS = 10;
        private static final double GRAVITY = 0.04;
        private static final double DAMPING = 0.97;
        private static final double SKIN = 0.04;
        private Vec3[] position;
        private Vec3[] previous;
        private Vec3[] last;
        private boolean straight = true;

        private void tick(Level level, Vec3 end, Vec3 hand, double length, boolean forceStraight) {
            int wantedNodes = Mth.clamp((int) Math.ceil(length / SEGMENT) + 1, 2, MAX_NODES);
            straight = forceStraight || end.distanceTo(hand) >= length - 0.05;
            if (position == null || straight && position.length != wantedNodes) {
                position = new Vec3[wantedNodes];
                previous = new Vec3[wantedNodes];
                last = new Vec3[wantedNodes];
                resetLine(end, hand);
            }
            System.arraycopy(position, 0, last, 0, position.length);
            if (straight) {
                resetLine(end, hand);
                return;
            }

            int tail = position.length - 1;
            double restLength = length / tail;
            for (int i = 1; i < tail; i++) {
                Vec3 velocity = position[i].subtract(previous[i]).scale(DAMPING);
                previous[i] = position[i];
                position[i] = position[i].add(velocity).add(0.0, -GRAVITY, 0.0);
            }
            position[0] = end;
            position[tail] = hand;
            for (int iteration = 0; iteration < ITERATIONS; iteration++) {
                for (int i = 0; i < tail; i++) {
                    Vec3 delta = position[i + 1].subtract(position[i]);
                    double distance = delta.length();
                    if (distance < 1.0E-6 || i == 0 && i + 1 == tail) {
                        continue;
                    }
                    Vec3 correction = delta.scale((distance - restLength) / distance);
                    if (i == 0) {
                        position[i + 1] = position[i + 1].subtract(correction);
                    }
                    else if (i + 1 == tail) {
                        position[i] = position[i].add(correction);
                    }
                    else {
                        Vec3 half = correction.scale(0.5);
                        position[i] = position[i].add(half);
                        position[i + 1] = position[i + 1].subtract(half);
                    }
                }
                if (iteration % 3 == 2) {
                    collide(level);
                }
            }
            collide(level);
        }

        private void resetLine(Vec3 end, Vec3 hand) {
            for (int i = 0; i < position.length; i++) {
                position[i] = end.lerp(hand, (double) i / (position.length - 1));
                previous[i] = position[i];
            }
        }

        private void collide(Level level) {
            for (int i = 1; i < position.length - 1; i++) {
                BlockPos cell = BlockPos.containing(position[i]);
                if (level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) {
                    continue;
                }
                Vec3 local = position[i].subtract(cell.getX(), cell.getY(), cell.getZ());
                Direction bestFace = null;
                double bestDistance = Double.MAX_VALUE;
                for (Direction face : Direction.values()) {
                    BlockPos neighbour = cell.relative(face);
                    if (!level.getBlockState(neighbour).getCollisionShape(level, neighbour).isEmpty()) {
                        continue;
                    }
                    double coord = switch (face.getAxis()) {
                        case X -> local.x;
                        case Y -> local.y;
                        case Z -> local.z;
                    };
                    double distance = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 - coord : coord;
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        bestFace = face;
                    }
                }
                if (bestFace != null) {
                    double shift = bestDistance + SKIN;
                    position[i] = position[i].add(bestFace.getStepX() * shift, bestFace.getStepY() * shift,
                            bestFace.getStepZ() * shift);
                    previous[i] = position[i];
                }
            }
        }
    }
}
