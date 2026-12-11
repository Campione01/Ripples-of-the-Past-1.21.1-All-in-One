package rotp.addons.twoh.client.canonfx.wind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonFxSounds;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.fx.WhirlwindFxOptions;

/**
 * The whirlwind (CANON-FX.md 3.2): during the lead-in a pixel ring on the ground with dust hopping on it, so the target
 * sees it coming; then a column of square dust in three spiralling bands and three wind arcs. At most
 * {@link #MOTE_CAP} motes in all: with several whirlwinds each takes its share. A mini tornado (the Heaven Armament's,
 * CANON-FX.md 13.2) is the column made small in white-grey ({@link MiniTornadoShapes}), lit by the world where its motes
 * are ({@link MiniTornadoLit}), with a two-shade ring on the ground and a cushion under each body it holds.
 */
@OnlyIn(Dist.CLIENT)
public final class WhirlwindFx {
    public static final int MOTE_CAP = 600;
    static final int WHITE = 0xE8F0F2;
    static final int GREY = 0xB9C3C8;
    private static final int FALLBACK_DUST = 0x7B8A70;

    /** How far from the axis a held body's feet may be (the server keeps them on it, a block up). */
    static final double HELD_REACH = 0.35;
    static final double HELD_TOP = 1.6;

    /**
     * One whirlwind: where, its radius, lead-in and column ticks, its start (FxClock ticks), seed, ground colour, and
     * whether it is a mini tornado.
     */
    public record Wind(Vec3 at, float radius, int lead, int live, long start, long seed, int dust, boolean mini) {}

    /** A body a mini tornado holds: its feet, half its width, how high its feet are over the cast point. */
    public record Held(Vec3 feet, float halfWidth, float lift) {}

    private static final List<Wind> WINDS = new ArrayList<>();
    private static long playedUpTo = Long.MIN_VALUE;

    private WhirlwindFx() {}

    /** The message's entry point (A2). */
    public static void start(ClientLevel level, double x, double y, double z, WhirlwindFxOptions o) {
        long now = FxClock.ticks(level);
        BlockPos below = BlockPos.containing(x, y - 0.5, z);
        BlockState state = level.getBlockState(below);
        int dust = state.isAir() ? FALLBACK_DUST : state.getMapColor(level, below).col;
        if (dust == MapColor.NONE.col) {
            dust = FALLBACK_DUST;
        }
        long seed = (long) Math.floor(x * 16) * 73856093L ^ (long) Math.floor(z * 16) * 19349663L ^ now;
        WINDS.add(new Wind(new Vec3(x, y, z), o.radius(), o.leadTicks(), o.liveTicks(), now, seed, dust, o.mini()));
    }

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        WINDS.removeIf(w -> now - w.start > w.lead + w.live + 2);
        for (Wind w : WINDS) {
            long rise = w.start + w.lead;
            if (now == rise && rise > playedUpTo) {
                CanonFxSounds.at(CanonFxSounds.WHIRLWIND, w.at, 1.0F);
            }
        }
        playedUpTo = now;
    }

    public static void render(FxDraw.Ctx ctx, float now) {
        if (WINDS.isEmpty()) {
            return;
        }
        int share = Math.min(WindShapes.MOTES, MOTE_CAP / WINDS.size());
        VertexConsumer out = ctx.translucent();
        Minecraft mc = Minecraft.getInstance();
        for (Wind w : WINDS) {
            float t = now - w.start;
            if (w.mini) {
                if (mc.level != null && t >= w.lead) {
                    mini(out, ctx, mc.level, w, t - w.lead, Math.min(MiniTornadoShapes.MOTES, share),
                            held(mc.level, w, mc.getTimer().getGameTimeDeltaPartialTick(false)));
                }
            } else if (t < w.lead) {
                ring(out, ctx, w, t);
            } else {
                column(out, ctx, w, t - w.lead, share);
            }
        }
    }

    private static void ring(VertexConsumer out, FxDraw.Ctx ctx, Wind w, float t) {
        float rr = WindShapes.ringRadius(w.radius, t, w.lead);
        float pulse = WindShapes.ringPulse(t);
        FxDraw.groundAnnulus(out, ctx, w.at.x, w.at.y + 0.02, w.at.z, rr - FxDraw.PX, rr + FxDraw.PX,
                FxDraw.argb(WHITE, 0.85F * pulse));
        int dust = FxDraw.argb(w.dust, 1.0F);
        for (int i = 0; i < 6; i++) {
            double a = 2 * Math.PI * i / 6 + 0.3;
            double hop = 0.25 * Math.abs(Math.sin(t * 0.9 + i));
            FxDraw.squareAt(out, ctx, w.at.x + Math.cos(a) * rr, w.at.y + 0.1 + hop, w.at.z + Math.sin(a) * rr, FxDraw.PX,
                    dust);
        }
    }

    private static void column(VertexConsumer out, FxDraw.Ctx ctx, Wind w, float tc, int count) {
        float fade = WindShapes.columnFade(tc, w.live);
        if (fade <= 0.0F) {
            return;
        }
        float[] m = WindShapes.mote(w.seed, count, w.radius, tc);
        int[] colours = {WHITE, GREY, w.dust};
        for (int i = 0; i < count; i++) {
            float half = m[i * 5 + 3] * FxDraw.PX * 0.5F;
            int argb = FxDraw.argb(colours[(int) m[i * 5 + 4]], 0.9F * fade);
            FxDraw.squareAt(out, ctx, w.at.x + m[i * 5], w.at.y + m[i * 5 + 2], w.at.z + m[i * 5 + 1], half, argb);
        }
        int arc = FxDraw.argb(WHITE, 0.6F * fade);
        for (int b = 0; b < WindShapes.ARCS; b++) {
            float hb = 1.2F + b * 2.0F;
            float rad = w.radius * (0.55F + 0.45F * hb / WindShapes.COLUMN_HEIGHT) * 1.05F;
            double a0 = b * 1.7 + 2 * Math.PI * tc / WindShapes.TURN_TICKS;
            for (int s = 0; s < WindShapes.ARC_POINTS; s++) {
                double ang = a0 + (s / (double) WindShapes.ARC_POINTS) * (2 * Math.PI / 3);
                FxDraw.squareAt(out, ctx, w.at.x + Math.cos(ang) * rad, w.at.y + hb + 0.15 * Math.sin(ang * 2),
                        w.at.z + Math.sin(ang) * rad, FxDraw.PX, arc);
            }
        }
    }

    /**
     * The mini tornado (MiniTornadoShapes, the prototype's classic picture): the ground ring, the column's first
     * {@code count} motes up to the risen height, its two arcs, and under each held body a turning ring, jets from the
     * ground and streaks up its sides; every mote thinned near the eye and lit by the world where it is.
     */
    private static void mini(VertexConsumer out, FxDraw.Ctx ctx, ClientLevel level, Wind w, float tc, int count, List<Held> held) {
        float fade = MiniTornadoShapes.fade(tc, w.live);
        if (fade <= 0.0F) {
            return;
        }
        double ry = w.at.y + 0.02;
        MiniTornadoLit.groundAnnulus(out, ctx, level, w.at.x, ry, w.at.z, w.radius - FxDraw.PX, w.radius,
                FxDraw.argb(MiniTornadoShapes.RING_INNER, MiniTornadoShapes.RING_ALPHA * fade));
        MiniTornadoLit.groundAnnulus(out, ctx, level, w.at.x, ry, w.at.z, w.radius, w.radius + FxDraw.PX,
                FxDraw.argb(MiniTornadoShapes.RING_OUTER, MiniTornadoShapes.RING_ALPHA * fade));
        float[] m = MiniTornadoShapes.motes(w.seed, w.radius, tc);
        float top = MiniTornadoShapes.reach(tc);
        for (int i = 0; i < count; i++) {
            if (m[i * 5 + 2] > top) {
                continue;
            }
            miniMote(out, ctx, level, w.at.x + m[i * 5], w.at.y + m[i * 5 + 2], w.at.z + m[i * 5 + 1], (int) m[i * 5 + 3],
                    MiniTornadoShapes.COLOURS[(int) m[i * 5 + 4]], MiniTornadoShapes.MOTE_ALPHA * fade);
        }
        for (int b = 0; b < MiniTornadoShapes.ARCS; b++) {
            if (MiniTornadoShapes.arcHeight(b) > top) {
                continue;
            }
            for (int s = 0; s < MiniTornadoShapes.ARC_POINTS; s++) {
                float[] p = MiniTornadoShapes.arcPoint(b, s, w.radius, tc);
                miniMote(out, ctx, level, w.at.x + p[0], w.at.y + p[1], w.at.z + p[2], MiniTornadoShapes.ARC_SIZE,
                        MiniTornadoShapes.COLOURS[MiniTornadoShapes.ARC_COLOUR], MiniTornadoShapes.ARC_ALPHA * fade);
            }
        }
        for (Held h : held) {
            if (h.lift < MiniTornadoShapes.MIN_LIFT) {
                continue;
            }
            Vec3 f = h.feet;
            for (int i = 0; i < MiniTornadoShapes.HOLD_RING; i++) {
                float[] p = MiniTornadoShapes.holdRing(i, h.halfWidth, tc);
                miniMote(out, ctx, level, f.x + p[0], f.y + p[1], f.z + p[2], MiniTornadoShapes.HOLD_RING_SIZE,
                        MiniTornadoShapes.COLOURS[(int) p[3]], MiniTornadoShapes.HOLD_RING_ALPHA * fade);
            }
            for (int j = 0; j < MiniTornadoShapes.JETS; j++) {
                for (int s = 0; s < MiniTornadoShapes.JET_MOTES; s++) {
                    float[] p = MiniTornadoShapes.jet(j, s, h.halfWidth, h.lift, tc);
                    miniMote(out, ctx, level, f.x + p[0], f.y + p[1], f.z + p[2], MiniTornadoShapes.JET_SIZE,
                            MiniTornadoShapes.COLOURS[MiniTornadoShapes.JET_COLOUR], MiniTornadoShapes.JET_ALPHA * fade * p[3]);
                }
            }
            for (int j = 0; j < MiniTornadoShapes.STREAKS; j++) {
                for (int s = 0; s < MiniTornadoShapes.STREAK_MOTES; s++) {
                    float[] p = MiniTornadoShapes.streak(j, s, h.halfWidth, tc);
                    miniMote(out, ctx, level, f.x + p[0], f.y + p[1], f.z + p[2], MiniTornadoShapes.STREAK_SIZE,
                            MiniTornadoShapes.COLOURS[MiniTornadoShapes.STREAK_COLOUR], MiniTornadoShapes.STREAK_ALPHA * fade * p[3]);
                }
            }
        }
    }

    private static void miniMote(VertexConsumer out, FxDraw.Ctx ctx, ClientLevel level, double x, double y, double z, int size,
                                 int rgb, float alpha) {
        double dx = x - ctx.camera().x;
        double dy = y - ctx.camera().y;
        double dz = z - ctx.camera().z;
        float a = alpha * MiniTornadoShapes.eyeFade(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (a < MiniTornadoShapes.EYE_CUT) {
            return;
        }
        MiniTornadoLit.squareAt(out, ctx, level, x, y, z, size * FxDraw.PX * 0.5F, FxDraw.argb(rgb, a));
    }

    /**
     * The living bodies a mini tornado holds: the server keeps them on its axis a block up (TwohArmamentTornado), so the
     * bodies whose feet are within {@link #HELD_REACH} of the axis and above the ground, at most four.
     */
    public static List<Held> held(ClientLevel level, Wind w, float partial) {
        List<Held> out = new ArrayList<>();
        AABB box = new AABB(w.at.x - 0.5, w.at.y, w.at.z - 0.5, w.at.x + 0.5, w.at.y + HELD_TOP + 0.5, w.at.z + 0.5);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            Vec3 p = e.getPosition(partial);
            double lift = p.y - w.at.y;
            if (Math.abs(p.x - w.at.x) > HELD_REACH || Math.abs(p.z - w.at.z) > HELD_REACH || lift < MiniTornadoShapes.MIN_LIFT
                    || lift > HELD_TOP) {
                continue;
            }
            out.add(new Held(p, e.getBbWidth() * 0.5F, (float) lift));
            if (out.size() == 4) {
                break;
            }
        }
        return out;
    }

    public static int active() {
        return WINDS.size();
    }

    /** The whirlwinds now, read-only (the realistic version reads them). */
    public static List<Wind> winds() {
        return Collections.unmodifiableList(WINDS);
    }

    public static void clear() {
        WINDS.clear();
    }
}
