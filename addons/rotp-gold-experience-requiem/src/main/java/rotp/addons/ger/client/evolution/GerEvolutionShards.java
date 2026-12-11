package rotp.addons.ger.client.evolution;

import java.util.ArrayList;
import java.util.List;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * The shell bursting (DESIGN-ger-evo.md 5.4): every face of the captured shell cut into tiles of 2x2 model pixels that
 * fly out from the wound, spin, glow at their edges for a moment and burn away to gold.
 */
final class GerEvolutionShards {
    private static final ResourceLocation EDGE = GoldExperienceRequiemAddon.id("textures/evolution/tile_edge.png");
    private static final int MAX_TILES = 1600;
    private static final float TILE_PX = 2.0F;
    private static final int EDGE_TICKS = 8;
    private static final int GOLD_TICKS = 10;
    private static final float[] EDGE_UV = {1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F};

    private static final class Tile {
        final ResourceLocation texture;
        final Vector3f[] offsets = new Vector3f[4];
        final float[] uv = new float[8];
        final Vector3f axis;
        final float spin;
        final int life;
        double x;
        double y;
        double z;
        double xo;
        double yo;
        double zo;
        double vx;
        double vy;
        double vz;
        float angle;
        float angleO;
        int age;

        Tile(ResourceLocation texture, Vec3 center, Vector3f axis, float spin, int life) {
            this.texture = texture;
            this.x = this.xo = center.x;
            this.y = this.yo = center.y;
            this.z = this.zo = center.z;
            this.axis = axis;
            this.spin = spin;
            this.life = life;
        }
    }

    private static final List<Tile> TILES = new ArrayList<>();

    private GerEvolutionShards() {}

    /** {@code late}: ticks the burst is behind the clock (a late sync, a preview from a later tick). */
    static void burst(ShellSnapshot shell, Vec3 wound, RandomSource random, int late) {
        int first = TILES.size();
        double tilePx = TILE_PX;
        int estimate = 0;
        for (ShellSnapshot.Face face : shell.faces) {
            estimate += tileCount(face, tilePx)[0] * tileCount(face, tilePx)[1];
        }
        if (estimate > MAX_TILES) {
            tilePx *= Math.sqrt(estimate / (double) MAX_TILES);
        }
        for (ShellSnapshot.Face face : shell.faces) {
            int[] count = tileCount(face, tilePx);
            for (int i = 0; i < count[0]; i++) {
                for (int j = 0; j < count[1]; j++) {
                    addTile(shell.texture, face, i / (float) count[0], (i + 1) / (float) count[0],
                            j / (float) count[1], (j + 1) / (float) count[1], wound, random);
                }
            }
        }
        for (int step = 0; step < late; step++) {
            for (int i = first; i < TILES.size(); i++) {
                move(TILES.get(i));
            }
        }
    }

    private static int[] tileCount(ShellSnapshot.Face face, double tilePx) {
        double lenU = face.corners()[0].distanceTo(face.corners()[1]) * 16.0D;
        double lenV = face.corners()[2].distanceTo(face.corners()[1]) * 16.0D;
        return new int[] {Math.max(1, (int) Math.round(lenU / tilePx)), Math.max(1, (int) Math.round(lenV / tilePx))};
    }

    // a point of the face at (a, b): a along u1 -> u2, b along v1 -> v2
    private static Vec3 at(ShellSnapshot.Face face, float a, float b) {
        Vec3[] c = face.corners();
        Vec3 top = c[1].lerp(c[0], a);
        Vec3 bottom = c[2].lerp(c[3], a);
        return top.lerp(bottom, b);
    }

    private static float[] uvAt(ShellSnapshot.Face face, float a, float b) {
        float[] uv = face.uv();
        float topU = Mth.lerp(a, uv[2], uv[0]);
        float topV = Mth.lerp(a, uv[3], uv[1]);
        float bottomU = Mth.lerp(a, uv[4], uv[6]);
        float bottomV = Mth.lerp(a, uv[5], uv[7]);
        return new float[] {Mth.lerp(b, topU, bottomU), Mth.lerp(b, topV, bottomV)};
    }

    private static void addTile(ResourceLocation texture, ShellSnapshot.Face face, float a0, float a1, float b0,
            float b1, Vec3 wound, RandomSource random) {
        Vec3[] corners = {at(face, a1, b0), at(face, a0, b0), at(face, a0, b1), at(face, a1, b1)};
        Vec3 center = corners[0].add(corners[1]).add(corners[2]).add(corners[3]).scale(0.25D);
        Vector3f axis = new Vector3f(random.nextFloat() - 0.5F, random.nextFloat() - 0.5F, random.nextFloat() - 0.5F);
        if (axis.lengthSquared() < 1.0E-4F) {
            axis.set(0.0F, 1.0F, 0.0F);
        }
        axis.normalize();
        float spin = (6.0F + random.nextFloat() * 14.0F) * Mth.DEG_TO_RAD * (random.nextBoolean() ? 1 : -1);
        Tile tile = new Tile(texture, center, axis, spin, 20 + random.nextInt(15));
        float[][] uvs = {uvAt(face, a1, b0), uvAt(face, a0, b0), uvAt(face, a0, b1), uvAt(face, a1, b1)};
        for (int k = 0; k < 4; k++) {
            Vec3 offset = corners[k].subtract(center);
            tile.offsets[k] = new Vector3f((float) offset.x, (float) offset.y, (float) offset.z);
            tile.uv[k * 2] = uvs[k][0];
            tile.uv[k * 2 + 1] = uvs[k][1];
        }
        Vec3 out = center.subtract(wound);
        out = out.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 1.0D, 0.0D) : out.normalize();
        double speed = 0.06D + random.nextDouble() * 0.10D;
        Vector3f normal = face.normal();
        tile.vx = out.x * speed + normal.x() * 0.03D;
        tile.vy = out.y * speed + normal.y() * 0.03D + 0.02D;
        tile.vz = out.z * speed + normal.z() * 0.03D;
        TILES.add(tile);
    }

    private static void move(Tile tile) {
        tile.xo = tile.x;
        tile.yo = tile.y;
        tile.zo = tile.z;
        tile.angleO = tile.angle;
        tile.x += tile.vx;
        tile.y += tile.vy;
        tile.z += tile.vz;
        tile.vx *= 0.94D;
        tile.vy = tile.vy * 0.94D - 0.006D;
        tile.vz *= 0.94D;
        tile.angle += tile.spin;
        tile.age++;
    }

    /** {@code paused}: a preview holds its frame, and the tiles hold theirs. */
    static void tick(ClientLevel level, boolean paused) {
        if (paused) {
            for (Tile tile : TILES) {
                tile.xo = tile.x;
                tile.yo = tile.y;
                tile.zo = tile.z;
                tile.angleO = tile.angle;
            }
            return;
        }
        TILES.removeIf(tile -> {
            move(tile);
            if (tile.age >= tile.life) {
                if (level.random.nextInt(6) == 0) {
                    GerEvolutionClient.goldSpark(level, new Vec3(tile.x, tile.y, tile.z), 0.02D);
                }
                return true;
            }
            return false;
        });
    }

    static boolean active() {
        return !TILES.isEmpty();
    }

    static void clear() {
        TILES.clear();
    }

    static void render(PoseStack.Pose pose, Vec3 camera, float partialTick) {
        if (TILES.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        ResourceLocation current = null;
        VertexConsumer vertices = null;
        Quaternionf rotation = new Quaternionf();
        Vector3f p = new Vector3f();
        for (Tile tile : TILES) {
            if (tile.texture != current) {
                if (current != null) {
                    buffers.endBatch(RenderType.entityTranslucent(current));
                }
                current = tile.texture;
                vertices = buffers.getBuffer(RenderType.entityTranslucent(current));
            }
            float age = tile.age + partialTick;
            float gold = Mth.clamp((age - (tile.life - GOLD_TICKS)) / GOLD_TICKS, 0.0F, 1.0F);
            int r = 255;
            int g = (int) Mth.lerp(gold, 255, 210);
            int b = (int) Mth.lerp(gold, 255, 90);
            int a = (int) (255 * (1.0F - gold));
            rotation.identity().rotateAxis(Mth.lerp(partialTick, tile.angleO, tile.angle), tile.axis);
            double cx = Mth.lerp(partialTick, tile.xo, tile.x) - camera.x;
            double cy = Mth.lerp(partialTick, tile.yo, tile.y) - camera.y;
            double cz = Mth.lerp(partialTick, tile.zo, tile.z) - camera.z;
            for (int k = 0; k < 4; k++) {
                rotation.transform(tile.offsets[k], p);
                vertices.addVertex(pose, (float) (cx + p.x()), (float) (cy + p.y()), (float) (cz + p.z()))
                        .setColor(r, g, b, a)
                        .setUv(tile.uv[k * 2], tile.uv[k * 2 + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
        }
        if (current != null) {
            buffers.endBatch(RenderType.entityTranslucent(current));
        }
        VertexConsumer edges = buffers.getBuffer(RenderType.eyes(EDGE));
        boolean anyEdge = false;
        for (Tile tile : TILES) {
            float age = tile.age + partialTick;
            if (age >= EDGE_TICKS) {
                continue;
            }
            anyEdge = true;
            int glow = (int) (255 * (1.0F - age / EDGE_TICKS));
            rotation.identity().rotateAxis(Mth.lerp(partialTick, tile.angleO, tile.angle), tile.axis);
            double cx = Mth.lerp(partialTick, tile.xo, tile.x) - camera.x;
            double cy = Mth.lerp(partialTick, tile.yo, tile.y) - camera.y;
            double cz = Mth.lerp(partialTick, tile.zo, tile.z) - camera.z;
            // both windings: the eyes type culls back faces and the tiles spin
            for (int n = 0; n < 8; n++) {
                int k = n < 4 ? n : 7 - n;
                rotation.transform(tile.offsets[k], p).mul(1.08F);
                edges.addVertex(pose, (float) (cx + p.x()), (float) (cy + p.y()), (float) (cz + p.z()))
                        .setColor(glow, glow * 210 / 255, glow * 90 / 255, 255)
                        .setUv(EDGE_UV[k * 2], EDGE_UV[k * 2 + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
        }
        if (anyEdge) {
            buffers.endBatch(RenderType.eyes(EDGE));
        }
    }
}
