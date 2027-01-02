package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.oasis.client.GroundWaves.Cells;
import rotp.addons.oasis.client.GroundWaves.Relief;
import rotp.addons.oasis.client.GroundWaves.Swell;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.api.client.render.ClientRenderCompatibility;

/**
 * A piece of soft ground as it looks for a moment: the upper faces of its blocks once more in their own pixels. The slow swell makes
 * all of them a little lighter or darker, evenly from place to place, so few large quads do for it. Over it rings shift pixels by one
 * or two, lighter or darker in steps; where a wave is highest it stands one pixel proud. Equal neighbours in a ring are one quad.
 */
final class GroundPicture {
    static final int PIXELS = 16;

    /** How it is painted. */
    enum Detail {
        FINE(1, 0.004F),
        /** For far away: cells of two by two pixels, and a little higher, for the depth of the picture is coarser there too. */
        COARSE(2, 0.012F),
        /** Above another picture of the same ground. */
        OVER(1, 0.008F);

        final int pixels;
        final float liftBlocks;

        Detail(int pixels, float liftBlocks) {
            this.pixels = pixels;
            this.liftBlocks = liftBlocks;
        }
    }

    private static final int SEARCH_BLOCKS = 3;
    private static final int SHIFT_MOST = 2;
    private static final int STEPS = 3;
    private static final float SHADE = 0.24F;
    private static final float PIXEL = 1F / PIXELS;
    /** A face of one pixel reaches this far from its middle in the picture: were its corners all in one place, it would be black with Iris. */
    private static final float IN_PIXEL = PIXEL / 4;
    private static final double CREST_FROM = 1;
    private static final float[] SIDE_SHADES = { 0.8F, 0.68F };
    /** What churned ground leaves of the red, green and blue of its own colour. */
    private static final float[] MUD = { 0.76F, 0.62F, 0.48F };
    private static final float BUBBLE_LIT = 0.12F;
    private static final float BUBBLE_SHADED = 0.92F;
    /** Of the overlay's steps towards white: each is a twentieth. */
    private static final int WHITE_STEPS = 20;
    private static final int NO_OVERLAY_V = 10;
    private static final int NOTHING = -1;
    /** How much lighter or darker the ground is where the swell is 1 high or deep. */
    private static final float SWELL_SHADE = 0.17F;
    /** How far below it a picture lies that cannot get lighter, or only its hollows would be seen. */
    private static final float SWELL_SINKS = 0.3F;
    /** The swell is painted below everything else in the ground, at this share of its height. */
    private static final float SWELL_LIFT = 0.5F;
    /** Where the game's {@link LightTexture} registers its picture. */
    private static final ResourceLocation LIGHT_MAP = ResourceLocation.withDefaultNamespace("dynamic/light_map_1");

    /** The corners of many quads, four to each, worked out as they are painted: a frame has nothing left to do but to write them. */
    private static final class Corners {
        private static final int PLACE = 5;
        private static final int LOOK = 3;
        private static final int QUAD = 4;
        /** x, y and z from the picture's origin, u and v. */
        private float[] places = new float[64 * QUAD * PLACE];
        /** Colour, overlay and light. */
        private int[] looks = new int[64 * QUAD * LOOK];
        private int many;

        void add(float x, float y, float z, float u, float v, int color, int overlay, Light light) {
            int p = many * PLACE, l = many * LOOK;
            if (p == places.length) {
                places = Arrays.copyOf(places, p * 2);
                looks = Arrays.copyOf(looks, l * 2);
            }
            places[p] = x;
            places[p + 1] = y;
            places[p + 2] = z;
            places[p + 3] = u;
            places[p + 4] = v;
            looks[l] = light.on(color);
            looks[l + 1] = overlay;
            looks[l + 2] = light.level;
            many++;
        }

        /** @param facing which way all of them look; those that look away from the eye are behind others and are left out */
        void write(VertexConsumer to, PoseStack.Pose pose, Direction facing, float eyeX, float eyeZ) {
            // All of it takes the light of the ground, so all of it has the ground's normal.
            Vector3f normal = pose.transformNormal(0, 1, 0, new Vector3f());
            Matrix4f by = pose.pose();
            float xx = by.m00(), xy = by.m01(), xz = by.m02(), yx = by.m10(), yy = by.m11(), yz = by.m12();
            float zx = by.m20(), zy = by.m21(), zz = by.m22(), ox = by.m30(), oy = by.m31(), oz = by.m32();
            for (int i = 0; i < many; i++) {
                int p = i * PLACE, l = i * LOOK;
                float x = places[p], y = places[p + 1], z = places[p + 2];
                if (i % QUAD == 0 && facing != Direction.UP && (eyeX - x) * facing.getStepX() + (eyeZ - z) * facing.getStepZ() <= 0) {
                    i += QUAD - 1;
                    continue;
                }
                to.addVertex(xx * x + yx * y + zx * z + ox, xy * x + yy * y + zy * z + oy, xz * x + yz * y + zz * z + oz, looks[l],
                        places[p + 3], places[p + 4], looks[l + 1], looks[l + 2], normal.x, normal.y, normal.z);
            }
        }
    }

    /**
     * The light of a corner.
     *
     * @param level as the game packs it
     * @param red what is left of the red of what lies in it, and so on
     */
    private record Light(int level, float red, float green, float blue) {
        static Light plain(int level) {
            return new Light(level, 1, 1, 1);
        }

        int on(int color) {
            return red == 1 && green == 1 && blue == 1 ? color : 0xFF000000 | shadedPart(color >> 16 & 255, red) << 16
                    | shadedPart(color >> 8 & 255, green) << 8 | shadedPart(color & 255, blue);
        }
    }

    /** What is above a block next to the ground, for the light and the shade in the corners. */
    private record Air(int light, float open, boolean shut) {}

    /** What the cells of a quad have in common. {@code sideX}, {@code sideZ}: on which side of its own picture a cell is taken from. */
    private record Cell(int shiftX, int shiftZ, int step, boolean crest, int sideX, int sideZ, int mud) {
        int packed() {
            return shiftX + SHIFT_MOST | shiftZ + SHIFT_MOST << 3 | step + STEPS << 6 | (crest ? 1 : 0) << 9 | sideX + 1 << 10
                    | sideZ + 1 << 12 | mud << 14;
        }

        static Cell of(int packed) {
            return new Cell((packed & 7) - SHIFT_MOST, (packed >> 3 & 7) - SHIFT_MOST, (packed >> 6 & 7) - STEPS, isCrest(packed),
                    (packed >> 10 & 3) - 1, (packed >> 12 & 3) - 1, packed >> 14);
        }

        static boolean isCrest(int packed) {
            return packed != NOTHING && (packed >> 9 & 1) == 1;
        }
    }

    private final BlockPos origin;
    private final Detail detail;
    /** Cells to a side of a block. */
    private final int cells;
    private final Map<Direction, Corners> quads = new EnumMap<>(Direction.class);
    private final Long2ObjectMap<Air> around = new Long2ObjectOpenHashMap<>();
    /** The game's light map of now, one pixel for each level of block light (x) and sky light (y); null if the land is not lit by it. */
    @Nullable
    private final NativeImage lightMap;
    /** Most corners have the light of the one before. */
    private int lastLevel;
    @Nullable
    private Light last;

    private GroundPicture(BlockPos origin, Detail detail, @Nullable NativeImage lightMap) {
        this.origin = origin;
        this.detail = detail;
        this.lightMap = lightMap;
        cells = PIXELS / detail.pixels;
    }

    /**
     * @param ground the blocks that are seen from above
     * @param bubblesAt the game time if there are to be bubbles in it, else below 0
     */
    static GroundPicture of(ClientLevel level, BlockPos origin, List<BlockPos> ground, GroundWaves waves, Detail detail, long bubblesAt) {
        GroundPicture picture = new GroundPicture(origin, detail, lightMap());
        for (BlockPos pos : ground) {
            GroundBubble bubble = bubblesAt < 0 || !waves.hasPassed(pos.getX() + 0.5, pos.getZ() + 0.5) ? null : GroundBubble.in(pos, bubblesAt);
            picture.paint(level, pos, waves.in(pos, picture.cells), bubble);
        }
        picture.around.clear();
        return picture;
    }

    /** The soft ground in a round about a place, at most {@value #SEARCH_BLOCKS} blocks above or below it. */
    static List<BlockPos> round(ClientLevel level, BlockPos middle, double radius, Predicate<BlockPos> hard) {
        List<BlockPos> found = new ArrayList<>();
        int blocks = Mth.ceil(radius) + 1;
        for (int dx = -blocks; dx <= blocks; dx++) {
            for (int dz = -blocks; dz <= blocks; dz++) {
                BlockPos ground = Math.hypot(dx, dz) > radius + 1.5 ? null : ground(level, middle.offset(dx, 0, dz), hard);
                if (ground != null) {
                    found.add(ground);
                }
            }
        }
        return found;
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

    private void paint(ClientLevel level, BlockPos pos, @Nullable Relief relief, @Nullable GroundBubble bubble) {
        if (relief == null && bubble == null) {
            return;
        }
        int[][] keys = relief == null || relief.rings() == null ? null : keys(relief.rings());
        BlockState state = level.getBlockState(pos);
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        // The swell covers the whole face and nothing here is blended, so ice and glass would no longer be seen through.
        Swell swell = relief == null || model.getRenderTypes(state, RandomSource.create(state.getSeed(pos)), ModelData.EMPTY)
                .contains(RenderType.translucent()) ? null : relief.swell();
        int above = LevelRenderer.getLightColor(level, state, pos.above());
        Light light = swell == null ? Light.plain(above) : asOnLand(above);
        for (Direction side : new Direction[] { Direction.UP, null }) {
            for (BakedQuad quad : model.getQuads(state, side, RandomSource.create(state.getSeed(pos)))) {
                if (quad.getDirection() == Direction.UP) {
                    int tint = quad.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(state, level, pos, quad.getTintIndex()) : -1;
                    Face face = new Face(quad);
                    BlockPos at = pos.subtract(origin);
                    if (swell != null) {
                        boolean smooth = Minecraft.useAmbientOcclusion() && model.useAmbientOcclusion() && state.getLightEmission(level, pos) == 0
                                && face.y == 1;
                        roll(face, swell, at, tint, smooth ? sky(level, pos.above()) : Sky.even(above, level.getShade(Direction.UP, true)));
                    }
                    if (keys != null) {
                        paint(face, keys, swell, at, tint, light);
                    }
                    if (bubble != null) {
                        blow(face, bubble, at, tint, light);
                    }
                }
            }
        }
    }

    // ---- the light of the land

    @Nullable
    private static NativeImage lightMap() {
        if (ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
            return null;
        }
        return Minecraft.getInstance().getTextureManager().getTexture(LIGHT_MAP, null) instanceof DynamicTexture texture ? texture.getPixels() : null;
    }

    /**
     * The land's shader reads the light map half a level lower, between two of its pixels, and the one this is drawn with reads one
     * whole pixel. So a corner is given the next whole level, and its colour what makes up for the difference.
     */
    private Light asOnLand(int level) {
        if (lightMap == null) {
            return Light.plain(level);
        }
        if (last == null || lastLevel != level) {
            float block = landLevel(level & 255), sky = landLevel(level >> 16 & 255);
            int upBlock = Mth.ceil(block), upSky = Mth.ceil(sky);
            last = new Light(LightTexture.pack(upBlock, upSky), left(block, sky, upBlock, upSky, 0), left(block, sky, upBlock, upSky, 8),
                    left(block, sky, upBlock, upSky, 16));
            lastLevel = level;
        }
        return last;
    }

    private static float landLevel(int light) {
        return Mth.clamp(light / 16F - 0.5F, 0, 15);
    }

    /** @param shift of the colour in the light map's pixels, where red is the lowest */
    private float left(float block, float sky, int upBlock, int upSky, int shift) {
        int lowBlock = (int) block, lowSky = (int) sky;
        double land = Mth.lerp2(block - lowBlock, sky - lowSky, light(lowBlock, lowSky, shift), light(upBlock, lowSky, shift),
                light(lowBlock, upSky, shift), light(upBlock, upSky, shift));
        return (float) (land / Math.max(light(upBlock, upSky, shift), 1));
    }

    private int light(int block, int sky, int shift) {
        return lightMap.getPixelRGBA(block, sky) >> shift & 255;
    }

    // ---- the swell

    /** The light and the shade the game gives the upper face of a full block, at its corners: 0, 0; 0, 1; 1, 1; 1, 0. */
    private record Sky(int[] light, float[] open) {
        static Sky even(int light, float open) {
            return new Sky(new int[] { light, light, light, light }, new float[] { open, open, open, open });
        }

        // As the two triangles of that face have it in between.
        private static float between(float a, float b, float c, float d, float x, float z) {
            return z > x ? a + z * (b - a) + x * (c - b) : a + x * (d - a) + z * (c - d);
        }

        float open(float x, float z) {
            return between(open[0], open[1], open[2], open[3], x, z);
        }

        int light(float x, float z) {
            return light(x, z, 16) << 16 | light(x, z, 0);
        }

        private int light(float x, float z, int shift) {
            return Math.round(between(light[0] >> shift & 255, light[1] >> shift & 255, light[2] >> shift & 255, light[3] >> shift & 255, x, z));
        }
    }

    /** @param above the place above the block */
    private Sky sky(ClientLevel level, BlockPos above) {
        Sky sky = Sky.even(0, level.getShade(Direction.UP, true));
        Air here = air(level, above);
        for (int i = 0; i < 4; i++) {
            int x = i < 2 ? -1 : 1, z = i == 1 || i == 2 ? 1 : -1;
            Air one = air(level, above.offset(x, 0, 0)), other = air(level, above.offset(0, 0, z));
            Air aslant = one.shut && other.shut ? one : air(level, above.offset(x, 0, z));
            sky.light[i] = lit(one, here) + lit(other, here) + lit(aslant, here) + here.light >> 2 & 0xFF00FF;
            sky.open[i] *= (one.open + other.open + aslant.open + here.open) / 4;
        }
        return sky;
    }

    private static int lit(Air air, Air orElse) {
        return air.light == 0 ? orElse.light : air.light;
    }

    private Air air(ClientLevel level, BlockPos pos) {
        Air air = around.get(pos.asLong());
        if (air == null) {
            BlockState state = level.getBlockState(pos);
            air = new Air(LevelRenderer.getLightColor(level, state, pos), state.getShadeBrightness(level, pos),
                    state.isViewBlocking(level, pos) && state.getLightBlock(level, pos) > 0);
            around.put(pos.asLong(), air);
        }
        return air;
    }

    private void roll(Face face, Swell swell, BlockPos at, int tint, Sky sky) {
        int wide = PIXELS / swell.patches();
        float y = at.getY() + face.y + detail.liftBlocks * SWELL_LIFT;
        for (int i = 0; i < swell.patches(); i++) {
            for (int j = 0; j < swell.patches(); j++) {
                float x0 = Math.max(face.minX, i * wide) * PIXEL, x1 = Math.min(face.maxX, (i + 1) * wide) * PIXEL;
                float z0 = Math.max(face.minZ, j * wide) * PIXEL, z1 = Math.min(face.maxZ, (j + 1) * wide) * PIXEL;
                if (x0 < x1 && z0 < z1) {
                    roll(face, swell, at, y, x0, z0, tint, sky);
                    roll(face, swell, at, y, x0, z1, tint, sky);
                    roll(face, swell, at, y, x1, z1, tint, sky);
                    roll(face, swell, at, y, x1, z0, tint, sky);
                }
            }
        }
    }

    private void roll(Face face, Swell swell, BlockPos at, float y, float x, float z, int tint, Sky sky) {
        of(Direction.UP).add(at.getX() + x, y, at.getZ() + z, face.u(x, z), face.v(x, z), shaded(tint, tone(swell, tint, x, z) * sky.open(x, z)),
                overlay(0), asOnLand(sky.light(x, z)));
    }

    /** What the swell makes of a colour. A tint has room to get lighter in itself, what has none lies a little darker as a whole. */
    private static float tone(@Nullable Swell swell, int tint, float x, float z) {
        if (swell == null) {
            return 1;
        }
        float room = 255F / Math.max(Math.max(tint >> 16 & 255, tint >> 8 & 255), tint & 255) - 1;
        float sinks = SWELL_SINKS * Math.max(1 - room / SWELL_SHADE, 0);
        return 1 + Math.min(SWELL_SHADE * (swell.height(x, z) - sinks * swell.strength(x, z)), room);
    }

    // ---- the rings and the mud

    private int[][] keys(Cells rings) {
        int[][] keys = new int[cells][cells];
        for (int x = 0; x < cells; x++) {
            for (int z = 0; z < cells; z++) {
                keys[x][z] = key(rings, x, z);
            }
        }
        return keys;
    }

    private int key(Cells rings, int x, int z) {
        double[][] height = rings.height();
        double here = height[x + 1][z + 1];
        if (Double.isNaN(here)) {
            return NOTHING;
        }
        int shiftX = shift(height[x][z + 1], height[x + 2][z + 1]);
        int shiftZ = shift(height[x + 1][z], height[x + 1][z + 2]);
        int step = (int) Math.round(Mth.clamp(here, -2, 2) * 1.5);
        int mud = rings.mud()[x][z];
        if (shiftX == 0 && shiftZ == 0 && step == 0 && mud == 0) {
            return NOTHING;
        }
        return new Cell(shiftX, shiftZ, step, here > CREST_FROM, Math.floorDiv(x * detail.pixels + shiftX, PIXELS),
                Math.floorDiv(z * detail.pixels + shiftZ, PIXELS), mud).packed();
    }

    // Whole cells only, or a cell at the edge would be taken from two sides of its picture.
    private int shift(double before, double after) {
        if (Double.isNaN(before) || Double.isNaN(after)) {
            return 0;
        }
        double slope = (after - before) / 2 / detail.pixels;
        return Mth.clamp((int) Math.round(slope * 5 / detail.pixels) * detail.pixels, -SHIFT_MOST, SHIFT_MOST);
    }

    private void paint(Face face, int[][] keys, @Nullable Swell swell, BlockPos at, int tint, Light light) {
        boolean[][] done = new boolean[cells][cells];
        int minX = Mth.positiveCeilDiv(face.minX, detail.pixels), maxX = face.maxX / detail.pixels;
        int minZ = Mth.positiveCeilDiv(face.minZ, detail.pixels), maxZ = face.maxZ / detail.pixels;
        for (int z = minZ; z < maxZ; z++) {
            for (int x = minX; x < maxX; x++) {
                int key = keys[x][z];
                if (key == NOTHING || done[x][z]) {
                    continue;
                }
                int wide = 1;
                while (x + wide < maxX && keys[x + wide][z] == key && !done[x + wide][z]) {
                    wide++;
                }
                int deep = 1;
                while (z + deep < maxZ && alike(keys, done, key, x, wide, z + deep)) {
                    deep++;
                }
                for (int i = 0; i < wide; i++) {
                    for (int j = 0; j < deep; j++) {
                        done[x + i][z + j] = true;
                    }
                }
                add(face, Cell.of(key), swell, at, tint, light, x, z, wide, deep, keys);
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

    private void add(Face face, Cell cell, @Nullable Swell swell, BlockPos at, int tint, Light light, int x, int z, int wide, int deep, int[][] keys) {
        float one = detail.pixels * PIXEL;
        float low = at.getY() + face.y + detail.liftBlocks, y = cell.crest ? low + PIXEL : low;
        float x0 = at.getX() + x * one, z0 = at.getZ() + z * one;
        float x1 = x0 + wide * one, z1 = z0 + deep * one;
        float fromX = x * one + (cell.shiftX - cell.sideX * PIXELS) * PIXEL, fromZ = z * one + (cell.shiftZ - cell.sideZ * PIXELS) * PIXEL;
        int ground = muddy(tint, cell.mud);
        // A colour can only make darker; what gets lighter goes a step towards white in the overlay instead.
        float darker = cell.step < 0 ? 1 + SHADE * cell.step / STEPS : 1;
        int overlay = overlay(cell.step <= 0 ? 0 : Math.round(SHADE * cell.step / STEPS * WHITE_STEPS));
        Corners tops = of(Direction.UP);
        for (int i = 0; i < 4; i++) {
            float dx = i < 2 ? 0 : wide * one, dz = i == 1 || i == 2 ? deep * one : 0;
            tops.add(x0 + dx, y, z0 + dz, face.u(fromX + dx, fromZ + dz), face.v(fromX + dx, fromZ + dz),
                    shaded(ground, darker * tone(swell, tint, x * one + dx, z * one + dz)), overlay, light);
        }
        if (!cell.crest) {
            return;
        }
        // Its sides, along each edge as far as the next cells are no crests; each pixel of them is that of the ground behind it.
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            boolean alongX = facing.getAxis() == Direction.Axis.Z;
            int edgeX = facing == Direction.EAST ? wide - 1 : 0, edgeZ = facing == Direction.SOUTH ? deep - 1 : 0;
            int length = alongX ? wide : deep;
            for (int from = 0, to; from < length; from = to + 1) {
                to = from;
                while (to < length && !isCrest(keys, x + (alongX ? to : edgeX) + facing.getStepX(), z + (alongX ? edgeZ : to) + facing.getStepZ())) {
                    to++;
                }
                if (to > from) {
                    float dx0 = (alongX ? from : edgeX) * one, dz0 = (alongX ? edgeZ : from) * one;
                    float dx1 = alongX ? to * one : dx0, dz1 = alongX ? dz0 : to * one;
                    float outX = facing == Direction.EAST ? one : 0, outZ = facing == Direction.SOUTH ? one : 0;
                    float inX = fromX + (alongX ? 0 : PIXEL / 2), inZ = fromZ + (alongX ? PIXEL / 2 : 0);
                    side(face, facing, x0 + dx0 + outX, low, z0 + dz0 + outZ, x0 + dx1 + outX, y, z0 + dz1 + outZ,
                            inX + dx0, inZ + dz0, inX + dx1, inZ + dz1, ground, light);
                }
            }
        }
    }

    private boolean isCrest(int[][] keys, int x, int z) {
        return x >= 0 && x < cells && z >= 0 && z < cells && Cell.isCrest(keys[x][z]);
    }

    private Corners of(Direction facing) {
        return quads.computeIfAbsent(facing, way -> new Corners());
    }

    /**
     * An upright side from (x0, z0) to (x1, z1).
     *
     * @param ofX0 where in the ground's picture its pixels are taken from, along the middle of a row of them, as the rest of these
     */
    private void side(Face face, Direction facing, float x0, float y0, float z0, float x1, float y1, float z1, float ofX0, float ofZ0, float ofX1,
            float ofZ1, int ground, Light light) {
        if (facing == Direction.NORTH || facing == Direction.EAST) {
            // Iris takes the normal from the order of the corners, so each side is wound to look outward.
            float x = x0, z = z0, ofX = ofX0, ofZ = ofZ0;
            x0 = x1;
            z0 = z1;
            ofX0 = ofX1;
            ofZ0 = ofZ1;
            x1 = x;
            z1 = z;
            ofX1 = ofX;
            ofZ1 = ofZ;
        }
        int color = shaded(ground, SIDE_SHADES[facing.getAxis() == Direction.Axis.Z ? 0 : 1]);
        float outX = facing.getStepX() * IN_PIXEL, outZ = facing.getStepZ() * IN_PIXEL;
        Corners sides = of(facing);
        sides.add(x0, y0, z0, face.u(ofX0 + outX, ofZ0 + outZ), face.v(ofX0 + outX, ofZ0 + outZ), color, overlay(0), light);
        sides.add(x1, y0, z1, face.u(ofX1 + outX, ofZ1 + outZ), face.v(ofX1 + outX, ofZ1 + outZ), color, overlay(0), light);
        sides.add(x1, y1, z1, face.u(ofX1 - outX, ofZ1 - outZ), face.v(ofX1 - outX, ofZ1 - outZ), color, overlay(0), light);
        sides.add(x0, y1, z0, face.u(ofX0 - outX, ofZ0 - outZ), face.v(ofX0 - outX, ofZ0 - outZ), color, overlay(0), light);
    }

    /** @param whiter how many steps towards white */
    private static int overlay(int whiter) {
        return whiter | NO_OVERLAY_V << 16;
    }

    // ---- bubbles

    // Always in whole pixels, as fine as the ground's own picture, however coarse the waves are.
    private void blow(Face face, GroundBubble bubble, BlockPos at, int tint, Light light) {
        int reach = Mth.ceil(bubble.radius()) + 1;
        float low = at.getY() + face.y + detail.liftBlocks;
        for (int x = Math.max(face.minX, bubble.x() - reach); x < Math.min(face.maxX, bubble.x() + reach + 1); x++) {
            for (int z = Math.max(face.minZ, bubble.z() - reach); z < Math.min(face.maxZ, bubble.z() + reach + 1); z++) {
                int height = bubble.height(x, z);
                if (height == 0) {
                    continue;
                }
                boolean lit = bubble.isLitSide(x, z);
                float x0 = at.getX() + x * PIXEL, z0 = at.getZ() + z * PIXEL, x1 = x0 + PIXEL, z1 = z0 + PIXEL, y = low + height * PIXEL;
                float ofX = (x + 0.5F) * PIXEL, ofZ = (z + 0.5F) * PIXEL;
                int color = shaded(tint, lit ? 1 : BUBBLE_SHADED), overlay = overlay(lit ? Math.round(BUBBLE_LIT * WHITE_STEPS) : 0);
                Corners tops = of(Direction.UP);
                tops.add(x0, y, z0, face.u(ofX - IN_PIXEL, ofZ - IN_PIXEL), face.v(ofX - IN_PIXEL, ofZ - IN_PIXEL), color, overlay, light);
                tops.add(x0, y, z1, face.u(ofX - IN_PIXEL, ofZ + IN_PIXEL), face.v(ofX - IN_PIXEL, ofZ + IN_PIXEL), color, overlay, light);
                tops.add(x1, y, z1, face.u(ofX + IN_PIXEL, ofZ + IN_PIXEL), face.v(ofX + IN_PIXEL, ofZ + IN_PIXEL), color, overlay, light);
                tops.add(x1, y, z0, face.u(ofX + IN_PIXEL, ofZ - IN_PIXEL), face.v(ofX + IN_PIXEL, ofZ - IN_PIXEL), color, overlay, light);
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    int next = bubble.height(x + facing.getStepX(), z + facing.getStepZ());
                    if (next < height) {
                        float sideX = facing == Direction.EAST ? x1 : x0, sideZ = facing == Direction.SOUTH ? z1 : z0;
                        boolean alongX = facing.getAxis() == Direction.Axis.Z;
                        float inX = alongX ? IN_PIXEL : 0, inZ = alongX ? 0 : IN_PIXEL;
                        side(face, facing, sideX, low + next * PIXEL, sideZ, alongX ? x1 : sideX, low + height * PIXEL, alongX ? sideZ : z1,
                                ofX - inX, ofZ - inZ, ofX + inX, ofZ + inZ, tint, light);
                    }
                }
            }
        }
    }

    // ---- colours

    private static int muddy(int tint, int mud) {
        if (mud == 0) {
            return tint;
        }
        float share = (float) mud / GroundWaves.MUD_STEPS;
        return Math.round(Mth.lerp(share, tint >> 16 & 255, 255 * MUD[0])) << 16
                | Math.round(Mth.lerp(share, tint >> 8 & 255, 255 * MUD[1])) << 8 | Math.round(Mth.lerp(share, tint & 255, 255 * MUD[2]));
    }

    private static int shaded(int tint, float by) {
        return 0xFF000000 | shadedPart(tint >> 16 & 255, by) << 16 | shadedPart(tint >> 8 & 255, by) << 8 | shadedPart(tint & 255, by);
    }

    private static int shadedPart(int part, float by) {
        return Math.min(Math.round(part * by), 255);
    }

    void draw(PoseStack poseStack, VertexConsumer to, Vec3 camera) {
        poseStack.pushPose();
        poseStack.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
        quads.forEach((facing, corners) -> corners.write(to, poseStack.last(), facing, (float) (camera.x - origin.getX()), (float) (camera.z - origin.getZ())));
        poseStack.popPose();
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
