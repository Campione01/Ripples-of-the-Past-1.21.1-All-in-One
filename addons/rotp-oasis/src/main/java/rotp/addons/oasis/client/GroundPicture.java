package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.ground.SoftGround;

/**
 * One round of soft ground as it looks for a tenth of a second: the upper faces of its blocks once more in their own pixels, which
 * waves shift by one or two and make a little lighter or darker; where a wave is highest it stands one pixel proud. Pixels no
 * wave moves are left to the blocks themselves, and equal neighbours are one quad.
 */
final class GroundPicture {
    /** Where a wave comes from. */
    record Source(double x, double z, double strength) {}

    /** What the waves do. {@code front} is how far a spreading wave has come, below 0 when there is none. */
    record Waves(List<Source> sources, double reach, double front, double swell, double turn) {}

    private static final int PIXELS = 16;
    private static final int SEARCH_BLOCKS = 3;
    private static final int SHIFT_MOST = 2;
    private static final int STEPS = 3;
    private static final float SHADE = 0.24F;
    private static final float LIFT = 0.004F;
    private static final float CREST = 1F / PIXELS;
    private static final double CREST_FROM = 1;
    /** The rings: how far apart, how far they carry, and the bare middle, in blocks. */
    private static final double RING_BLOCKS = 0.62;
    private static final double CARRY_BLOCKS = 1.75;
    private static final double BARE_BLOCKS = 0.28;
    private static final float[] SIDE_SHADES = { 0.8F, 0.68F };
    private static final int NOTHING = -1;

    private record Quad(float x0, float y0, float z0, float x1, float y1, float z1, float u0, float v0, float ux, float vx, float uz, float vz,
            int color, int whiter, int light, boolean top) {}

    private final Vec3 origin;
    private final List<Quad> quads = new ArrayList<>();

    private GroundPicture(Vec3 origin) {
        this.origin = origin;
    }

    static GroundPicture of(ClientLevel level, Vec3 middle, Waves waves, Predicate<BlockPos> hard) {
        BlockPos from = BlockPos.containing(middle);
        GroundPicture picture = new GroundPicture(Vec3.atLowerCornerOf(from));
        int blocks = Mth.ceil(waves.reach) + 1;
        for (int dx = -blocks; dx <= blocks; dx++) {
            for (int dz = -blocks; dz <= blocks; dz++) {
                BlockPos ground = ground(level, from.offset(dx, 0, dz), hard);
                if (ground != null) {
                    picture.paint(level, ground, middle, waves, ground.subtract(from));
                }
            }
        }
        return picture;
    }

    @Nullable
    private static BlockPos ground(ClientLevel level, BlockPos column, Predicate<BlockPos> hard) {
        if (!level.hasChunkAt(column)) {
            return null;
        }
        for (int dy = SEARCH_BLOCKS; dy >= -SEARCH_BLOCKS; dy--) {
            BlockPos pos = column.above(dy);
            BlockState state = level.getBlockState(pos);
            if (!state.getCollisionShape(level, pos).isEmpty()) {
                return dy < SEARCH_BLOCKS && SoftGround.isSoft(level, pos, state, hard) ? pos : null;
            }
        }
        return null;
    }

    private static double height(double x, double z, Vec3 middle, Waves waves) {
        double away = Math.hypot(x - middle.x, z - middle.z);
        if (away > (waves.front >= 0 ? Math.min(waves.front + 0.6, waves.reach) : waves.reach)) {
            return Double.NaN;
        }
        double height = 0;
        for (Source source : waves.sources) {
            double q = Math.hypot(x - source.x, z - source.z);
            if (q > BARE_BLOCKS && q < CARRY_BLOCKS * 2) {
                height += source.strength * Math.cos(2 * Math.PI * (q / RING_BLOCKS - waves.turn)) * Math.exp(-Mth.square(q / CARRY_BLOCKS));
            }
        }
        if (waves.front >= 0) {
            height += 1.5 * Math.cos(2 * Math.PI * (away - waves.front) / 0.8) * Math.exp(-Mth.square((away - waves.front) / 0.75));
        }
        double slow = waves.turn * 1.5;
        return height + waves.swell * 0.5 * (Math.sin(x * 2.1 + z * 0.9 + slow) + Math.sin(z * 2.6 - x * 1.3 + 1.1 - slow));
    }

    private void paint(ClientLevel level, BlockPos pos, Vec3 middle, Waves waves, BlockPos at) {
        // One more on each side, for the slopes.
        double[][] height = new double[PIXELS + 2][PIXELS + 2];
        boolean any = false;
        for (int i = 0; i < PIXELS + 2; i++) {
            for (int j = 0; j < PIXELS + 2; j++) {
                height[i][j] = height(pos.getX() + (i - 0.5) / PIXELS, pos.getZ() + (j - 0.5) / PIXELS, middle, waves);
                any |= Math.abs(height[i][j]) > 0.05;
            }
        }
        if (!any) {
            return;
        }
        int[][] keys = new int[PIXELS][PIXELS];
        for (int x = 0; x < PIXELS; x++) {
            for (int z = 0; z < PIXELS; z++) {
                keys[x][z] = key(height, x, z);
            }
        }
        BlockState state = level.getBlockState(pos);
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        int light = LevelRenderer.getLightColor(level, pos.above());
        for (Direction side : new Direction[] { Direction.UP, null }) {
            for (BakedQuad face : model.getQuads(state, side, RandomSource.create(state.getSeed(pos)))) {
                if (face.getDirection() == Direction.UP) {
                    int tint = face.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(state, level, pos, face.getTintIndex()) : -1;
                    paint(new Face(face), keys, at, tint, light);
                }
            }
        }
    }

    // Shift, shade, whether it is a crest, and on which side of its own picture the pixel is taken from: what makes a quad's pixels alike.
    private static int key(double[][] height, int x, int z) {
        double here = height[x + 1][z + 1];
        if (Double.isNaN(here)) {
            return NOTHING;
        }
        int shiftX = shift(height[x][z + 1], height[x + 2][z + 1]);
        int shiftZ = shift(height[x + 1][z], height[x + 1][z + 2]);
        int step = (int) Math.round(Mth.clamp(here, -2, 2) * 1.5);
        boolean crest = here > CREST_FROM;
        if (shiftX == 0 && shiftZ == 0 && step == 0) {
            return NOTHING;
        }
        int sideX = Math.floorDiv(x + shiftX, PIXELS) + 1, sideZ = Math.floorDiv(z + shiftZ, PIXELS) + 1;
        return (((((shiftX + SHIFT_MOST) * 5 + shiftZ + SHIFT_MOST) * 7 + step + STEPS) * 2 + (crest ? 1 : 0)) * 3 + sideX) * 3 + sideZ;
    }

    private static int shift(double before, double after) {
        return Double.isNaN(before) || Double.isNaN(after) ? 0 : Mth.clamp((int) Math.round((after - before) / 2 * 5), -SHIFT_MOST, SHIFT_MOST);
    }

    private void paint(Face face, int[][] keys, BlockPos at, int tint, int light) {
        boolean[][] done = new boolean[PIXELS][PIXELS];
        for (int z = face.minZ; z < face.maxZ; z++) {
            for (int x = face.minX; x < face.maxX; x++) {
                int key = keys[x][z];
                if (key == NOTHING || done[x][z]) {
                    continue;
                }
                int wide = 1;
                while (x + wide < face.maxX && keys[x + wide][z] == key && !done[x + wide][z]) {
                    wide++;
                }
                int deep = 1;
                while (z + deep < face.maxZ && alike(keys, done, key, x, wide, z + deep)) {
                    deep++;
                }
                for (int i = 0; i < wide; i++) {
                    for (int j = 0; j < deep; j++) {
                        done[x + i][z + j] = true;
                    }
                }
                add(face, key, at, tint, light, x, z, wide, deep, keys);
            }
        }
    }

    private static boolean alike(int[][] keys, boolean[][] done, int key, int x, int wide, int z) {
        for (int i = 0; i < wide; i++) {
            if (keys[x + i][z] != key || done[x + i][z]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isCrest(int key) {
        return key != NOTHING && key / 9 % 2 == 1;
    }

    private void add(Face face, int key, BlockPos at, int tint, int light, int x, int z, int wide, int deep, int[][] keys) {
        int rest = key;
        int sideZ = rest % 3 - 1;
        rest /= 3;
        int sideX = rest % 3 - 1;
        rest /= 3;
        boolean crest = rest % 2 == 1;
        rest /= 2;
        int step = rest % 7 - STEPS;
        rest /= 7;
        int shiftZ = rest % 5 - SHIFT_MOST;
        int shiftX = rest / 5 - SHIFT_MOST;

        float low = at.getY() + face.y + LIFT, y = crest ? low + CREST : low;
        float x0 = at.getX() + (float) x / PIXELS, z0 = at.getZ() + (float) z / PIXELS;
        float x1 = x0 + (float) wide / PIXELS, z1 = z0 + (float) deep / PIXELS;
        float fromX = (float) (x + shiftX - sideX * PIXELS) / PIXELS, fromZ = (float) (z + shiftZ - sideZ * PIXELS) / PIXELS;
        // A colour can only make darker; what gets lighter goes a step towards white in the overlay instead.
        int color = shaded(tint, step < 0 ? 1 + SHADE * step / STEPS : 1);
        int whiter = step <= 0 ? 0 : Math.round(SHADE * step / STEPS * 20);
        float u = face.u(fromX, fromZ), v = face.v(fromX, fromZ);
        float w = (float) wide / PIXELS, d = (float) deep / PIXELS;
        quads.add(new Quad(x0, y, z0, x1, y, z1, u, v, face.ux * w, face.vx * w, face.uz * d, face.vz * d, color, whiter, light, true));
        if (!crest) {
            return;
        }
        // Its sides, pixel by pixel, where the next one is no crest.
        for (int i = 0; i < wide; i++) {
            for (int j = 0; j < deep; j++) {
                float px = x0 + (float) i / PIXELS, pz = z0 + (float) j / PIXELS, one = 1F / PIXELS;
                float pu = face.u(fromX + (i + 0.5F) * one, fromZ + (j + 0.5F) * one), pv = face.v(fromX + (i + 0.5F) * one, fromZ + (j + 0.5F) * one);
                side(keys, x + i, z + j - 1, px, low, pz, px + one, y, pz, pu, pv, shaded(tint, SIDE_SHADES[0]), light);
                side(keys, x + i, z + j + 1, px, low, pz + one, px + one, y, pz + one, pu, pv, shaded(tint, SIDE_SHADES[0]), light);
                side(keys, x + i - 1, z + j, px, low, pz, px, y, pz + one, pu, pv, shaded(tint, SIDE_SHADES[1]), light);
                side(keys, x + i + 1, z + j, px + one, low, pz, px + one, y, pz + one, pu, pv, shaded(tint, SIDE_SHADES[1]), light);
            }
        }
    }

    private void side(int[][] keys, int nextX, int nextZ, float x0, float y0, float z0, float x1, float y1, float z1, float u, float v,
            int color, int light) {
        boolean inside = nextX >= 0 && nextX < PIXELS && nextZ >= 0 && nextZ < PIXELS;
        if (!inside || !isCrest(keys[nextX][nextZ])) {
            quads.add(new Quad(x0, y0, z0, x1, y1, z1, u, v, 0, 0, 0, 0, color, 0, light, false));
        }
    }

    private static int shaded(int tint, float by) {
        return 0xFF000000 | Math.round((tint >> 16 & 255) * by) << 16 | Math.round((tint >> 8 & 255) * by) << 8 | Math.round((tint & 255) * by);
    }

    void draw(PoseStack poseStack, VertexConsumer to, Vec3 camera) {
        poseStack.pushPose();
        poseStack.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
        PoseStack.Pose pose = poseStack.last();
        for (Quad q : quads) {
            int overlay = q.whiter | 10 << 16;
            if (q.top) {
                corner(to, pose, q, q.x0, q.y0, q.z0, q.u0, q.v0, overlay);
                corner(to, pose, q, q.x0, q.y0, q.z1, q.u0 + q.uz, q.v0 + q.vz, overlay);
                corner(to, pose, q, q.x1, q.y0, q.z1, q.u0 + q.ux + q.uz, q.v0 + q.vx + q.vz, overlay);
                corner(to, pose, q, q.x1, q.y0, q.z0, q.u0 + q.ux, q.v0 + q.vx, overlay);
            }
            else {
                corner(to, pose, q, q.x0, q.y0, q.z0, q.u0, q.v0, overlay);
                corner(to, pose, q, q.x1, q.y0, q.z1, q.u0, q.v0, overlay);
                corner(to, pose, q, q.x1, q.y1, q.z1, q.u0, q.v0, overlay);
                corner(to, pose, q, q.x0, q.y1, q.z0, q.u0, q.v0, overlay);
            }
        }
        poseStack.popPose();
    }

    // All of it takes the light of the ground, so all of it has the ground's normal.
    private static void corner(VertexConsumer to, PoseStack.Pose pose, Quad q, float x, float y, float z, float u, float v, int overlay) {
        to.addVertex(pose, x, y, z).setColor(q.color).setUv(u, v).setOverlay(overlay).setLight(q.light).setNormal(pose, 0, 1, 0);
    }

    /** An upper face of a block's model: how high, how large, and where in its picture a place on it is. Models turn their pictures. */
    private static final class Face {
        private static final int STRIDE = 8;
        final int minX, minZ, maxX, maxZ;
        final float y, u0, v0, ux, vx, uz, vz;

        Face(BakedQuad quad) {
            int[] data = quad.getVertices();
            float x0 = at(data, 0, 0), z0 = at(data, 0, 2), u = at(data, 0, 4), v = at(data, 0, 5);
            float ax = at(data, 1, 0) - x0, az = at(data, 1, 2) - z0, bx = at(data, 3, 0) - x0, bz = at(data, 3, 2) - z0;
            float au = at(data, 1, 4) - u, av = at(data, 1, 5) - v, bu = at(data, 3, 4) - u, bv = at(data, 3, 5) - v;
            float area = ax * bz - az * bx;
            boolean flat = Math.abs(area) > 1.0E-4F;
            ux = flat ? (au * bz - bu * az) / area : 0;
            uz = flat ? (bu * ax - au * bx) / area : 0;
            vx = flat ? (av * bz - bv * az) / area : 0;
            vz = flat ? (bv * ax - av * bx) / area : 0;
            u0 = u - ux * x0 - uz * z0;
            v0 = v - vx * x0 - vz * z0;
            y = at(data, 0, 1);
            minX = pixel(Math.min(x0, Math.min(x0 + ax, x0 + bx)));
            minZ = pixel(Math.min(z0, Math.min(z0 + az, z0 + bz)));
            maxX = flat ? pixel(Math.max(x0, Math.max(x0 + ax, x0 + bx))) : minX;
            maxZ = pixel(Math.max(z0, Math.max(z0 + az, z0 + bz)));
        }

        private static float at(int[] data, int vertex, int field) {
            return Float.intBitsToFloat(data[vertex * STRIDE + field]);
        }

        private static int pixel(float place) {
            return Mth.clamp(Math.round(place * PIXELS), 0, PIXELS);
        }

        float u(float x, float z) {
            return u0 + ux * x + uz * z;
        }

        float v(float x, float z) {
            return v0 + vx * x + vz * z;
        }
    }
}
