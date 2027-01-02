package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Heaven Summon's lead-in in the origin world, and the light columns where people leave or arrive (REALM-FX.md 4.1, 4.2,
 * 4.6.4): the sigil under the caster, the pull radius drawn on the ground, the gold band sweeping out to it in one second
 * along the terrain (42 blocks a second for the default realm; the cast names its own radius, ADDENDUM-60), a ring and a
 * short column on each creature it passes, the curtain rising on the pull radius, and a column fading into dust where
 * each one vanished.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenCastFx {
    private static final ResourceLocation SIGIL = HeavenRealm.id("textures/environment/heaven/sigil.png");
    private static final ResourceLocation VEIL = HeavenRealm.id("textures/environment/heaven/veil.png");
    /** The same light for the core's translucent queue: brightness as alpha, each texel's hue at full brightness. */
    private static final ResourceLocation SIGIL_GLOW = HeavenRealm.id("textures/environment/heaven/sigil_glow.png");
    private static final ResourceLocation VEIL_GLOW = HeavenRealm.id("textures/environment/heaven/veil_glow.png");
    private static final ResourceLocation SWEEP_GLOW = HeavenRealm.id("textures/environment/heaven/sweep_glow.png");
    private static final ResourceLocation BEAM_GLOW = HeavenRealm.id("textures/environment/heaven/beam_glow.png");
    private static final ResourceLocation TARGET_RING_GLOW = HeavenRealm.id("textures/environment/heaven/target_ring_glow.png");
    private static final int MAX_COLUMNS = 24;
    private static final float COLUMN_HEIGHT = 7.0F;
    private static final float BAND_HEIGHT = 0.75F;
    private static final float CURTAIN_HEIGHT = 3.0F;
    /** A segment a block of the ring's length, out to a pull radius of 257. */
    private static final int RING_SEGMENTS_MAX = 1616;
    private static final int LIGHT_PURPLE = 0xC9A7F0;
    private static final int AURA = 0x8135B8;
    /**
     * The realistic route's light, linear: the band's brightest row; the sigil's gold, warmer than the vanilla ring's
     * 0xCFAB4F so that, added over green grass, its halo still reads gold (about hue 46, not lemon); white; purple.
     */
    static final float[] REAL_GOLD = RealCopy.linear(0xF7D686);
    static final float[] REAL_SIGIL_GOLD = RealCopy.linear(0xF0902A);
    static final float[] REAL_WHITE = {1.0F, 1.0F, 1.0F};
    static final float[] REAL_PURPLE = RealCopy.linear(LIGHT_PURPLE);
    /** Emission of the band's core and glow, the sigil's rings and the line (softAdd units). */
    static final float REAL_BAND_CORE = 2.4F;
    static final float REAL_BAND_GLOW = 0.9F;
    static final float REAL_BAND_WIDTH = 0.6F;
    static final float REAL_SIGIL_CORE = 1.0F;
    static final float REAL_SIGIL_HALO = 1.4F;
    /** The ring's halo on the ground: surface glows this far apart along it, their emission and two radii. */
    static final float REAL_HALO_SPACING = 0.6F;
    static final float REAL_HALO_GROUND = 0.5F;
    static final float REAL_HALO_NEAR = 0.22F;
    static final float REAL_HALO_FAR = 0.45F;
    static final float REAL_LINE = 0.7F;
    /** The gold light on the ground inside the sigil: its emission, height, r0, and how far past the ring it ends. */
    static final float REAL_LIGHT = 0.42F;
    static final float REAL_LIGHT_LIFT = 0.6F;
    static final float REAL_LIGHT_R0 = 1.0F;
    static final float REAL_LIGHT_REACH = 0.8F;

    private record Pillar(Vec3 at, long startTick, int ticks, boolean dust) {}

    private static final List<Pillar> PILLARS = new ArrayList<>();
    private static final Int2ObjectOpenHashMap<Vec3> LAST_SEEN = new Int2ObjectOpenHashMap<>();
    private static long trackedCast = Long.MIN_VALUE;

    private HeavenCastFx() {}

    static void clear() {
        PILLARS.clear();
        LAST_SEEN.clear();
        trackedCast = Long.MIN_VALUE;
    }

    /** Client tick: who of the lead-in is still here; whoever vanished at the transfer leaves a column. */
    static void tick(ClientLevel level) {
        long now = level.getGameTime();
        PILLARS.removeIf(p -> {
            boolean over = now - p.startTick() >= p.ticks();
            if (over && p.dust()) HeavenMotes.burst(p.at(), 8, 3.0F, 20);
            return over;
        });
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (cast == null || HeavenRealm.isRealm(level)) {
            LAST_SEEN.clear();
            return;
        }
        if (trackedCast != cast.startGameTime()) {
            trackedCast = cast.startGameTime();
            LAST_SEEN.clear();
        }
        float t = now - cast.startGameTime();
        if (t > cast.leadInTicks() + 20) {
            LAST_SEEN.clear();
            return;
        }
        track(level, cast.casterId(), t, cast.leadInTicks(), now);
        IntIterator it = cast.targets().iterator();
        while (it.hasNext()) {
            track(level, it.nextInt(), t, cast.leadInTicks(), now);
        }
    }

    private static void track(ClientLevel level, int id, float t, int leadIn, long now) {
        Entity e = level.getEntity(id);
        if (e != null && !e.isRemoved()) {
            LAST_SEEN.put(id, e.position());
            return;
        }
        Vec3 last = LAST_SEEN.remove(id);
        if (last != null && t >= leadIn - 2) {
            PILLARS.add(new Pillar(last, now, 10, true));
        }
    }

    /** A newcomer in the realm, seen by those already there: a column for eight ticks. */
    static void arrival(ClientLevel level, Entity entity, Vec3 camera) {
        if (entity instanceof LivingEntity && entity.position().distanceTo(camera) <= 48.0) {
            PILLARS.add(new Pillar(entity.position(), level.getGameTime(), 8, false));
        }
    }

    /** Someone came back from the realm (the backend's RETURN message, when it sends one). */
    static void returned(ClientLevel level, Vec3 at) {
        PILLARS.add(new Pillar(at, level.getGameTime(), 8, false));
    }

    /** Before the entities draw: the purple outline on the caster and his Stand while the sigil grows. */
    static void queueAura(ClientLevel level, float partial) {
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (cast == null || HeavenRealm.isRealm(level)) return;
        float t = HeavenRealmState.castTicks(level, partial);
        if (t < 0 || t > cast.leadInTicks() || HeavenRealmState.castFade(level, partial) < 1.0F) return;
        Entity caster = level.getEntity(cast.casterId());
        if (caster == null) return;
        StandAuraFx.renderAura(caster, AURA);
        for (StandEntity stand : level.getEntitiesOfClass(StandEntity.class, caster.getBoundingBox().inflate(8.0),
                s -> s.getUser() == caster)) {
            StandAuraFx.renderAura(stand, AURA);
        }
    }

    /**
     * Under a shader pack the eyes type is the pack's own program: iterationRP draws it as an opaque surface (blend off,
     * only texture alpha under 0.1 discarded, emission 0.2), so the dark texels of these textures and every faded quad
     * came out as dark patches on the ground. There the light goes to the core's translucent queue, composited after the
     * pack's final image; not in the realm, whose background is painted over that image afterwards.
     */
    static void render(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 camera,
                       float partial) {
        boolean queue = queued(level);
        boolean was = HeavenDraw.queued(queue);
        try {
            draw(level, buffers, pose, camera, partial, queue);
        } finally {
            HeavenDraw.queued(was);
        }
    }

    /** Under a shader pack, outside the realm. */
    static boolean queued(ClientLevel level) {
        return ClientRenderCompatibility.snapshot().irisShaderPackInUse() && !HeavenRealm.isRealm(level);
    }

    /**
     * Under a pack the light goes through the realistic pipeline when it runs: emission and a light on the scene added
     * after the pack's final image with the scene's depth and bloom, so it reads as light whatever the pack does with
     * world geometry (the core queue alone gave a pale, lit line). Collected by RealCopy, the realm's realistic item.
     */
    static boolean real(ClientLevel level) {
        return queued(level) && RealFx.draws(RealFx.Item.REALM_COPY);
    }

    private static RenderType light(ResourceLocation additive, ResourceLocation glow, boolean queue) {
        return queue ? FxDraw.translucentType(glow) : RenderType.eyes(additive);
    }

    private static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 camera,
                             float partial, boolean queue) {
        boolean real = queue && real(level);
        renderPillars(level, buffers, pose, camera, partial, queue);
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (cast == null || HeavenRealm.isRealm(level)) return;
        float t = HeavenRealmState.castTicks(level, partial);
        float fade = HeavenRealmState.castFade(level, partial);
        if (t < 0 || t > cast.leadInTicks() + 2 || fade <= 0.0F) return;
        Entity caster = level.getEntity(cast.casterId());
        if (caster == null) return;
        Vec3 c = caster.getPosition(ClientUtil.partialTick(caster));
        float cx = (float) (c.x - camera.x);
        float cz = (float) (c.z - camera.z);
        float peak = t >= HeavenRealmTimeline.SWEEP_TICKS ? 1.0F : 0.8F;

        // the sigil, turning counter-clockwise seen from above
        float r = HeavenRealmTimeline.sigilRadius(t);
        if (r > 0.05F && !real) {
            RenderType type = light(SIGIL, SIGIL_GLOW, queue);
            VertexConsumer out = buffers.getBuffer(type);
            HeavenDraw.groundSquare(out, pose, cx, (float) (c.y - camera.y) + 0.02F, cz, r * 48.0F / 46.0F,
                    -t * 0.06F, 0xFFFFFF, peak * fade);
            buffers.endBatch(type);
        }

        HeavenCopyFx.Ground ground = HeavenCopyFx.Ground.of(level);
        if (!real) {
            RenderType mote = light(HeavenRealm.MOTE, HeavenRealm.MOTE, queue);
            VertexConsumer line = buffers.getBuffer(mote);
            ring(ground, line, pose, c, camera, cast.pullRadius(), 0.0625F, LIGHT_PURPLE, 0.45F * fade);
            buffers.endBatch(mote);
        }

        float sweep = HeavenRealmTimeline.sweepRadius(t, cast.pullRadius());
        float bandFade = 1.0F - HeavenRealmTimeline.clamp01((t - HeavenRealmTimeline.SWEEP_TICKS) / 3.0F);
        if (sweep > 0.5F && bandFade > 0.0F && !real) {
            RenderType type = light(HeavenRealm.SWEEP, SWEEP_GLOW, queue);
            ring(ground, buffers.getBuffer(type), pose, c, camera, sweep, BAND_HEIGHT, 0xFFFFFF, bandFade * fade);
            buffers.endBatch(type);
        }
        float rise = HeavenRealmTimeline.smooth((t - HeavenRealmTimeline.SWEEP_TICKS)
                / (HeavenRealmTimeline.LEAD_IN_TICKS - HeavenRealmTimeline.SWEEP_TICKS));
        if (rise > 0.0F) {
            RenderType type = light(VEIL, VEIL_GLOW, queue);
            ring(ground, buffers.getBuffer(type), pose, c, camera, cast.pullRadius(), CURTAIN_HEIGHT * rise, 0xFFFFFF,
                    0.8F * fade);
            buffers.endBatch(type);
        }
        targets(level, buffers, pose, cast, c, camera, t, fade, queue);
        // a copy cast: what will be copied (the copy radius, the grid's shimmer behind the sweep, the volume)
        HeavenCopyFx.renderTell(level, FxDraw.Ctx.of(buffers, pose,
                net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera()), c, t, fade, cast.pullRadius());
        buffers.endBatch(RenderType.eyes(FxDraw.SOLID));
    }

    private static void targets(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose,
                                HeavenRealmState.Cast cast, Vec3 c, Vec3 camera, float t, float fade, boolean queue) {
        List<Entity> reached = new ArrayList<>();
        IntIterator it = cast.targets().iterator();
        while (it.hasNext()) {
            Entity e = level.getEntity(it.nextInt());
            if (e == null) continue;
            double d = Math.hypot(e.getX() - c.x, e.getZ() - c.z);
            if (t >= d / cast.pullRadius() * HeavenRealmTimeline.SWEEP_TICKS) reached.add(e);
        }
        if (reached.isEmpty()) return;
        RenderType ring = light(HeavenRealm.TARGET_RING, TARGET_RING_GLOW, queue);
        VertexConsumer out = buffers.getBuffer(ring);
        for (Entity e : reached) {
            Vec3 p = e.getPosition(ClientUtil.partialTick(e));
            float half = Math.max(0.6F, e.getBbWidth() * 0.9F) * 16.0F / 13.0F;
            HeavenDraw.groundSquare(out, pose, (float) (p.x - camera.x), (float) (p.y - camera.y) + 0.03F,
                    (float) (p.z - camera.z), half, 0.0F, 0xFFFFFF, 0.9F * fade);
        }
        buffers.endBatch(ring);
        reached.sort(Comparator.comparingDouble(e -> e.distanceToSqr(camera)));
        RenderType beam = light(HeavenRealm.BEAM, BEAM_GLOW, queue);
        VertexConsumer columns = buffers.getBuffer(beam);
        for (int i = 0; i < Math.min(MAX_COLUMNS, reached.size()); i++) {
            Entity e = reached.get(i);
            Vec3 p = e.getPosition(ClientUtil.partialTick(e));
            HeavenDraw.column(columns, pose, (float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z),
                    0.5F, COLUMN_HEIGHT, 0xFFFFFF, 0.85F * fade);
        }
        buffers.endBatch(beam);
    }

    // ---- the realistic route (under a pack) ----

    /** Something for the realistic route to draw now. */
    static boolean realActive(@org.jetbrains.annotations.Nullable ClientLevel level) {
        if (level == null || !real(level)) return false;
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (cast == null) return false;
        float t = HeavenRealmState.castTicks(level, 0.0F);
        return t >= -1 && t <= cast.leadInTicks() + 3 && HeavenRealmState.castFade(level, 0.0F) > 0.0F;
    }

    /** The same light as {@link #draw} on the realistic route: lines of light, a ground glow, a light on the scene. */
    static void collectReal(RealFxFrame f) {
        ClientLevel level = f.level();
        if (!real(level)) return;
        float partial = f.partial();
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (cast == null) return;
        float t = HeavenRealmState.castTicks(level, partial);
        float fade = HeavenRealmState.castFade(level, partial);
        if (t < 0 || t > cast.leadInTicks() + 2 || fade <= 0.0F) return;
        Entity caster = level.getEntity(cast.casterId());
        if (caster == null) return;
        Vec3 c = caster.getPosition(ClientUtil.partialTick(caster));
        float peak = t >= HeavenRealmTimeline.SWEEP_TICKS ? 1.0F : 0.8F;
        HeavenCopyFx.Ground ground = HeavenCopyFx.Ground.of(level);
        float r = HeavenRealmTimeline.sigilRadius(t) * 48.0F / 46.0F;
        if (r > 0.05F) {
            float k = peak * fade;
            // the texture's outer ring at 0.93 of the square: a thin white-hot core with a narrow gold edge (the lines are
            // camera-facing ribbons: a wide glow would stand up over the grass behind a near ring), its gold halo lying
            // on the ground; sixteen dashes at 0.72
            double outer = r * 0.93;
            realLoop(f, ground, c, outer, 0.03, 0.0, 1.0, scaled(REAL_WHITE, REAL_SIGIL_CORE), 0.04F,
                    scaled(REAL_SIGIL_GOLD, REAL_SIGIL_HALO), 0.1F, k);
            realHalo(f, ground, c, outer, k);
            double spin = -t * 0.06;
            for (int i = 0; i < 16; i++) {
                realLoop(f, ground, c, r * 0.72, 0.03, spin + i * Math.PI / 8.0, 0.06,
                        scaled(REAL_SIGIL_GOLD, REAL_SIGIL_HALO * 0.8F), 0.05F, null, 0.0F, k);
            }
            // a pool of gold light inside the ring that ends just past it: the grass beyond keeps its colour
            f.light(new Vec3(c.x, groundAt(ground, c.x, c.z, c.y) + REAL_LIGHT_LIFT, c.z), REAL_SIGIL_GOLD, REAL_LIGHT * k,
                    REAL_LIGHT_R0, (float) outer + REAL_LIGHT_REACH);
        }
        realLoop(f, ground, c, cast.pullRadius(), 0.04, 0.0, 1.0, scaled(REAL_PURPLE, REAL_LINE), 0.06F,
                scaled(REAL_PURPLE, REAL_LINE * 0.4F), 0.25F, 0.45F * fade);
        float sweep = HeavenRealmTimeline.sweepRadius(t, cast.pullRadius());
        float bandFade = 1.0F - HeavenRealmTimeline.clamp01((t - HeavenRealmTimeline.SWEEP_TICKS) / 3.0F);
        if (sweep > 0.5F && bandFade > 0.0F) {
            float k = bandFade * fade;
            realLoop(f, ground, c, sweep, BAND_HEIGHT * 0.3, 0.0, 1.0, scaled(REAL_WHITE, REAL_BAND_CORE), 0.12F,
                    scaled(REAL_GOLD, REAL_BAND_GLOW), REAL_BAND_WIDTH, k);
        }
    }

    /**
     * Part of a circle of light round {@code centre} at {@code radius}, {@code lift} above the ground under each point:
     * from angle {@code a0} over {@code span} of a turn (1 = closed); core and glow are rgb x emission, both times
     * {@code k}. The core every block or so, the glow along every third point.
     */
    static void realLoop(RealFxFrame f, HeavenCopyFx.Ground ground, Vec3 centre, double radius, double lift, double a0,
                         double span, float[] core, float coreWidth, @org.jetbrains.annotations.Nullable float[] glow,
                         float glowWidth, float k) {
        if (k <= 0.0F || radius <= 0.0) return;
        int n = Mth.clamp(Mth.ceil(radius * Mth.TWO_PI * span), 3, RING_SEGMENTS_MAX);
        List<Vec3> pts = new ArrayList<>(n + 1);
        float[] inten = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            double a = a0 + span * Math.PI * 2.0 * i / n;
            double x = centre.x + Math.cos(a) * radius;
            double z = centre.z + Math.sin(a) * radius;
            pts.add(new Vec3(x, groundAt(ground, x, z, centre.y) + lift, z));
            inten[i] = k;
        }
        f.path(pts, inten, core, coreWidth, glow, glowWidth, null, 0.0F, 3);
    }

    private static double groundAt(HeavenCopyFx.Ground ground, double x, double z, double fallback) {
        int top = ground.top(Mth.floor(x), Mth.floor(z));
        return top <= ground.bottom() ? fallback : top;
    }

    private static float[] scaled(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }

    /** Gold light on the ground along a circle: surface glows every {@link #REAL_HALO_SPACING} blocks. */
    static void realHalo(RealFxFrame f, HeavenCopyFx.Ground ground, Vec3 centre, double radius, float k) {
        if (k <= 0.0F || radius <= 0.0) return;
        int n = Mth.clamp(Mth.ceil(radius * Mth.TWO_PI / REAL_HALO_SPACING), 12, 64);
        float a = REAL_HALO_GROUND * k;
        float[] g = {REAL_SIGIL_GOLD[0] * a, REAL_SIGIL_GOLD[1] * a, REAL_SIGIL_GOLD[2] * a, REAL_HALO_NEAR,
                REAL_SIGIL_GOLD[0] * a * 0.4F, REAL_SIGIL_GOLD[1] * a * 0.4F, REAL_SIGIL_GOLD[2] * a * 0.4F, REAL_HALO_FAR,
                0.0F, 0.0F, 0.0F, 1.0F};
        for (int i = 0; i < n; i++) {
            double ang = Math.PI * 2.0 * i / n;
            double x = centre.x + Math.cos(ang) * radius;
            double z = centre.z + Math.sin(ang) * radius;
            f.batch().surfaceGlow(f.rx(x), f.ry(groundAt(ground, x, z, centre.y)), f.rz(z), REAL_HALO_FAR * 2.5F, 0.6F, g,
                    1.0F);
        }
    }

    /** A ring of upright segments around {@code centre} at {@code radius}, each standing on the terrain under it. */
    static void ring(HeavenCopyFx.Ground ground, VertexConsumer out, PoseStack.Pose pose, Vec3 centre, Vec3 camera,
                     float radius, float height, int rgb, float light) {
        int segments = Mth.clamp(Mth.ceil(radius * Mth.TWO_PI), 16, RING_SEGMENTS_MAX);
        float px = 0;
        float pz = 0;
        float py = 0;
        for (int i = 0; i <= segments; i++) {
            double a = i * Math.PI * 2.0 / segments;
            double wx = centre.x + Math.cos(a) * radius;
            double wz = centre.z + Math.sin(a) * radius;
            int top = ground.top(Mth.floor(wx), Mth.floor(wz));
            double foot = top <= ground.bottom() ? centre.y : top;
            float x = (float) (wx - camera.x);
            float y = (float) (foot - camera.y) + 0.01F;
            float z = (float) (wz - camera.z);
            if (i > 0) {
                HeavenDraw.wall(out, pose, px, py, pz, x, y, z, height, rgb, light);
            }
            px = x;
            py = y;
            pz = z;
        }
    }

    private static void renderPillars(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose,
                                      Vec3 camera, float partial, boolean queue) {
        if (PILLARS.isEmpty()) return;
        RenderType beam = light(HeavenRealm.BEAM, BEAM_GLOW, queue);
        VertexConsumer out = buffers.getBuffer(beam);
        float now = level.getGameTime() + partial;
        for (Pillar p : PILLARS) {
            float u = (now - p.startTick()) / p.ticks();
            if (u < 0 || u >= 1) continue;
            float light = u < 0.5F ? 1.0F : 1.0F - (u - 0.5F) * 2.0F;
            HeavenDraw.column(out, pose, (float) (p.at().x - camera.x), (float) (p.at().y - camera.y),
                    (float) (p.at().z - camera.z), 0.5F, COLUMN_HEIGHT, 0xFFFFFF, light);
        }
        buffers.endBatch(beam);
    }
}
