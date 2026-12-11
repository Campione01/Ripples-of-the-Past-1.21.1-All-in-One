package rotp.addons.twoh.client.blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The hole's world geometry, drawn before its pass (BLACKHOLE-FX.md 5.1, 5.3, 5.4): square motes of heated matter on
 * inward spirals from the pull radius (dust far out, blackbody light inside 6 blocks, drawn out into streaks inside 5),
 * fragments of the ground under the hole lifted into the disc, the motes flowing into the charge's dot, and the
 * fragment a swallowed block sends into the shadow. Cube geometry, never smoothed. Everything runs on the hole's own
 * clock, so it stops in stopped time. The formulas are the prototype's motes() and debris().
 */
@OnlyIn(Dist.CLIENT)
final class BlackHoleInfall {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float PX = 1.0F / 16.0F;
    private static final int MOTES = 120;
    private static final int DEBRIS = 14;
    private static final int DOT_MOTES = 14;
    private static final float DOT_INFLOW = 1.2F;
    private static final int FRAGMENT_TICKS = BlackHoleTimeline.SWALLOW_RING_TICKS;

    /** One hole's fixed draws: the prototype's random numbers, made once from the hole's id. */
    private static final class Set {
        final float[] r0 = new float[MOTES];
        final float[] life = new float[MOTES];
        final float[] phase0 = new float[MOTES];
        final float[] th0 = new float[MOTES];
        final Vector3f[] n0 = new Vector3f[MOTES];
        final Vector3f[] side = new Vector3f[MOTES];
        final float[] dLife = new float[DEBRIS];
        final float[] dPhase = new float[DEBRIS];
        final float[] dAngle = new float[DEBRIS];
        final float[] dRadius = new float[DEBRIS];
        final float[] dSpin = new float[DEBRIS];
        final float[] dSize = new float[DEBRIS];
        final Vector3f[] dAxis = new Vector3f[DEBRIS];
        final BlockState[] dState = new BlockState[DEBRIS];
        final float[] dGround = new float[DEBRIS];
        boolean groundRead;

        Set(int seed) {
            Random rng = new Random(seed * 0x9E3779B97F4A7C15L + 3);
            for (int i = 0; i < MOTES; i++) {
                r0[i] = 2.0F + (BlackHoleTimeline.PULL_RADIUS - 2.0F) * (float) Math.pow(rng.nextFloat(), 2.2);
                life[i] = 40.0F + r0[i] * 6.0F;
                phase0[i] = rng.nextFloat();
                n0[i] = gauss(rng).normalize();
                side[i] = gauss(rng);
                th0[i] = rng.nextFloat() * Mth.TWO_PI;
            }
            for (int i = 0; i < DEBRIS; i++) {
                dLife[i] = 40.0F + rng.nextFloat() * 30.0F;
                dPhase[i] = rng.nextFloat();
                dAngle[i] = rng.nextFloat() * Mth.TWO_PI;
                dRadius[i] = 1.5F + rng.nextFloat() * 3.5F;
                dAxis[i] = gauss(rng).normalize();
                dSpin[i] = 0.1F + rng.nextFloat() * 0.2F;
                dSize[i] = (2 + rng.nextInt(3)) * PX;
            }
        }
    }

    private record Fragment(Vec3 from, int holeId, float start, BlockState state) {}

    private static final Int2ObjectOpenHashMap<Set> SETS = new Int2ObjectOpenHashMap<>();
    private static final List<Fragment> FRAGMENTS = new ArrayList<>();
    private static final Vector3f TMP = new Vector3f();

    private BlackHoleInfall() {}

    private static Vector3f gauss(Random rng) {
        return new Vector3f((float) rng.nextGaussian(), (float) rng.nextGaussian(), (float) rng.nextGaussian());
    }

    static void clear() {
        SETS.clear();
        FRAGMENTS.clear();
    }

    /** A block the hole ate: one fragment of it flies into the shadow (stone when the place is already air). */
    static void fragment(ClientLevel level, BlackHoleState.Hole h, Vec3 at) {
        BlockState state = level.getBlockState(BlockPos.containing(at));
        if (state.isAir()) {
            state = Blocks.STONE.defaultBlockState();
        }
        FRAGMENTS.add(new Fragment(at, h.id, h.clock, state));
    }

    /** How far the motes are blown out and how much of them is left, by the hole's phase. */
    private static float[] scatter(BlackHoleState.Hole h, float t) {
        float age = h.age(t);
        return switch (h.phase) {
            case ACTIVE -> new float[] {0.0F, BlackHoleTimeline.clamp01((t - 4.0F) / 6.0F)};
            case COLLAPSING -> BlackHoleTimeline.scatterBurst(age);
            case FIZZLING -> BlackHoleTimeline.scatterFizzle(age);
            case ZEROING -> BlackHoleTimeline.scatterZeroed(age);
        };
    }

    static void render(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Camera camera,
                       float partial) {
        Vec3 cam = camera.getPosition();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        VertexConsumer glow = null;
        // the core's Stand translucency queue: a pack's entity program may draw entity alpha opaque (iterationRP)
        RenderType glowType = ModRenderTypes.standTranslucentNoDepthWrite(WHITE);
        boolean realm = HeavenRealm.isRealm(level);
        BlackHoleTimeline.Shape shape = new BlackHoleTimeline.Shape();
        List<Runnable> cubes = new ArrayList<>();
        SETS.keySet().removeIf(id -> BlackHoleState.hole(id) == null);
        for (BlackHoleState.Hole h : BlackHoleState.holes()) {
            if (h.centre == null || h.centre.distanceTo(cam) > BlackHoleTimeline.MAX_DRAW_DISTANCE) {
                continue;
            }
            float t = h.renderClock(partial);
            BlackHoleState.shape(h, t, shape);
            float[] sc = scatter(h, t);
            if (sc[1] <= 0.0F) {
                continue;
            }
            Set set = SETS.computeIfAbsent(h.id, Set::new);
            float[] f = BlackHoleFrame.discFrame(h.yawDeg);
            Vector3f axis = new Vector3f(f[0], f[1], f[2]);
            if (glow == null) {
                glow = buffers.getBuffer(glowType);
            }
            motes(glow, pose, set, h.centre, cam, axis, t, Math.abs(shape.spin), sc[0], sc[1], left, up);
            if (!realm && (shape.discAlpha > 0.05F || h.phase != BlackHoleState.Phase.ACTIVE)) {
                if (!set.groundRead) {
                    readGround(level, set, h.centre);
                }
                float alpha = sc[1];
                float tt = t;
                Vec3 c = h.centre;
                cubes.add(() -> debris(level, buffers, pose, set, c, cam, tt, alpha));
            }
        }
        for (BlackHoleCast.Charge c : BlackHoleCast.charges()) {
            if (c.stage != BlackHoleCast.Stage.CHARGING || c.lastDot == null) {
                continue;
            }
            float t = c.renderClock(partial);
            if (t < BlackHoleTimeline.DOT_START) {
                continue;
            }
            if (glow == null) {
                glow = buffers.getBuffer(glowType);
            }
            dotInflow(glow, pose, c.casterId, c.lastDot, cam, t, left, up);
        }
        if (glow != null) {
            buffers.endBatch(glowType);
        }
        for (Runnable r : cubes) {
            r.run();
        }
        fragments(level, buffers, pose, cam, partial);
    }

    // ---- motes ----

    private static void motes(VertexConsumer out, PoseStack.Pose pose, Set s, Vec3 c, Vec3 cam, Vector3f axis, float t,
                              float spin, float scatter, float alpha, Vector3f left, Vector3f up) {
        for (int i = 0; i < MOTES; i++) {
            float phase = ((t / s.life[i]) + s.phase0[i]) % 1.0F;
            float r = BlackHoleTimeline.DISC_IN * 0.9F
                    + (s.r0[i] - BlackHoleTimeline.DISC_IN * 0.9F) * (float) Math.pow(1.0F - phase, 0.8);
            r *= 1.0F + scatter * 2.5F;
            float flat = 1.0F - BlackHoleTimeline.smoothstep(2.0F, 6.0F, r);
            Vector3f n0 = s.n0[i];
            float sign = n0.dot(axis) >= 0.0F ? 1.0F : -1.0F;
            Vector3f n = new Vector3f(n0).mul(1.0F - flat).add(new Vector3f(axis).mul(flat * sign)).normalize();
            Vector3f b1 = new Vector3f(n).cross(s.side[i]).normalize();
            Vector3f b2 = new Vector3f(n).cross(b1);
            float th = s.th0[i] + 4.0F * (float) Math.sqrt(s.r0[i] / Math.max(r, 0.5F)) * spin;
            float cs = Mth.cos(th);
            float sn = Mth.sin(th);
            Vector3f p = new Vector3f(b1).mul(cs * r).add(new Vector3f(b2).mul(sn * r));
            Vector3f tang = new Vector3f(b1).mul(-sn).add(new Vector3f(b2).mul(cs));
            Vector3f radial = new Vector3f(p).negate().normalize();
            float speed = 1.0F / (float) Math.sqrt(Math.max(r, 0.6F));
            Vector3f vel = tang.mul(speed).add(radial.mul(speed * 0.6F * (scatter == 0.0F ? 1.0F : -2.0F))).normalize();
            int color;
            float a;
            if (r > 6.0F) {
                color = 0x38332F;
                a = 0.30F;
            } else {
                float k = (float) Math.pow(1.0F - r / 6.0F, 1.4);
                color = BlackHoleTables.displayColor(1700.0 + 6800.0 * k, 0.35 + 0.65 * Math.pow(k, 0.6));
                a = 0.75F + 0.25F * k;
            }
            float length = r > 5.0F ? 0.0F : 6.0F * PX * BlackHoleTimeline.clamp01((5.0F - r) / (5.0F - 1.6F));
            int segments = 1 + (int) (length / PX);
            float x = (float) (c.x - cam.x) + p.x;
            float y = (float) (c.y - cam.y) + p.y;
            float z = (float) (c.z - cam.z) + p.z;
            for (int k = 0; k < segments; k++) {
                float fade = alpha * a * (1.0F - 0.18F * k);
                if (fade <= 0.0F) {
                    break;
                }
                square(out, pose, x - vel.x * k * PX, y - vel.y * k * PX, z - vel.z * k * PX, PX, color, fade, left, up);
            }
        }
    }

    /** The small motes flowing into the charge's dot from 1.2 blocks. */
    private static void dotInflow(VertexConsumer out, PoseStack.Pose pose, int seed, Vec3 dot, Vec3 cam, float t,
                                  Vector3f left, Vector3f up) {
        Random rng = new Random(seed * 31L + 7);
        for (int i = 0; i < DOT_MOTES; i++) {
            Vector3f dir = gauss(rng).normalize();
            Vector3f turn = gauss(rng).normalize();
            float phase = ((t / 12.0F) + i / (float) DOT_MOTES) % 1.0F;
            float r = DOT_INFLOW * (float) Math.pow(1.0F - phase, 0.8);
            Vector3f p = new Vector3f(dir).rotateAxis(phase * 2.0F, turn.x, turn.y, turn.z).mul(r);
            float k = (float) Math.pow(1.0F - r / DOT_INFLOW, 1.4);
            int color = BlackHoleTables.displayColor(1700.0 + 6800.0 * k, 0.35 + 0.65 * Math.pow(k, 0.6));
            square(out, pose, (float) (dot.x - cam.x) + p.x, (float) (dot.y - cam.y) + p.y, (float) (dot.z - cam.z) + p.z,
                    PX * 0.5F, color, 0.8F * BlackHoleTimeline.clamp01(phase * 4.0F), left, up);
        }
    }

    private static void square(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float half, int rgb,
                               float alpha, Vector3f left, Vector3f up) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        float lx = left.x * half;
        float ly = left.y * half;
        float lz = left.z * half;
        float ux = up.x * half;
        float uy = up.y * half;
        float uz = up.z * half;
        vertex(out, pose, x + lx + ux, y + ly + uy, z + lz + uz, 0, 0, r, g, b, a);
        vertex(out, pose, x + lx - ux, y + ly - uy, z + lz - uz, 0, 1, r, g, b, a);
        vertex(out, pose, x - lx - ux, y - ly - uy, z - lz - uz, 1, 1, r, g, b, a);
        vertex(out, pose, x - lx + ux, y - ly + uy, z - lz + uz, 1, 0, r, g, b, a);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int r,
                               int g, int b, int a) {
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    // ---- debris and fragments ----

    /** The ground under each fragment's starting column: the top block, when it lies within 5 blocks below the hole. */
    private static void readGround(ClientLevel level, Set s, Vec3 c) {
        s.groundRead = true;
        for (int i = 0; i < DEBRIS; i++) {
            int x = Mth.floor(c.x + s.dRadius[i] * Mth.cos(s.dAngle[i]));
            int z = Mth.floor(c.z + s.dRadius[i] * Mth.sin(s.dAngle[i]));
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top <= level.getMinBuildHeight() || top > c.y || top < c.y - 5.0) {
                continue;
            }
            BlockState state = level.getBlockState(new BlockPos(x, top - 1, z));
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                s.dState[i] = state;
                s.dGround[i] = top;
            }
        }
    }

    private static void debris(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Set s,
                               Vec3 c, Vec3 cam, float t, float alpha) {
        RenderType type = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer out = null;
        for (int i = 0; i < DEBRIS; i++) {
            BlockState state = s.dState[i];
            if (state == null) {
                continue;
            }
            float phase = ((t / s.dLife[i]) + s.dPhase[i]) % 1.0F;
            float ang = s.dAngle[i] + phase * 3.0F;
            float rad = s.dRadius[i] * (1.0F - phase) + BlackHoleTimeline.DISC_IN * 1.1F * phase;
            float k = (float) Math.pow(phase, 0.7);
            double y = (s.dGround[i] + 0.1) * (1.0F - k) + c.y * k;
            Vec3 p = new Vec3(c.x + rad * Mth.cos(ang), y, c.z + rad * Mth.sin(ang));
            float size = s.dSize[i] * (1.0F - 0.6F * phase) * alpha;
            if (out == null) {
                out = buffers.getBuffer(type);
            }
            cube(level, out, pose, p, cam, size, s.dAxis[i], t * s.dSpin[i], state);
        }
        if (out != null) {
            buffers.endBatch(type);
        }
    }

    private static void fragments(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 cam,
                                  float partial) {
        if (FRAGMENTS.isEmpty()) {
            return;
        }
        RenderType type = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer out = null;
        var it = FRAGMENTS.iterator();
        while (it.hasNext()) {
            Fragment f = it.next();
            BlackHoleState.Hole h = BlackHoleState.hole(f.holeId());
            if (h == null || h.centre == null) {
                it.remove();
                continue;
            }
            float k = (h.renderClock(partial) - f.start()) / FRAGMENT_TICKS;
            if (k >= 1.0F) {
                it.remove();
                continue;
            }
            float e = BlackHoleTimeline.easeIn(Math.max(k, 0.0F));
            Vec3 p = f.from().add(h.centre.subtract(f.from()).scale(e));
            if (out == null) {
                out = buffers.getBuffer(type);
            }
            cube(level, out, pose, p, cam, 4.0F * PX * (1.0F - 0.6F * k), new Vector3f(0.3F, 0.9F, 0.3F).normalize(),
                    k * 6.0F, f.state());
        }
        if (out != null) {
            buffers.endBatch(type);
        }
    }

    /** A small tumbling cube with the block's particle sprite on every face. */
    private static void cube(ClientLevel level, VertexConsumer out, PoseStack.Pose pose, Vec3 p, Vec3 cam, float size,
                             Vector3f axis, float angle, BlockState state) {
        if (size <= 0.002F) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModel(state)
                .getParticleIcon(ModelData.EMPTY);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
        Quaternionf q = new Quaternionf().rotateAxis(angle, axis.x, axis.y, axis.z);
        float h = size * 0.5F;
        float cx = (float) (p.x - cam.x);
        float cy = (float) (p.y - cam.y);
        float cz = (float) (p.z - cam.z);
        float[][] normals = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (float[] n : normals) {
            Vector3f nn = q.transform(new Vector3f(n[0], n[1], n[2]));
            // two axes in the face
            Vector3f a = Math.abs(n[1]) > 0.5F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
            Vector3f b = new Vector3f(n[0], n[1], n[2]).cross(a);
            Vector3f ra = q.transform(new Vector3f(a)).mul(h);
            Vector3f rb = q.transform(b).mul(h);
            Vector3f c = new Vector3f(nn).mul(h).add(cx, cy, cz);
            face(out, pose, c, ra, rb, nn, sprite, light);
        }
    }

    private static void face(VertexConsumer out, PoseStack.Pose pose, Vector3f c, Vector3f a, Vector3f b, Vector3f n,
                             TextureAtlasSprite sprite, int light) {
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();
        corner(out, pose, TMP.set(c).sub(a).sub(b), u0, v1, n, light);
        corner(out, pose, TMP.set(c).add(a).sub(b), u1, v1, n, light);
        corner(out, pose, TMP.set(c).add(a).add(b), u1, v0, n, light);
        corner(out, pose, TMP.set(c).sub(a).add(b), u0, v0, n, light);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, Vector3f p, float u, float v, Vector3f n, int light) {
        out.addVertex(pose, p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, n.x, n.y, n.z);
    }
}
