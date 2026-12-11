package rotp.addons.twoh.client.canonfx.bolt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.bolt.real.RealBolts;
import rotp.addons.twoh.client.canonfx.real.RealFx;

/**
 * The bolts of The World Over Heaven's lightning (CANON-FX.md 3.1): yellow, or red when the bolt entity's flag says so.
 * Bolt entities are drawn by {@link TwohBoltRenderer}; bolts with no entity (the isolate's fixture) are kept here. At most
 * {@link #CAP} bolts are drawn at once, the newest first: a bolt's age counts from the first frame it was seen, not from
 * the entity's own tick count, which a bolt that overrides its tick never advances on the client. The ground marks (the
 * pixel scorch) outlive the bolt and have their own cap, {@link #MARKS_CAP} (CANON-FX.md 13.3), as has a cluster cast's
 * centre flash ({@link ClusterCasts}).
 */
@OnlyIn(Dist.CLIENT)
public final class TwohBolts {
    public static final int CAP = 12;
    public static final int MARKS_CAP = 32;
    public static final int YELLOW_CORE = 0xFFD54A;
    public static final int YELLOW_GLOW = 0xFFF6A8;
    public static final int RED_CORE = 0xDC143C;
    public static final int RED_GLOW = 0x6E0A12;
    /** core width, glow width (texels), glow alpha; branches are 1 and 3 texels narrower. */
    static final int[] YELLOW_WIDTHS = {3, 9};
    static final int[] RED_WIDTHS = {4, 11};
    static final float YELLOW_GLOW_ALPHA = 0.38F;
    static final float RED_GLOW_ALPHA = 0.55F;
    private static final long KEEP_TICKS = 30;

    /** A bolt with no entity: its ground point, colour, seed, the game time it struck and its sky end's offset. */
    private record Virtual(int key, Vec3 ground, boolean red, long seed, long start, float skyOffsetX, float skyOffsetZ) {}

    /** A strike's ground mark: where, its seed, and when it was first seen. */
    public record Mark(Vec3 ground, long seed, float first) {}

    private static final Map<Integer, Float> FIRST_SEEN = new HashMap<>();
    private static final List<Virtual> VIRTUAL = new ArrayList<>();
    private static final List<Integer> ALLOWED = new ArrayList<>();
    private static final Map<Integer, Mark> MARKS = new HashMap<>();
    private static int nextVirtualKey = -1;
    private static boolean dirty = true;
    private static float now;

    private TwohBolts() {}

    /** A bolt with no entity (the fixture; a message route if one is ever added). */
    public static void strike(Vec3 ground, boolean red, long seed, long gameTime) {
        strike(ground, red, seed, gameTime, 0.0F, 0.0F);
    }

    /** A slanted bolt with no entity: its sky end lies (skyOffsetX, 80, skyOffsetZ) from the ground point. */
    public static void strike(Vec3 ground, boolean red, long seed, long gameTime, float skyOffsetX, float skyOffsetZ) {
        int key = nextVirtualKey--;
        VIRTUAL.add(new Virtual(key, ground, red, seed, gameTime, skyOffsetX, skyOffsetZ));
        FIRST_SEEN.put(key, (float) gameTime);
        MARKS.putIfAbsent(key, new Mark(ground, seed, gameTime));
        dirty = true;
    }

    /** Frame start: the clock, and which bolts may be drawn. */
    public static void beginFrame(ClientLevel level, float partial) {
        if (level == null) {
            return;
        }
        now = FxClock.ticks(level) + partial;
        Iterator<Map.Entry<Integer, Float>> it = FIRST_SEEN.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue() > KEEP_TICKS) {
                it.remove();
                dirty = true;
            }
        }
        VIRTUAL.removeIf(v -> now - v.start > BoltTimeline.LIFE);
        MARKS.values().removeIf(m -> now - m.first() >= ClassicScorch.LIFE);
        recompute();
    }

    /** The {@link #CAP} newest bolts. */
    static List<Integer> allowed(Map<Integer, Float> firstSeen, int cap) {
        List<Integer> out = new ArrayList<>(cap);
        firstSeen.entrySet().stream()
                .sorted((a, b) -> Float.compare(b.getValue(), a.getValue()))
                .limit(cap)
                .forEach(e -> out.add(e.getKey()));
        return out;
    }

    private static void recompute() {
        if (dirty) {
            ALLOWED.clear();
            ALLOWED.addAll(allowed(FIRST_SEEN, CAP));
            dirty = false;
        }
    }

    /** The age of an entity bolt, counted from the first time this client drew it; -1 when it is over the cap. */
    static float entityAge(int entityId) {
        float age = seenAge(entityId);
        return ALLOWED.contains(entityId) ? age : -1.0F;
    }

    /** The age of an entity bolt from the first time this client drew it, over the cap or not. */
    static float seenAge(int entityId) {
        Float first = FIRST_SEEN.get(entityId);
        if (first == null) {
            FIRST_SEEN.put(entityId, now);
            first = now;
            dirty = true;
            recompute();
        }
        return now - first;
    }

    /** A strike's ground mark, remembered from its first sight whether or not its channel is drawn. */
    static void mark(int key, Vec3 ground, long seed, float age) {
        MARKS.putIfAbsent(key, new Mark(ground, seed, now - age));
    }

    /** The {@link #MARKS_CAP} newest marks. */
    public static List<Mark> newestMarks(Map<Integer, Mark> marks, int cap) {
        List<Mark> out = new ArrayList<>(Math.min(cap, marks.size()));
        marks.values().stream()
                .sorted((a, b) -> Float.compare(b.first(), a.first()))
                .limit(cap)
                .forEach(out::add);
        return out;
    }

    /** The bolts with no entity, at AFTER_PARTICLES (handed to the realistic version instead while it draws them). */
    public static void renderVirtual(FxDraw.Ctx ctx) {
        boolean real = RealFx.draws(RealFx.Item.BOLTS);
        for (Virtual v : VIRTUAL) {
            if (real) {
                RealBolts.mark(v.key, v.ground, v.seed, v.red, now - v.start, now);
            }
            if (!ALLOWED.contains(v.key)) {
                continue;
            }
            if (real) {
                RealBolts.submit(v.key, v.ground, v.seed, v.red, now - v.start, now, v.skyOffsetX, v.skyOffsetZ);
                continue;
            }
            draw(ctx, ctx.rx(v.ground.x), ctx.ry(v.ground.y), ctx.rz(v.ground.z), v.ground, v.seed, v.red, now - v.start,
                    v.skyOffsetX, v.skyOffsetZ);
        }
        if (!real) {
            renderMarks(ctx);
        }
    }

    /** The classic ground marks (the pixel scorch, the newest {@link #MARKS_CAP}) and the casts' centre flashes. */
    private static void renderMarks(FxDraw.Ctx ctx) {
        if (MARKS.isEmpty() && ClusterCasts.remembered() == 0) {
            return;
        }
        VertexConsumer out = ctx.translucent();
        for (Mark m : newestMarks(MARKS, MARKS_CAP)) {
            ClassicScorch.draw(out, ctx, m.ground(), m.seed(), now - m.first());
        }
        for (ClusterCasts.Cast cast : ClusterCasts.showing(now)) {
            ClusterCasts.drawClassic(out, ctx, cast, cast.flashAge(now));
        }
    }

    static int marks() {
        return MARKS.size();
    }

    /**
     * One bolt whose ground point is at (ox, oy, oz) in the space of {@code ctx} (its pose, measured from its camera point);
     * {@code world} is the same point in the world, for the ground's texel grid. The buffers are taken one type at a time
     * and finished before the next is asked for, since a shared buffer source ends the previous batch. A cluster cast's
     * bolt leans toward its sky end (skyOffsetX, 80, skyOffsetZ).
     */
    static void draw(FxDraw.Ctx ctx, float ox, float oy, float oz, Vec3 world, long seed, boolean red, float age,
            float skyOffsetX, float skyOffsetZ) {
        PoseStack.Pose pose = ctx.pose();
        if (!BoltTimeline.visible(age)) {
            return;
        }
        BoltTimeline.State s = BoltTimeline.state(age);
        List<BoltShape.Run> runs = BoltShape.runs(seed, s.restrike(), skyOffsetX, skyOffsetZ);
        int[] widths = red ? RED_WIDTHS : YELLOW_WIDTHS;
        int core = red ? RED_CORE : YELLOW_CORE;
        int glow = red ? RED_GLOW : YELLOW_GLOW;
        float glowAlpha = (red ? RED_GLOW_ALPHA : YELLOW_GLOW_ALPHA) * s.glow();
        if (s.coreOn()) {
            VertexConsumer opaque = ctx.opaque();
            int argb = FxDraw.argb(core, 1.0F);
            for (BoltShape.Run r : runs) {
                box(opaque, pose, ox, oy, oz, r, (widths[0] - (r.branch() ? 1 : 0)) * FxDraw.PX, argb);
            }
        }
        VertexConsumer translucent = ctx.translucent();
        if (glowAlpha > 0.0F) {
            int argb = FxDraw.argb(glow, glowAlpha);
            for (BoltShape.Run r : runs) {
                box(translucent, pose, ox, oy, oz, r, (widths[1] - (r.branch() ? 3 : 0)) * FxDraw.PX, argb);
            }
        }
        ground(translucent, ctx, world, core, glow, seed, age);
    }

    /** An upright bolt: no sky offset. */
    static void draw(FxDraw.Ctx ctx, float ox, float oy, float oz, Vec3 world, long seed, boolean red, float age) {
        draw(ctx, ox, oy, oz, world, seed, red, age, 0.0F, 0.0F);
    }

    private static void box(VertexConsumer out, PoseStack.Pose pose, float ox, float oy, float oz, BoltShape.Run r, float w,
                            int argb) {
        float h = w * 0.5F;
        float x = ox + r.x();
        float y = oy + r.y();
        float z = oz + r.z();
        switch (r.axis()) {
            case 0 -> FxDraw.box(out, pose, x - h, y - h, z - h, x + h, y + r.length() + h, z + h, argb);
            case 1 -> FxDraw.box(out, pose, x - h, y - h, z - h, x + r.length() + h, y + h, z + h, argb);
            default -> FxDraw.box(out, pose, x - h, y - h, z - h, x + h, y + h, z + r.length() + h, argb);
        }
    }

    /** The ground flash: a ring, the ground light and eight sparks, on the world's texel grid. */
    private static void ground(VertexConsumer out, FxDraw.Ctx ctx, Vec3 world, int core, int glow, long seed, float age) {
        double y = world.y + 0.02;
        float ringA = BoltTimeline.ringAlpha(age);
        if (ringA > 0.0F) {
            float rr = BoltTimeline.ringRadius(age);
            FxDraw.groundAnnulus(out, ctx, world.x, y, world.z, rr - 1.5F * FxDraw.PX, rr + 1.5F * FxDraw.PX,
                    FxDraw.argb(core, ringA * 0.95F));
        }
        float g = BoltTimeline.groundAlpha(age);
        if (g > 0.0F) {
            FxDraw.groundAnnulus(out, ctx, world.x, y - 0.005, world.z, 0.0F, 0.6F, FxDraw.argb(glow, 0.55F * g));
            FxDraw.groundAnnulus(out, ctx, world.x, y - 0.005, world.z, 0.6F, 1.2F, FxDraw.argb(glow, 0.3F * g));
        }
        if (age < 10.0F) {
            CanonRandom rng = new CanonRandom(seed + 99);
            int argb = FxDraw.argb(core, 1.0F);
            for (int i = 0; i < BoltTimeline.SPARKS; i++) {
                double ang = 2 * Math.PI * (i + rng.f() * 0.5) / BoltTimeline.SPARKS;
                double sp = 0.12 + 0.1 * rng.f();
                double vy = 0.25 + 0.15 * rng.f();
                double py = 0.05 + vy * age - 0.04 * age * age;
                if (py > 0.0) {
                    FxDraw.squareAt(out, ctx, world.x + Math.cos(ang) * sp * age, world.y + py,
                            world.z + Math.sin(ang) * sp * age, FxDraw.PX, argb);
                }
            }
        }
    }

    /** The frame's clock (FxClock ticks with the partial tick) the ages are measured on. */
    public static float now() {
        return now;
    }

    public static int drawn() {
        return ALLOWED.size();
    }

    public static void clear() {
        FIRST_SEEN.clear();
        VIRTUAL.clear();
        ALLOWED.clear();
        MARKS.clear();
        ClusterCasts.clear();
        dirty = true;
    }
}
