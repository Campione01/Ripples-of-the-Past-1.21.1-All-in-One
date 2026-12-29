package rotp.addons.twoh.client.canonfx.real;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What an effect sees and adds in one frame (CANON-FX.md 12.3): the level, the clock, the camera, the sky's light at a
 * point, the budget's limits, and the frame's {@link RealFxBatch} with world positions turned camera-relative here. An
 * effect adds lines of light, sprites, distortion, marks on surfaces, point lights and passes of its own programs;
 * everything else (targets, order, bloom, the pack's depth of field, the composite) is the pipeline's.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxFrame {
    private ClientLevel level;
    private RealFxBatch batch;
    private RealFxBudget budget;
    private Vec3 camera = Vec3.ZERO;
    private float now;
    private float partial;
    private boolean underPack;

    void begin(ClientLevel level, RealFxBatch batch, RealFxBudget budget, Vec3 camera, float now, float partial,
               boolean underPack) {
        this.level = level;
        this.batch = batch;
        this.budget = budget;
        this.camera = camera;
        this.now = now;
        this.partial = partial;
        this.underPack = underPack;
    }

    /** Logout or a change of level: the frame is static, so the old level must not stay reachable. */
    void release() {
        level = null;
        batch = null;
        budget = null;
        camera = Vec3.ZERO;
    }

    public ClientLevel level() {
        return level;
    }

    /** The canon FX clock (FxClock) with the partial tick. */
    public float now() {
        return now;
    }

    public float partial() {
        return partial;
    }

    public Vec3 camera() {
        return camera;
    }

    public RealFxView view() {
        return batch.view();
    }

    /** Drawn after a shader pack's final image (true) or on the vanilla frame. */
    public boolean underPack() {
        return underPack;
    }

    public RealFxBatch batch() {
        return batch;
    }

    public RealFxBudget budget() {
        return budget;
    }

    /** The sky's light at a point. */
    public RealFxLight.Sky sky(Vec3 at) {
        return RealFxLight.at(level, at, partial);
    }

    public float rx(double x) {
        return (float) (x - camera.x);
    }

    public float ry(double y) {
        return (float) (y - camera.y);
    }

    public float rz(double z) {
        return (float) (z - camera.z);
    }

    // ---- conveniences in world positions ----

    /**
     * A path of lines of light: the core along every point; the glow and its medium along every {@code coarse}-th point
     * (and the last), as the bolts do (the glow is wide, so a coarser path costs less and looks the same).
     */
    public void path(List<Vec3> points, float[] intensity, float[] coreRgb, float coreWidth, float[] glowRgb,
                     float glowWidth, float[] tintRgb, float tintAlpha, int coarse) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i);
            Vec3 b = points.get(i + 1);
            if (coreRgb != null) {
                batch.lineCore(rx(a.x), ry(a.y), rz(a.z), intensity[i], rx(b.x), ry(b.y), rz(b.z), intensity[i + 1],
                        coreRgb[0], coreRgb[1], coreRgb[2], coreWidth);
            }
        }
        if (glowRgb == null) {
            return;
        }
        int step = Math.max(1, coarse);
        int i = 0;
        while (i < points.size() - 1) {
            int j = Math.min(i + step, points.size() - 1);
            Vec3 a = points.get(i);
            Vec3 b = points.get(j);
            batch.lineGlow(rx(a.x), ry(a.y), rz(a.z), intensity[i], rx(b.x), ry(b.y), rz(b.z), intensity[j], glowRgb[0],
                    glowRgb[1], glowRgb[2], glowWidth, tintRgb == null ? 0 : tintRgb[0], tintRgb == null ? 0 : tintRgb[1],
                    tintRgb == null ? 0 : tintRgb[2], tintRgb == null ? 0 : tintAlpha);
            i = j;
        }
    }

    /** A smoke puff (albedo linear, opacity) lit by the sky; slice 0-15 picks the puff, rot turns it. */
    public void smoke(Vec3 at, float radius, float[] albedo, float alpha, int slice, float rot, float soft) {
        batch.sprite(RealFxBatch.SPRITE_SMOKE, rx(at.x), ry(at.y), rz(at.z), radius, albedo[0], albedo[1], albedo[2], alpha,
                slice, rot, soft, 0, 0, 0, true);
    }

    /** A square flake (ash, dust: albedo linear, opacity), turned by rot; lit by the sky when asked. */
    public void flake(Vec3 at, float radius, float[] albedo, float alpha, float rot, float soft, boolean lit) {
        batch.sprite(RealFxBatch.SPRITE_FLAKE, rx(at.x), ry(at.y), rz(at.z), radius, albedo[0], albedo[1], albedo[2],
                alpha, 0, rot, soft, 0, 0, 0, lit);
    }

    /** A glowing square flake (an ember: rgb x intensity), turned by rot. */
    public void glowFlake(Vec3 at, float radius, float[] rgb, float intensity, float rot) {
        batch.sprite(RealFxBatch.SPRITE_GLOW_FLAKE, rx(at.x), ry(at.y), rz(at.z), radius, rgb[0] * intensity,
                rgb[1] * intensity, rgb[2] * intensity, 1, 0, rot, 0.05F, 0, 0, 0, false);
    }

    /** A glowing point (rgb x intensity). */
    public void glow(Vec3 at, float radius, float[] rgb, float intensity) {
        batch.sprite(RealFxBatch.SPRITE_GLOW, rx(at.x), ry(at.y), rz(at.z), radius, rgb[0] * intensity, rgb[1] * intensity,
                rgb[2] * intensity, 1, 0, 0, 0.05F, 0, 0, 0, false);
    }

    /** A ball of light, the same from every side: rgb x intensity through its middle, thin before what is inside it. */
    public void ball(Vec3 at, float radius, float[] rgb, float intensity) {
        batch.sprite(RealFxBatch.SPRITE_BALL, rx(at.x), ry(at.y), rz(at.z), radius, rgb[0] * intensity, rgb[1] * intensity,
                rgb[2] * intensity, 1, 0, 0, 0.05F, 0, 0, 0, false);
    }

    /** A point light thrown on the scene (rgb x intensity, r0, the radius it ends at). */
    public void light(Vec3 at, float[] rgb, float intensity, float r0, float radius) {
        batch.light(rx(at.x), ry(at.y), rz(at.z), rgb[0] * intensity, rgb[1] * intensity, rgb[2] * intensity, r0, radius);
    }

    /** A pass of the effect's own program over a world box, ordered by the box's distance from the camera. */
    public void pass(RealFxBatch.Layer layer, String program, AABB box, Consumer<RealFxProgram> uniforms) {
        Vec3 c = box.getCenter();
        batch.pass(layer, program, (float) c.distanceTo(camera), rx(box.minX), ry(box.minY), rz(box.minZ), rx(box.maxX),
                ry(box.maxY), rz(box.maxZ), uniforms);
    }
}
