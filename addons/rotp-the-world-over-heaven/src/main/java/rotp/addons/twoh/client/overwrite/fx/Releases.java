package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.FxDraw;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The release effects of gate sheet 02, one per target and group: harm shatters (a white flash, white-red cracks over
 * the body, shards that burst and fall), the life group's gold light (stepped shaft, rising gold motes, a ring at the
 * feet), will (the eyes light, a ring closes over the head and locks), position (an upright slit where it left and where
 * it arrived), negation and restore truth (two ripples at the chest and on the ground), attributes and effects (the
 * operation's own icon rising or sinking), the erase of something not alive (a white burst), and the groups wave 1 has
 * no operation for (a burst in the group's colour). The erase of a living target and the revive have their own classes.
 */
final class Releases {
    private static final int RED = 0xD9383A;
    private static final int RED_DARK = 0x8C0F1A;
    private static final int UP_GREEN = 0x8CD959;
    private static final int DOWN_PURPLE = 0x994DBF;

    static final class Release {
        final FxStyle style;
        final int entityId;
        final long start;
        final float size;
        final int colour;
        @Nullable final ResourceLocation glyph;
        final int seed;
        /** Recalling a Stand: the ripple plays on the target's Stand. */
        final boolean onStand;
        /** Where it stood at the release (the position slit's "left"), and the body's size then. */
        final Vec3 feet;
        final float height;
        final float width;
        @Nullable Vec3 arrived;
        long arrivedAt;
        Vec3 last;

        Release(FxStyle style, int entityId, long start, float size, int colour, @Nullable ResourceLocation glyph,
                Vec3 feet, float height, float width, boolean onStand) {
            this.style = style;
            this.entityId = entityId;
            this.start = start;
            this.size = size;
            this.colour = colour;
            this.glyph = glyph;
            this.feet = feet;
            this.height = height;
            this.width = width;
            this.last = feet;
            this.onStand = onStand;
            this.seed = entityId * 31 + (int) start;
        }
    }

    private final List<Release> active = new ArrayList<>();

    void add(Release r) {
        // a new release on the same target replaces a still-running one of the same kind
        active.removeIf(o -> o.entityId >= 0 && o.entityId == r.entityId && o.style == r.style);
        active.add(r);
        if (r.style == FxStyle.SHATTER && r.entityId >= 0) {
            BodyPass.flash(r.entityId, r.start, 3, FxShapes.WHITE, 0.8F);
        }
    }

    void clear() {
        active.clear();
    }

    @Nullable
    private static Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return id >= 0 && mc.level != null ? mc.level.getEntity(id) : null;
    }

    void tick(long now) {
        for (Iterator<Release> it = active.iterator(); it.hasNext();) {
            Release r = it.next();
            long age = now - r.start;
            if (age > r.style.ticks + (r.arrived != null ? Math.max(0, r.arrivedAt - r.start) : 0) + 2
                    || age < -40) {
                it.remove();
                continue;
            }
            if (r.style == FxStyle.POSITION && r.arrived == null && age <= 12) {
                Entity e = entity(r.entityId);
                if (e != null) {
                    Vec3 p = e.position();
                    if (p.distanceTo(r.last) > 1.5) {
                        r.arrived = p;
                        r.arrivedAt = now;
                    }
                    r.last = p;
                }
            }
        }
    }

    /** Where the release plays now: the living body when it is still here, else where it was. */
    private static Vec3 feetNow(Release r, float partialTick) {
        Entity e = entity(r.entityId);
        return e != null ? FxShapes.feet(e, partialTick) : r.feet;
    }

    void render(FxBatch b, long now, float partialTick) {
        for (Release r : active) {
            float age = now - r.start + partialTick;
            if (age < 0) {
                continue;
            }
            switch (r.style) {
                case SHATTER -> shatter(b, r, age, partialTick);
                case GOLD_LIGHT -> goldLight(b, r, age, partialTick);
                case WILL -> will(b, r, age, partialTick);
                case POSITION -> position(b, r, now, partialTick);
                case RIPPLE, RESTORE_RIPPLE -> ripple(b, r, age, partialTick);
                case GLYPH_UP, GLYPH_DOWN, GLYPH_STILL -> arrows(b, r, age, partialTick);
                case ERASE_OBJECT -> objectBurst(b, r, age, partialTick);
                case BURST -> burst(b, r, age, partialTick);
                default -> {}
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- harm
    private static void shatter(FxBatch b, Release r, float age, float partialTick) {
        Vec3 feet = feetNow(r, partialTick);
        Vec3 chest = feet.add(0, r.height * 0.6, 0);
        Vec3 cam = b.camera();
        Vec3 toCam = cam.subtract(chest);
        double dist = toCam.length();
        if (dist < 1e-3) {
            return;
        }
        Vec3 front = toCam.scale(1 / dist);
        // cracks: six jagged paths of sixteenths from the hit point, drawn on the body's near face
        float reach = Math.min(1F, age / 3F) * Math.max(0.25F, r.width * 0.6F);
        float fade = FxMath.clamp01(1 - Math.max(0, age - 5) / 5F);
        if (fade > 0) {
            Vec3 face = chest.add(front.scale(r.width * 0.5 + 0.04));
            Vec3 side = new Vec3(-front.z, 0, front.x).normalize();
            Vec3 upv = front.cross(side).normalize();
            for (int ray = 0; ray < 6 && b.room(); ray++) {
                double angle = FxMath.hash(r.seed, ray, 1) * Math.PI * 2;
                double x = 0, y = 0;
                float walked = 0;
                int step = 0;
                while (walked < reach && step < 24) {
                    angle += (FxMath.hash(r.seed, ray, 10 + step) - 0.5) * 1.4;
                    x += Math.cos(angle) * 2 * FxMath.PX;
                    y += Math.sin(angle) * 2 * FxMath.PX;
                    walked += 2 * FxMath.PX;
                    step++;
                    if (Math.abs(x) > r.width * 0.55 || Math.abs(y) > r.height * 0.45) {
                        break;
                    }
                    Vec3 p = face.add(side.scale(x)).add(upv.scale(y));
                    b.square(p.x, p.y, p.z, 2 * FxMath.PX, RED_DARK, fade, FxShapes.WHITE, FxMath.PX);
                }
            }
        }
        // shards: burst out of the hit point, fall, gone in 12 ticks
        float alpha = FxMath.clamp01(1 - age / 12F);
        int count = Math.round(22 * r.size);
        float t = age / 20F;
        int[] colours = {RED, FxShapes.WHITE, RED_DARK};
        for (int i = 0; i < count && b.room(); i++) {
            double vx = FxMath.hash(r.seed, i, 20) * 2 - 1;
            double vy = Math.abs(FxMath.hash(r.seed, i, 21) * 2 - 1) * 0.8 + 0.3;
            double vz = FxMath.hash(r.seed, i, 22) * 2 - 1;
            double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
            double speed = 2.6 * (0.6 + 0.4 * FxMath.hash(r.seed, i, 23));
            double x = chest.x + vx / len * speed * t;
            double y = chest.y + vy / len * speed * t - 4.9 * t * t;
            double z = chest.z + vz / len * speed * t;
            float size = 3 * FxMath.PX * (0.7F + 0.5F * FxMath.hash(r.seed, i, 24));
            b.square(x, y, z, size, colours[i % 3], alpha);
        }
    }

    // ---------------------------------------------------------------------------------------------- gold light
    private static void goldLight(FxBatch b, Release r, float age, float partialTick) {
        Entity e = entity(r.entityId);
        Vec3 feet = feetNow(r, partialTick);
        float fade = age < 10 ? 1F : FxMath.clamp01(1 - (age - 10) / 10F);
        boolean inside = e != null && FxShapes.viewerInside(e);
        if (!inside) {
            FxShapes.goldColumn(b, feet, 0.55F * r.size, (float) Math.max(2.0, r.height * 1.4), 0.55F * fade,
                    r.width * 0.5F + 0.06F);
        }
        int motes = Math.round(16 * r.size);
        for (int i = 0; i < motes && b.room(); i++) {
            float ph = (float) ((age / 16.0 + FxMath.hash(r.seed, i, 30)) % 1.0);
            double a = FxMath.hash(r.seed, i, 31) * Math.PI * 2;
            double rad = 0.25 + 0.35 * FxMath.hash(r.seed, i, 32);
            b.square(feet.x + Math.cos(a) * rad, feet.y + 0.1 + ph * 2.3, feet.z + Math.sin(a) * rad,
                    1.5F * FxMath.PX, i % 3 == 0 ? FxShapes.GOLD : FxShapes.WARM, fade * (1 - ph * 0.6F));
        }
        FxShapes.ring(b, feet.add(0, 0.02, 0), 0.4F + 0.5F * FxMath.easeOut(age / 8F), 1.5F * FxMath.PX,
                FxShapes.GOLD, fade, null, FxShapes.WHITE, 4);
    }

    // ---------------------------------------------------------------------------------------------- will
    private static void will(FxBatch b, Release r, float age, float partialTick) {
        Entity e = entity(r.entityId);
        if (e == null) {
            return;
        }
        float fade = age < 10 ? 1F : FxMath.clamp01(1 - (age - 10) / 4F);
        if (!FxShapes.viewerInside(e)) {
            for (Vec3 eye : FxShapes.eyes(e, partialTick)) {
                b.square(eye.x, eye.y, eye.z, 2 * FxMath.PX, r.colour, fade, FxShapes.WHITE, FxMath.PX);
            }
        }
        float lock = FxMath.easeOut(age / 6F);
        Vec3 top = FxShapes.feet(e, partialTick).add(0, e.getBbHeight() + 0.15, 0);
        float radius = Math.max(0.3F, e.getBbWidth()) * (1.6F - 0.85F * lock);
        FxShapes.ring(b, top, radius, 1.5F * FxMath.PX, r.colour, fade, null, FxShapes.WHITE, 3);
        if (age >= 6) {
            for (int k = 0; k < 4; k++) {
                double a = k * Math.PI / 2 + Math.PI / 4;
                b.square(top.x + Math.cos(a) * radius, top.y, top.z + Math.sin(a) * radius, 2.5F * FxMath.PX,
                        FxShapes.WHITE, fade);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- position
    private static void position(FxBatch b, Release r, long now, float partialTick) {
        float age = now - r.start + partialTick;
        slit(b, r.feet, r.height, age, r.colour);
        if (r.arrived != null) {
            slit(b, r.arrived, r.height, now - r.arrivedAt + partialTick, r.colour);
        }
    }

    private static void slit(FxBatch b, Vec3 feet, float bodyHeight, float age, int colour) {
        float open = (float) Math.sin(Math.PI * Math.min(1F, age / 8F));
        if (open > 0.02F) {
            double height = Math.max(1.0, bodyHeight * 1.15);
            int rows = (int) (height / FxMath.PX);
            for (int i = 0; i < rows && b.room(); i++) {
                float k = 1 - Math.abs(i / (float) rows - 0.5F) * 2;
                if (k <= 0) {
                    continue;
                }
                double y = feet.y + i * FxMath.PX;
                b.square(feet.x, y, feet.z, (1 + 2 * open * k) * FxMath.PX, colour, open, FxShapes.WHITE,
                        FxMath.PX);
            }
        }
        FxShapes.ring(b, feet.add(0, 0.02, 0), 0.3F + 0.5F * FxMath.easeOut(age / 6F), 1.5F * FxMath.PX, colour,
                FxMath.clamp01(1 - age / 10F), null, FxShapes.WHITE, 4);
    }

    // ---------------------------------------------------------------------------------------------- negation
    private static void ripple(FxBatch b, Release r, float age, float partialTick) {
        Entity e = entity(r.entityId);
        // recalling a Stand ripples on the Stand itself
        Entity on = e;
        if (e != null && r.onStand) {
            Entity stand = FxShapes.standOf(e);
            on = stand != null ? stand : e;
        }
        Vec3 feet = on != null ? FxShapes.feet(on, partialTick) : r.feet;
        Vec3 chest = feet.add(0, (on != null ? on.getBbHeight() : r.height) * 0.6, 0);
        int lead = FxShapes.WHITE;
        // negation in its pale blue, restoring the truth in gold and white
        int colour = r.style == FxStyle.RESTORE_RIPPLE ? FxShapes.GOLD : r.colour;
        for (int lag = 0; lag <= 3; lag += 3) {
            float alpha = FxMath.rippleAlpha(age, lag);
            if (alpha <= 0) {
                continue;
            }
            float radius = FxMath.rippleRadius(age, lag, r.size);
            FxShapes.ring(b, chest, radius, 1.5F * FxMath.PX, colour, alpha, null, lead, 2);
            FxShapes.ring(b, feet.add(0, 0.02, 0), radius * 0.9F, 1.5F * FxMath.PX, colour, alpha * 0.8F, null, 0, 0);
        }
    }

    // ---------------------------------------------------------------------------------------------- attributes
    /** Height of the operation's icon above the chest {@code age} ticks after the release. */
    static float glyphLift(FxStyle style, float age) {
        float k = FxMath.clamp01(age / 16F);
        return switch (style) {
            case GLYPH_UP -> 0.75F + 0.8F * k;
            case GLYPH_DOWN -> 1.45F - 0.9F * k;
            default -> 1.15F;
        };
    }

    static float glyphAlpha(float age) {
        return age < 12 ? 1F : FxMath.clamp01(1 - (age - 12) / 6F);
    }

    private static void arrows(FxBatch b, Release r, float age, float partialTick) {
        if (r.style == FxStyle.GLYPH_STILL) {
            return;
        }
        Entity e = entity(r.entityId);
        if (e != null && FxShapes.viewerInside(e)) {
            return;
        }
        boolean up = r.style == FxStyle.GLYPH_UP;
        Vec3 feet = feetNow(r, partialTick);
        Vec3 cam = b.camera();
        Vec3 toCam = cam.subtract(feet);
        Vec3 side = new Vec3(-toCam.z, 0, toCam.x);
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        float alpha = glyphAlpha(age) * 0.9F;
        int colour = up ? UP_GREEN : DOWN_PURPLE;
        float[] offsets = {-0.45F, 0.45F, -0.25F, 0.3F};
        for (int j = 0; j < offsets.length; j++) {
            float phase = (float) ((age / 16.0 + j * 0.27) % 1.0);
            double y = feet.y + 0.4 + (up ? phase * 1.4 : 1.4 - phase * 1.4);
            Vec3 base = new Vec3(feet.x, y, feet.z).add(side.scale(offsets[j] * Math.max(0.6F, r.width * 1.6F)));
            arrow(b, base, up, colour, alpha);
        }
    }

    /** A five-square arrow pointing up or down. */
    private static void arrow(FxBatch b, Vec3 at, boolean up, int colour, float alpha) {
        float s = 1.5F * FxMath.PX;
        int d = up ? 1 : -1;
        int[][] cells = {{0, 0}, {-1, -d}, {1, -d}, {0, -d}, {0, -2 * d}};
        for (int[] c : cells) {
            b.square(at.x + c[0] * s * 0.7, at.y + c[1] * s, at.z, s, colour, alpha);
        }
    }

    /** The icons themselves: each its own texture, a dark one-texel outline, turned to the camera. */
    void renderGlyphs(PoseStack poseStack, MultiBufferSource.BufferSource buffers, Camera camera, long now,
            float partialTick) {
        Vec3 cam = camera.getPosition();
        Quaternionf rotation = camera.rotation();
        Vector3f right = new Vector3f(1, 0, 0).rotate(rotation);
        Vector3f up = new Vector3f(0, 1, 0).rotate(rotation);
        Vector3f back = new Vector3f(0, 0, 1).rotate(rotation);
        for (Release r : active) {
            if (!r.style.glyph() || r.glyph == null) {
                continue;
            }
            float age = now - r.start + partialTick;
            float alpha = glyphAlpha(age);
            Entity e = entity(r.entityId);
            if (age < 0 || alpha <= 0 || e != null && FxShapes.viewerInside(e)) {
                continue;
            }
            Vec3 feet = feetNow(r, partialTick);
            Vec3 at = feet.add(0, r.height * 0.6 + glyphLift(r.style, age), 0);
            float half = 0.275F;
            float x = (float) (at.x - cam.x), y = (float) (at.y - cam.y), z = (float) (at.z - cam.z);
            // the icon a hair nearer the camera than its outline, so the sorted batch draws it on top
            float nx = x + back.x * 0.01F, ny = y + back.y * 0.01F, nz = z + back.z * 0.01F;
            // the core's Stand translucency queue (CANON-FX 15): a shader pack's entity program would draw the faded
            // icon opaque; the sprite is turned to the camera, so its one face is the one toward the eye
            RenderType type = FxDraw.translucentType(r.glyph);
            VertexConsumer out = buffers.getBuffer(type);
            PoseStack.Pose pose = poseStack.last();
            float texel = half * 2 / 16F;
            int dark = Math.round(alpha * 230) << 24 | FxBatch.EDGE;
            for (int k = 0; k < 4; k++) {
                float ox = (k == 0 ? texel : k == 1 ? -texel : 0), oy = (k == 2 ? texel : k == 3 ? -texel : 0);
                sprite(out, pose, x + right.x * ox + up.x * oy, y + right.y * ox + up.y * oy,
                        z + right.z * ox + up.z * oy, right, up, half, dark);
            }
            sprite(out, pose, nx, ny, nz, right, up, half, Math.round(alpha * 255) << 24 | 0xFFFFFF);
            buffers.endBatch(type);
        }
    }

    private static void sprite(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, Vector3f right,
            Vector3f up, float half, int argb) {
        corner(out, pose, x - right.x * half + up.x * half, y - right.y * half + up.y * half,
                z - right.z * half + up.z * half, 0, 0, argb);
        corner(out, pose, x - right.x * half - up.x * half, y - right.y * half - up.y * half,
                z - right.z * half - up.z * half, 0, 1, argb);
        corner(out, pose, x + right.x * half - up.x * half, y + right.y * half - up.y * half,
                z + right.z * half - up.z * half, 1, 1, argb);
        corner(out, pose, x + right.x * half + up.x * half, y + right.y * half + up.y * half,
                z + right.z * half + up.z * half, 1, 0, argb);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v,
            int argb) {
        out.addVertex(pose, x, y, z).setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 1, 0);
    }

    // ---------------------------------------------------------------------------------------------- the rest
    /** Erasing something not alive: the first half of the erase, a white flash and the thing breaking apart. */
    private static void objectBurst(FxBatch b, Release r, float age, float partialTick) {
        Vec3 c = r.feet.add(0, Math.max(0.25, r.height * 0.5), 0);
        if (age < 3) {
            b.star(c.x, c.y, c.z, (2 + 2 * (3 - age)) * FxMath.PX, FxShapes.WHITE, FxShapes.WARM, 1F);
        }
        float alpha = FxMath.clamp01(1 - age / 10F);
        float t = age / 20F;
        for (int i = 0; i < 14 && b.room(); i++) {
            double vx = FxMath.hash(r.seed, i, 40) * 2 - 1;
            double vy = FxMath.hash(r.seed, i, 41) * 1.6 - 0.3;
            double vz = FxMath.hash(r.seed, i, 42) * 2 - 1;
            double x = c.x + vx * 1.8 * t, y = c.y + vy * 1.8 * t - 3 * t * t, z = c.z + vz * 1.8 * t;
            b.square(x, y, z, 2 * FxMath.PX * (1 - age / 14F), i % 2 == 0 ? FxShapes.WHITE : FxShapes.GREY, alpha);
        }
        if (r.width >= 0.99F && age < 6) {
            // a block: its outline flashes white
            float a = FxMath.clamp01(1 - age / 6F);
            double x0 = r.feet.x - 0.5, y0 = r.feet.y, z0 = r.feet.z - 0.5;
            for (int i = 0; i <= 8 && b.room(); i++) {
                double s = i / 8.0;
                for (int edge = 0; edge < 12; edge++) {
                    double[] p = cubeEdge(edge, s);
                    b.square(x0 + p[0], y0 + p[1], z0 + p[2], 1.5F * FxMath.PX, FxShapes.WHITE, a);
                }
            }
        }
    }

    private static double[] cubeEdge(int edge, double s) {
        int axis = edge / 4;
        int a = edge & 1, c = edge >> 1 & 1;
        return switch (axis) {
            case 0 -> new double[] {s, a, c};
            case 1 -> new double[] {a, s, c};
            default -> new double[] {a, c, s};
        };
    }

    private static void burst(FxBatch b, Release r, float age, float partialTick) {
        Vec3 c = feetNow(r, partialTick).add(0, Math.max(0.25, r.height * 0.5), 0);
        float alpha = FxMath.clamp01(1 - age / 10F);
        float t = age / 20F;
        for (int i = 0; i < 10 && b.room(); i++) {
            double a = Math.PI * 2 * i / 10;
            b.square(c.x + Math.cos(a) * 1.6 * t, c.y + 0.4 * t, c.z + Math.sin(a) * 1.6 * t, 2 * FxMath.PX, r.colour,
                    alpha, FxShapes.WHITE, FxMath.PX);
        }
        FxShapes.ring(b, c, 0.3F + FxMath.easeOut(age / 8F), 1.5F * FxMath.PX, r.colour, alpha, null, FxShapes.WHITE, 3);
    }
}
