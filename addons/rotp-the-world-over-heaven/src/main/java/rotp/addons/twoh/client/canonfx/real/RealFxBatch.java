package rotp.addons.twoh.client.canonfx.real;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Everything the realistic FX draw in one frame (CANON-FX.md 12.3), in camera-relative world space: lines of light,
 * smoke and glowing sprites, distortion, marks on the surfaces, point lights, and the effects' own passes; with the
 * frame rectangle all of it covers and, per effect, its rectangle and distance for the pack's depth of field. Pure: the
 * effects fill it through {@link RealFxFrame}, the offline harness fills it directly.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxBatch {
    /** The layers an effect's own pass may draw into, and how each one mixes. */
    public enum Layer {
        /**
         * Straight into the frame before anything else of the pass (the frame's copy then holds it), mixed by the
         * pass's own blend (MIX by default): what belongs to the scene, as a rift's opening over a pack's final image.
         */
        FRAME,
        /** Free light (frame size, added). */
        EMISSION,
        /** Light given off by the scene's surfaces (frame size, added; under the volumes). */
        SURFACE,
        /** Smoke, dust, mist (volume size, premultiplied, drawn far to near with the smoke sprites). */
        VOLUME,
        /** Offsets of the frame in frame pixels (x right, y up) and scorch in the third channel (volume size, added). */
        DISTORT
    }

    /**
     * An effect's own pass: a full-target pass over the frame rectangle of its world box, or (instances not null) its
     * instances drawn as four-corner strips; blend null for the layer's own.
     */
    public record Pass(Layer layer, String program, float distance, float[] rect,
                       @Nullable RealFxInstances instances, @Nullable RealFxGl.Blend blend,
                       Consumer<RealFxProgram> uniforms) {}

    public static final int SPRITE_SMOKE = 0;
    public static final int SPRITE_FLAKE = 1;
    public static final int SPRITE_GLOW = 2;
    public static final int SPRITE_GLOW_FLAKE = 3;
    public static final int SPRITE_BALL = 4;
    /** How far a glowing point's halo reaches, in its radii (sprite.vsh, sprite_glow.fsh). */
    public static final float GLOW_REACH = 4.0F;
    public static final int DISTORT_RING = 0;
    public static final int DISTORT_BOX = 1;
    public static final int DECAL_GLOW = 0;
    public static final int DECAL_EMBERS = 1;
    public static final int DECAL_SCORCH = 2;
    public static final int LIGHT_FLOATS = 8;

    final RealFxInstances lines = new RealFxInstances(4, 4, 4, 3, 3);
    final RealFxInstances smoke = new RealFxInstances(4, 4, 4, 4);
    final RealFxInstances glows = new RealFxInstances(4, 4, 4, 4);
    final RealFxInstances distortions = new RealFxInstances(4, 4, 4, 4, 4, 4);
    final RealFxInstances surfaceDecals = new RealFxInstances(4, 4, 4, 4, 4);
    final RealFxInstances scorches = new RealFxInstances(4, 4, 4, 4, 4);
    final RealFxInstances dofRects = new RealFxInstances(4, 1);
    final List<Pass> passes = new ArrayList<>();
    float[] lights = new float[16 * LIGHT_FLOATS];
    int lightCount;

    @Nullable private RealFxView view;
    private final float[] box = new float[4];
    private final float[] group = new float[4];
    private double groupDistance;
    private int groupWeight;

    public void begin(RealFxView view) {
        clear();
        this.view = view;
    }

    /** Empty, and nothing of the last frame's kept: the passes hold on to what they draw, its entities and level with it. */
    void clear() {
        view = null;
        lines.clear();
        smoke.clear();
        glows.clear();
        distortions.clear();
        surfaceDecals.clear();
        scorches.clear();
        dofRects.clear();
        passes.clear();
        lightCount = 0;
        reset(box);
        reset(group);
        groupDistance = 0;
        groupWeight = 0;
    }

    /** The shared buffers go from the GPU; the next frame that draws makes them anew. What is collected stays. Render thread. */
    void close() {
        lines.close();
        smoke.close();
        glows.close();
        distortions.close();
        surfaceDecals.close();
        scorches.close();
        dofRects.close();
    }

    public RealFxView view() {
        if (view == null) {
            throw new IllegalStateException("the batch has not begun");
        }
        return view;
    }

    private static void reset(float[] r) {
        r[0] = Float.MAX_VALUE;
        r[1] = Float.MAX_VALUE;
        r[2] = -Float.MAX_VALUE;
        r[3] = -Float.MAX_VALUE;
    }

    private void extend(@Nullable float[] r, float x, float y, float z) {
        if (r == null) {
            return;
        }
        for (float[] into : new float[][] {box, group}) {
            into[0] = Math.min(into[0], r[0]);
            into[1] = Math.min(into[1], r[1]);
            into[2] = Math.max(into[2], r[2]);
            into[3] = Math.max(into[3], r[3]);
        }
        groupDistance += Math.sqrt(x * x + y * y + z * z);
        groupWeight++;
    }

    private void sphere(float x, float y, float z, float r) {
        extend(view().sphereRect(x, y, z, r), x, y, z);
    }

    /** The frame rectangle everything covers (x0, y0, x1, y1), or null for nothing. */
    @Nullable
    public float[] box() {
        return box[2] < box[0] ? null : box.clone();
    }

    /** An effect starts adding (for its depth-of-field distance). */
    public void beginGroup() {
        reset(group);
        groupDistance = 0;
        groupWeight = 0;
    }

    /** An effect is done: its rectangle and mean distance go to the depth of field's map. */
    public void endGroup() {
        if (groupWeight > 0 && group[2] >= group[0]) {
            dofRects.add(group[0], group[1], group[2], group[3], (float) (groupDistance / groupWeight));
        }
    }

    /** How many of the items' own steps in this layer use one of these programs. */
    public int passes(Layer layer, List<String> programs) {
        int n = 0;
        for (Pass p : passes) {
            if (p.layer() == layer && programs.contains(p.program())) {
                n++;
            }
        }
        return n;
    }

    public boolean isEmpty() {
        return lines.isEmpty() && smoke.isEmpty() && glows.isEmpty() && distortions.isEmpty() && surfaceDecals.isEmpty()
                && scorches.isEmpty() && passes.isEmpty() && lightCount == 0;
    }

    // ---- lines of light ----

    /** The white-hot core of a segment: rgb x intensity, width (blocks); intensities i0 at A, i1 at B. */
    public void lineCore(float ax, float ay, float az, float i0, float bx, float by, float bz, float i1, float r, float g,
                         float b, float width) {
        lines.add(ax, ay, az, i0, bx, by, bz, i1, width, width, 0.0F, 0.0F, r, g, b, 0.0F, 0.0F, 0.0F);
        float reach = 3.0F * Math.max(width, 0.7F * view().pixelAngle());
        sphere((ax + bx) * 0.5F, (ay + by) * 0.5F, (az + bz) * 0.5F, half(ax, ay, az, bx, by, bz) + reach);
    }

    /** The glow round a segment and its coloured medium (tint rgb, opacity); glow rgb x intensity, width (blocks). */
    public void lineGlow(float ax, float ay, float az, float i0, float bx, float by, float bz, float i1, float r, float g,
                         float b, float width, float tr, float tg, float tb, float tintAlpha) {
        lines.add(ax, ay, az, i0, bx, by, bz, i1, width, width, tintAlpha, 1.0F, r, g, b, tr, tg, tb);
        float reach = 3.0F * Math.max(width, 1.2F * view().pixelAngle());
        sphere((ax + bx) * 0.5F, (ay + by) * 0.5F, (az + bz) * 0.5F, half(ax, ay, az, bx, by, bz) + reach);
    }

    private static float half(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax;
        float dy = by - ay;
        float dz = bz - az;
        return 0.5F * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---- sprites ----

    /**
     * A sprite. kind: {@link #SPRITE_SMOKE} or {@link #SPRITE_FLAKE} (albedo, opacity; into the volume layer) or
     * {@link #SPRITE_GLOW}, {@link #SPRITE_GLOW_FLAKE} or {@link #SPRITE_BALL} (rgb x intensity, a = 1; into the emission layer). slice: the
     * puff (0-15); rot: radians; soft: blocks over which it fades into the scene; trail: world vector it smears back
     * along; lit: lit by the sky.
     */
    public void sprite(int kind, float x, float y, float z, float radius, float r, float g, float b, float a, int slice,
                       float rot, float soft, float trailX, float trailY, float trailZ, boolean lit) {
        RealFxInstances into = kind <= SPRITE_FLAKE ? smoke : glows;
        into.add(x, y, z, radius, r, g, b, a, kind, Math.floorMod(slice, RealFxTables.PUFFS), rot, soft, trailX, trailY,
                trailZ, lit ? 1.0F : 0.0F);
        float t = (float) Math.sqrt(trailX * trailX + trailY * trailY + trailZ * trailZ);
        // a glowing point's halo reaches 4 radii (sprite.vsh); the rest stay within 1.2
        sphere(x, y, z, radius * (kind == SPRITE_GLOW ? GLOW_REACH : 1.5F) + t);
    }

    // ---- distortion ----

    /**
     * The ring (distort.fsh kind 0; the smoke lane's realfx_ring): a segment from (x, y, z) along unit d for len blocks
     * with, at its end, a refracting ring in the plane normal to d (radius, width, lens strength, vapour opacity, the
     * vapour noise's offset) and, along it, a cone of turbulent air (radius spread0 + spreadPerBlock x s; a window
     * that rises over [rise0, rise1] and falls by fall over [fall0, len]; strength in pixels at 800 high; the noise at
     * world x noiseScale + noise offset). A part whose strength is 0 is off.
     */
    public void wave(float x, float y, float z, float dx, float dy, float dz, float len, float radius, float width,
                     float strength, float vapour, float vapourOffset, float spread0, float spreadPerBlock,
                     float coneStrength, float rise0, float rise1, float fall0, float fall, float ox, float oy, float oz,
                     float noiseScale) {
        distortions.add(x, y, z, DISTORT_RING, dx, dy, dz, len, radius, width, strength, vapour, rise0, rise1, fall0, fall,
                ox, oy, oz, noiseScale, spread0, spreadPerBlock, coneStrength, vapourOffset);
        float ring = strength > 0 || vapour > 0 ? radius + 3.0F * width : 0.0F;
        float cone = coneStrength > 0 ? 2.0F * (spread0 + spreadPerBlock * len) : 0.0F;
        sphere(x + dx * len * 0.5F, y + dy * len * 0.5F, z + dz * len * 0.5F, len * 0.5F + Math.max(ring, cone));
    }

    /** A refracting ring alone, centred on (x, y, z) in the plane with unit normal n (wave with no segment and no cone). */
    public void ring(float x, float y, float z, float nx, float ny, float nz, float radius, float width, float strength,
                     float vapour, float noiseOffset) {
        wave(x, y, z, nx, ny, nz, 0.0F, radius, width, strength, vapour, noiseOffset, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** Turbulent air alone along a segment (wave with no ring). */
    public void shimmer(float x, float y, float z, float dx, float dy, float dz, float len, float spread0,
                        float spreadPerBlock, float strength, float rise0, float rise1, float fall0, float fall, float ox,
                        float oy, float oz, float noiseScale) {
        wave(x, y, z, dx, dy, dz, len, 0, 1, 0, 0, 0, spread0, spreadPerBlock, strength, rise0, rise1, fall0, fall, ox, oy,
                oz, noiseScale);
    }

    /** Heat shimmer over the frame rectangle of a box (kind 1): strength in pixels at 800 high, the noise's offset. */
    public void heat(float x0, float y0, float z0, float x1, float y1, float z1, float strength, float ox, float oy,
                     float oz) {
        float[] r = view().boxRect(x0, y0, z0, x1, y1, z1);
        if (r == null) {
            return;
        }
        distortions.add(x0, y0, z0, DISTORT_BOX, x1, y1, z1, 0, strength, 0, 0, 0, 0, 0, 0, 0, ox, oy, oz, 0, 0, 0, 0, 0);
        extend(r, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F, (z0 + z1) * 0.5F);
    }

    // ---- marks on the surfaces ----

    /**
     * A glow given off by the surfaces round (x, y, z) within the bound and the height tolerance: three Gaussians
     * (rgb x intensity and radius each, 12 floats), times amount.
     */
    public void surfaceGlow(float x, float y, float z, float bound, float tolerance, float[] gaussians, float amount) {
        surfaceDecals.add(x, y, z, bound, DECAL_GLOW, tolerance, 0, amount, gaussians[0], gaussians[1], gaussians[2],
                gaussians[3], gaussians[4], gaussians[5], gaussians[6], gaussians[7], gaussians[8], gaussians[9],
                gaussians[10], gaussians[11]);
        sphere(x, y, z, bound);
    }

    /**
     * Embers: where the surface's noise (its xz from the centre x noiseScale + noise offset) is over the threshold,
     * inside the inner radius (made ragged by the noise), rgb x intensity x (n - threshold) / (1 - threshold), times
     * amount.
     */
    public void embers(float x, float y, float z, float bound, float tolerance, float r, float g, float b, float threshold,
                       float inner, float ragged, float noiseScale, float noiseOffset, float amount) {
        surfaceDecals.add(x, y, z, bound, DECAL_EMBERS, tolerance, noiseOffset, amount, r, g, b, bound, threshold, inner,
                ragged, noiseScale, 0, 0, 0, 0);
        sphere(x, y, z, bound);
    }

    /** A scorch: darkening amount x (1 - smoothstep(edge0, edge1, r + ragged (n - 0.5))). */
    public void scorch(float x, float y, float z, float bound, float tolerance, float edge0, float edge1, float ragged,
                       float noiseScale, float noiseOffset, float amount) {
        scorches.add(x, y, z, bound, DECAL_SCORCH, tolerance, noiseOffset, amount, 0, 0, 0, bound, 0, 0, ragged, noiseScale,
                edge0, edge1, 0, 0);
        sphere(x, y, z, bound);
    }

    // ---- light ----

    /** A point light thrown on the scene: rgb x intensity, r0 (falls off as 1 / (1 + (d/r0)^2)), the radius it ends at. */
    public void light(float x, float y, float z, float r, float g, float b, float r0, float radius) {
        if ((lightCount + 1) * LIGHT_FLOATS > lights.length) {
            lights = java.util.Arrays.copyOf(lights, lights.length * 2);
        }
        int o = lightCount * LIGHT_FLOATS;
        lights[o] = x;
        lights[o + 1] = y;
        lights[o + 2] = z;
        lights[o + 3] = r0;
        lights[o + 4] = r;
        lights[o + 5] = g;
        lights[o + 6] = b;
        lights[o + 7] = radius;
        lightCount++;
        sphere(x, y, z, radius);
    }

    // ---- an effect's own pass ----

    /**
     * A full-target pass of an effect's program over its camera-relative box, at a distance (for drawing order). Nothing is
     * added for a box that lies wholly behind the camera.
     */
    public void pass(Layer layer, String program, float distance, float x0, float y0, float z0, float x1, float y1, float z1,
                     Consumer<RealFxProgram> uniforms) {
        pass(layer, null, program, distance, x0, y0, z0, x1, y1, z1, uniforms);
    }

    /** The same with a blend of its own, or null for the layer's. */
    public void pass(Layer layer, @Nullable RealFxGl.Blend blend, String program, float distance, float x0, float y0, float z0,
                     float x1, float y1, float z1, Consumer<RealFxProgram> uniforms) {
        float[] r = view().boxRect(x0, y0, z0, x1, y1, z1);
        if (r == null) {
            return;
        }
        passes.add(new Pass(layer, program, distance, r, null, blend, uniforms));
        extend(r, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F, (z0 + z1) * 0.5F);
    }

    /**
     * A pass that counts as its whole box for the composite and the depth of field, as {@link #pass} does, while its program is
     * run only inside {@code drawn}, outside of which it would draw nothing.
     *
     * @param drawn (x0, y0, x1, y1) in frame pixels, y up; it may reach past the frame, and with no size nothing is run
     */
    public void passWithin(Layer layer, String program, float distance, float x0, float y0, float z0, float x1, float y1, float z1,
                           float[] drawn, Consumer<RealFxProgram> uniforms) {
        float[] r = view().boxRect(x0, y0, z0, x1, y1, z1);
        if (r == null) {
            return;
        }
        passes.add(new Pass(layer, program, distance, drawn, null, null, uniforms));
        extend(r, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F, (z0 + z1) * 0.5F);
    }

    /**
     * An effect's own instanced draw (its program's attributes are the instances' layout, four corners each) into a
     * layer, with a blend of its own or null; the camera-relative box bounds what it covers on screen, and nothing is added
     * when it lies wholly behind the camera.
     */
    public void draw(Layer layer, String program, float distance, RealFxInstances instances, @Nullable RealFxGl.Blend blend,
                     float x0, float y0, float z0, float x1, float y1, float z1, Consumer<RealFxProgram> uniforms) {
        if (instances.isEmpty()) {
            return;
        }
        float[] r = view().boxRect(x0, y0, z0, x1, y1, z1);
        if (r == null) {
            return;
        }
        passes.add(new Pass(layer, program, distance, r, instances, blend, uniforms));
        extend(r, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F, (z0 + z1) * 0.5F);
    }

    /** The lights to use: up to {@code cap}, the strongest at the camera first ((rgb sum) / (1 + (d / r0)^2)). */
    int[] lightOrder(int cap) {
        Integer[] idx = new Integer[lightCount];
        double[] score = new double[lightCount];
        for (int i = 0; i < lightCount; i++) {
            idx[i] = i;
            int o = i * LIGHT_FLOATS;
            double d = Math.sqrt(lights[o] * lights[o] + lights[o + 1] * lights[o + 1] + lights[o + 2] * lights[o + 2]);
            double q = d / Math.max(lights[o + 3], 1.0E-3);
            score[i] = (lights[o + 4] + lights[o + 5] + lights[o + 6]) / (1.0 + q * q);
        }
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(score[b], score[a]));
        int n = Math.min(cap, lightCount);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = idx[i];
        }
        return out;
    }
}
