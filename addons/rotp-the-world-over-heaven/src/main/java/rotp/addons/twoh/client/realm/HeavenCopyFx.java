package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.realm.RealmRealityCopy;

/**
 * The reality copy's picture (REALM-FX.md 11.4, phase B3), fed by the backend's COPY frames (HeavenRealmReceiver):
 * in the realm, the copy being built and then standing (HeavenCopy's draws: fragments of the rim as block models,
 * squares crumbling off it, and while it builds the front's ring, lit band, curtain and rising squares); in the origin
 * world during the lead-in, the cast's tell of what will be copied (the copy radius lit on the ground behind the sweep,
 * the block grid shimmering in its wake, the copy volume's curtain rising). The classic look is drawn here; the
 * realistic one (RealCopy) takes {@link #live}. The blocks themselves are the server's, synced as any block.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenCopyFx {
    /** The band's texel-grid edges: one block in the texture's 16 x 16 (its outer texels lit), repeated along a run. */
    static final ResourceLocation GRID = HeavenRealm.id("textures/environment/heaven/copy_grid.png");
    /** While a layer is still being filled (a big copy takes many ticks a layer), all its slices are found again over
     *  this many ticks, a share each tick. */
    static final int BAND_REFRESH_TICKS = 10;
    /** The tell's ground ring: two segments a block, out to a copy radius of 257. */
    static final int TELL_RING_SEGMENTS_MAX = 3232;

    /** A copy in the realm this client is in. */
    static final class Copy {
        final UUID session;
        final BlockPos arena;
        final RealmRealityCopy.Shape shape;
        final List<HeavenCopy.Fragment> table;
        final HeavenCopyBand.Columns columns;
        int targetLayer;
        double shown;
        double previous;
        double openedTicks;
        long frameClock;
        long completeClock = -1;
        int bandLayer = Integer.MIN_VALUE;
        long bandTick;
        int nextSlice;
        final List<?>[] slices;
        List<float[]> bandRuns = List.of();

        Copy(RealmFxPayload.CopyFrame f) {
            session = f.sessionId();
            arena = f.arenaCenter();
            shape = HeavenCopy.shape(f.radius(), f.depth(), f.height(), f.edgeSeed());
            table = HeavenCopy.fragments(shape);
            columns = HeavenCopy.columns(shape);
            slices = new List<?>[columns.slices()];
            shown = previous = targetLayer = f.layer();
        }

        Vec3 corner() {
            return new Vec3(arena.getX(), arena.getY(), arena.getZ());
        }
    }

    /** The cast's tell in the origin world: what the lead-in will copy. */
    record Tell(int casterId, BlockPos source, int radius, int height) {}

    /** The ground's top at a column (the heightmap's) and the build's bottom, which a column with nothing loaded gives. */
    interface Ground {
        int top(int x, int z);

        int bottom();

        static Ground of(ClientLevel level) {
            return new Ground() {
                @Override
                public int top(int x, int z) {
                    return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                }

                @Override
                public int bottom() {
                    return level.getMinBuildHeight();
                }
            };
        }
    }

    /** What the realistic look needs at a moment. */
    public record Live(RealmRealityCopy.Shape shape, List<HeavenCopy.Fragment> table, Vec3 arena, double front,
                       double ticks, double sinceComplete) {}

    @Nullable private static Copy copy;
    @Nullable private static Tell tell;

    private HeavenCopyFx() {}

    // ---- the backend's frames ----

    /** One COPY frame: openedTicks -1 is the lead-in's (origin world), 0 or more the session's (the realm). */
    public static void accept(int casterId, RealmFxPayload.CopyFrame f) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = FxClock.ticks(level);
        if (f.phase() == RealmFxPayload.CopyPhase.CANCEL) {
            tell = null;
            if (copy != null && copy.session.equals(f.sessionId())) copy = null;
            return;
        }
        if (f.openedTicks() < 0 || !HeavenRealm.isRealm(level)) {
            tell = new Tell(casterId, f.sourceCenter(), f.radius(), f.height());
            return;
        }
        tell = null;
        if (copy == null || !copy.session.equals(f.sessionId())) {
            copy = new Copy(f);
        }
        copy.targetLayer = f.layer();
        copy.openedTicks = f.openedTicks();
        copy.frameClock = now;
        if (f.phase() == RealmFxPayload.CopyPhase.COMPLETE && copy.completeClock < 0) {
            copy.completeClock = now;
        }
    }

    public static void tick(ClientLevel level) {
        if (copy != null) {
            if (!HeavenRealm.isRealm(level)) {
                copy = null;
            } else {
                copy.previous = copy.shown;
                copy.shown = HeavenCopy.easedFront(copy.shown, copy.targetLayer);
            }
        }
        if (tell != null && (HeavenRealm.isRealm(level) || HeavenRealmState.cast() == null)) {
            tell = null;
        }
    }

    public static void clear() {
        copy = null;
        tell = null;
    }

    public static boolean active() {
        return copy != null;
    }

    @Nullable
    public static Live live(ClientLevel level, float partial) {
        Copy c = copy;
        if (c == null) return null;
        long now = FxClock.ticks(level);
        double ticks = c.openedTicks + (now - c.frameClock) + partial;
        double since = c.completeClock < 0 ? -1.0 : now - c.completeClock + partial;
        double front = Mth.lerp(partial, c.previous, c.shown);
        return new Live(c.shape, c.table, c.corner(), front, ticks, since);
    }

    // ---- the classic look ----

    /** In the world pass (after the translucent terrain): the copy's draws in the classic look. */
    public static void render(FxDraw.Ctx ctx, ClientLevel level, float partial) {
        Live l = live(level, partial);
        if (l == null) return;
        List<HeavenCopy.Prim> prims = HeavenCopy.frame(l.shape(), l.table(), l.arena(), l.front(), l.ticks(), l.sinceComplete(), false);
        List<float[]> runs = HeavenCopy.frontAlpha(l.sinceComplete()) > 0 ? bandRuns(level, copy, l.front()) : List.of();
        fragments(ctx, level, l, prims);
        VertexConsumer glass = ctx.translucent();
        for (HeavenCopy.Prim p : prims) {
            switch (p.kind()) {
                case RIM_MOTE -> FxDraw.squareAt(glass, ctx, p.at().x, p.at().y, p.at().z, (float) (p.size() / 2),
                        FxDraw.argb(blockColour(level, l, p), (float) p.alpha()));
                case RING -> ring(glass, ctx, l, p);
                default -> { }
            }
        }
        VertexConsumer add = ctx.additive();
        for (HeavenCopy.Prim p : prims) {
            switch (p.kind()) {
                // the rising squares add their light (as the approved picture, realm55_mock.front_motes)
                case RISE_MOTE -> FxDraw.squareAt(add, ctx, p.at().x, p.at().y, p.at().z, (float) (p.size() / 2),
                        FxDraw.premultiply(p.rgb(), (float) p.alpha()));
                case BAND -> band(add, ctx, l, runs, p);
                case CURTAIN -> curtain(add, ctx, l, p, false);
                default -> { }
            }
        }
        for (HeavenCopy.Prim p : prims) {
            if (p.kind() == HeavenCopy.Kind.BAND) {
                RenderType gridType = RenderType.eyes(GRID);
                grid(ctx.buffers().getBuffer(gridType), ctx, l, runs, p);
                if (ctx.buffers() instanceof MultiBufferSource.BufferSource source) source.endBatch(gridType);
            }
        }
    }

    /** The rim's fragments: the block model of the rim column's block at its layer, tumbling, at its size. */
    static void fragments(FxDraw.Ctx ctx, ClientLevel level, Live l, List<HeavenCopy.Prim> prims) {
        MultiBufferSource buffers = ctx.buffers();
        PoseStack ps = new PoseStack();
        ps.last().pose().set(ctx.pose().pose());
        ps.last().normal().set(ctx.pose().normal());
        var blocks = Minecraft.getInstance().getBlockRenderer();
        boolean any = false;
        for (HeavenCopy.Prim p : prims) {
            if (p.kind() != HeavenCopy.Kind.FRAGMENT) continue;
            BlockState state = rimBlock(level, l, p);
            if (state == null) continue;
            ps.pushPose();
            ps.translate(ctx.rx(p.at().x), ctx.ry(p.at().y), ctx.rz(p.at().z));
            ps.mulPose(Axis.YP.rotation((float) p.rot()[0]));
            ps.mulPose(Axis.XP.rotation((float) p.rot()[1]));
            ps.mulPose(Axis.ZP.rotation((float) p.rot()[2]));
            ps.scale((float) p.size(), (float) p.size(), (float) p.size());
            ps.translate(-0.5F, -0.5F, -0.5F);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(p.at()));
            blocks.renderSingleBlock(state, ps, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            ps.popPose();
            any = true;
        }
        if (any && buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(Sheets.solidBlockSheet());
            source.endBatch(Sheets.cutoutBlockSheet());
            source.endBatch(Sheets.translucentCullBlockSheet());
        }
    }

    /** The block a fragment or mote shows: the rim column's at its layer under the ground's top (or the first below). */
    @Nullable
    static BlockState rimBlock(ClientLevel level, Live l, HeavenCopy.Prim p) {
        int top = (int) l.arena().y - 1;
        for (int y = top - p.layer(); y >= top - l.shape().depth() - 1; y--) {
            BlockState s = level.getBlockState(new BlockPos(p.rim()[0], y, p.rim()[1]));
            if (!s.isAir() && s.getRenderShape() == RenderShape.MODEL) return s;
        }
        return null;
    }

    static int blockColour(ClientLevel level, Live l, HeavenCopy.Prim p) {
        BlockState s = rimBlock(level, l, p);
        if (s == null) return 0x6B5A48;
        int c = s.getMapColor(level, new BlockPos(p.rim()[0], (int) l.arena().y - 1 - p.layer(), p.rim()[1])).col;
        return c == 0 ? 0x6B5A48 : c;
    }

    /** The ring at the front: 2-pixel squares on the copy radius (the prototype's 4.5 a block of circumference). */
    static void ring(VertexConsumer out, FxDraw.Ctx ctx, Live l, HeavenCopy.Prim p) {
        double cx = l.arena().x + 0.5, cz = l.arena().z + 0.5;
        int argb = FxDraw.argb(p.rgb(), (float) (0.85 * p.alpha()));
        for (int i = 0; i < p.points(); i++) {
            double a = 2 * Math.PI * i / p.points();
            FxDraw.squareAt(out, ctx, cx + p.radius() * Math.cos(a), p.y(), cz + p.radius() * Math.sin(a), (float) HeavenCopy.PX, argb);
        }
    }

    /**
     * The runs of the placed blocks' open faces within the two layers under the front (HeavenCopyBand): all its slices
     * when the front's whole layer changes; while the copy builds (the server fills a layer of a big copy over many
     * ticks), a share of them each tick, every slice once in BAND_REFRESH_TICKS.
     */
    @SuppressWarnings("unchecked")
    static List<float[]> bandRuns(ClientLevel level, @Nullable Copy c, double front) {
        if (c == null) return List.of();
        int layer = (int) Math.floor(front);
        long now = FxClock.ticks(level);
        int ax = c.arena.getX(), ay = c.arena.getY(), az = c.arena.getZ();
        if (layer != c.bandLayer) {
            HeavenCopyBand.Cells cells = cells(level);
            for (int s = 0; s < c.slices.length; s++) c.slices[s] = HeavenCopyBand.slice(cells, c.columns, ax, ay, az, layer, s);
            c.bandLayer = layer;
            c.nextSlice = 0;
        } else if (c.completeClock < 0 && now != c.bandTick) {
            HeavenCopyBand.Cells cells = cells(level);
            int share = Math.max(1, Mth.ceil(c.slices.length / (float) BAND_REFRESH_TICKS));
            for (int k = 0; k < share; k++) {
                c.slices[c.nextSlice] = HeavenCopyBand.slice(cells, c.columns, ax, ay, az, layer, c.nextSlice);
                c.nextSlice = (c.nextSlice + 1) % c.slices.length;
            }
        } else {
            return c.bandRuns;
        }
        c.bandTick = now;
        List<float[]> all = new ArrayList<>();
        for (List<?> s : c.slices) all.addAll((List<float[]>) s);
        c.bandRuns = all;
        return all;
    }

    /** The level's blocks for the band, one chunk looked up at a time. */
    static HeavenCopyBand.Cells cells(ClientLevel level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk[] chunk = new LevelChunk[1];
        int[] at = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        return (x, y, z) -> {
            if (level.isOutsideBuildHeight(y)) return HeavenCopyBand.AIR;
            if (chunk[0] == null || at[0] != x >> 4 || at[1] != z >> 4) {
                at[0] = x >> 4;
                at[1] = z >> 4;
                chunk[0] = level.getChunk(at[0], at[1]);
            }
            BlockState s = chunk[0].getBlockState(pos.set(x, y, z));
            return s.isAir() ? HeavenCopyBand.AIR : s.canOcclude() ? HeavenCopyBand.OCCLUDES : HeavenCopyBand.SEE_THROUGH;
        };
    }

    static final int BAND_TINT = HeavenCopy.mix(HeavenCopy.LIGHT_PURPLE, 0.8, HeavenCopy.RIM_WHITE, 0.2);
    static final int BAND_EDGE = HeavenCopy.mix(HeavenCopy.RIM_WHITE, 0.6, HeavenCopy.LIGHT_PURPLE, 0.4);
    static final float BAND_LIFT = 0.002F;

    /** The just-placed blocks lit (classic): three steps on the runs (their texel grid's edges are {@link #grid}). */
    static void band(VertexConsumer out, FxDraw.Ctx ctx, Live l, List<float[]> runs, HeavenCopy.Prim p) {
        // the runs were found at the front's whole layer; the eased front sits a fraction above it
        double shift = p.y() - (l.arena().y + Math.floor(l.front()) + 1.0);
        double ax = l.arena().x, ay = l.arena().y, az = l.arena().z;
        for (float[] f : runs) {
            if (f[8] == 1) {
                double[] lv = HeavenCopy.band(f[6] + shift, false);
                if (lv[0] <= 0) continue;
                float y = ctx.ry(ay + f[1]) + BAND_LIFT;
                float x0 = ctx.rx(ax + f[0]), x1 = ctx.rx(ax + f[3]), z0 = ctx.rz(az + f[2]), z1 = ctx.rz(az + f[5]);
                FxDraw.quad(out, ctx.pose(), x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                        FxDraw.premultiply(BAND_TINT, (float) (lv[0] * p.alpha())), 0, 1, 0);
                continue;
            }
            // a side: strips between the steps (0.5, 1.0, 1.6 under the front)
            double top = ay + f[4], bottom = ay + f[1];
            double frontY = p.y();
            List<Double> ys = new ArrayList<>();
            ys.add(bottom);
            for (double b : new double[] {0.5, 1.0, 1.6}) {
                double yc = frontY - b;
                if (yc > bottom && yc < top) ys.add(yc);
            }
            ys.add(top);
            ys.sort(Double::compare);
            for (int i = 0; i + 1 < ys.size(); i++) {
                double y0 = ys.get(i), y1 = ys.get(i + 1);
                double[] lv = HeavenCopy.band(frontY - 0.5 * (y0 + y1), false);
                if (lv[0] <= 0) continue;
                side(out, ctx, ax + f[0], az + f[2], ax + f[3], az + f[5], y0, y1,
                        FxDraw.premultiply(BAND_TINT, (float) (lv[0] * p.alpha())));
            }
        }
    }

    /** One strip of a side run from (xa, za) to (xb, zb) (xa = xb: a west or east wall), both faces. */
    static void side(VertexConsumer out, FxDraw.Ctx ctx, double xa, double za, double xb, double zb, double y0, double y1,
                     int argb) {
        float lift = BAND_LIFT;
        if (xa == xb) {
            float x = ctx.rx(xa);
            FxDraw.quad(out, ctx.pose(), x - lift, ctx.ry(y0), ctx.rz(za), x - lift, ctx.ry(y1), ctx.rz(za), x - lift,
                    ctx.ry(y1), ctx.rz(zb), x - lift, ctx.ry(y0), ctx.rz(zb), argb, 1, 0, 0);
            FxDraw.quad(out, ctx.pose(), x + lift, ctx.ry(y0), ctx.rz(zb), x + lift, ctx.ry(y1), ctx.rz(zb), x + lift,
                    ctx.ry(y1), ctx.rz(za), x + lift, ctx.ry(y0), ctx.rz(za), argb, 1, 0, 0);
        } else {
            float z = ctx.rz(za);
            FxDraw.quad(out, ctx.pose(), ctx.rx(xa), ctx.ry(y0), z - lift, ctx.rx(xb), ctx.ry(y0), z - lift, ctx.rx(xb),
                    ctx.ry(y1), z - lift, ctx.rx(xa), ctx.ry(y1), z - lift, argb, 0, 0, 1);
            FxDraw.quad(out, ctx.pose(), ctx.rx(xb), ctx.ry(y0), z + lift, ctx.rx(xa), ctx.ry(y0), z + lift, ctx.rx(xa),
                    ctx.ry(y1), z + lift, ctx.rx(xb), ctx.ry(y1), z + lift, argb, 0, 0, 1);
        }
    }

    /**
     * The top runs' texel-grid edges within a block of the front (classic): one quad a run with the grid texture, u and
     * v in blocks, so each block of the run shows its outer texel row on every side, as four strips a face did.
     */
    static void grid(VertexConsumer out, FxDraw.Ctx ctx, Live l, List<float[]> runs, HeavenCopy.Prim p) {
        double shift = p.y() - (l.arena().y + Math.floor(l.front()) + 1.0);
        double ax = l.arena().x, ay = l.arena().y, az = l.arena().z;
        for (float[] f : runs) {
            if (f[8] != 1) continue;
            double[] lv = HeavenCopy.band(f[6] + shift, false);
            if (lv[1] <= 0) continue;
            int argb = FxDraw.premultiply(BAND_EDGE, (float) (lv[1] * p.alpha()));
            float y = ctx.ry(ay + f[1]) + BAND_LIFT + 0.001F;
            float x0 = ctx.rx(ax + f[0]), x1 = ctx.rx(ax + f[3]), z0 = ctx.rz(az + f[2]), z1 = ctx.rz(az + f[5]);
            float u = f[3] - f[0], v = f[5] - f[2];
            FxDraw.vertex(out, ctx.pose(), x0, y, z0, 0, 0, argb, 0, 1, 0);
            FxDraw.vertex(out, ctx.pose(), x0, y, z1, 0, v, argb, 0, 1, 0);
            FxDraw.vertex(out, ctx.pose(), x1, y, z1, u, v, argb, 0, 1, 0);
            FxDraw.vertex(out, ctx.pose(), x1, y, z0, u, 0, argb, 0, 1, 0);
        }
    }

    /** The curtain on the copy radius from the ground to the front: four steps (classic), one wall seen from both sides. */
    static void curtain(VertexConsumer out, FxDraw.Ctx ctx, Live l, HeavenCopy.Prim p, boolean real) {
        double cx = l.arena().x + 0.5, cz = l.arena().z + 0.5;
        double y0 = p.y0(), y1 = p.y();
        if (y1 <= y0) return;
        int seg = Math.max(48, (int) Math.ceil(p.radius() * 2 * Math.PI / 1.5));
        int steps = 4;
        for (int s = 0; s < steps; s++) {
            double ya = y0 + (y1 - y0) * s / steps, yb = y0 + (y1 - y0) * (s + 1) / steps;
            double v = HeavenCopy.curtain((s + 0.5) / steps, real) * p.alpha();
            int argb = FxDraw.premultiply(p.rgb(), (float) v);
            for (int i = 0; i < seg; i++) {
                double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
                float xa = ctx.rx(cx + p.radius() * Math.cos(a0)), za = ctx.rz(cz + p.radius() * Math.sin(a0));
                float xb = ctx.rx(cx + p.radius() * Math.cos(a1)), zb = ctx.rz(cz + p.radius() * Math.sin(a1));
                FxDraw.quad(out, ctx.pose(), xa, ctx.ry(ya), za, xb, ctx.ry(ya), zb, xb, ctx.ry(yb), zb, xa, ctx.ry(yb), za, argb, 0, 1, 0);
                FxDraw.quad(out, ctx.pose(), xa, ctx.ry(yb), za, xb, ctx.ry(yb), zb, xb, ctx.ry(ya), zb, xa, ctx.ry(ya), za, argb, 0, 1, 0);
            }
        }
    }

    // ---- the cast's tell (origin world, classic only) ----

    /**
     * During the lead-in (HeavenCastFx): the copy radius, the shimmer behind the sweep, the copy volume's curtain. The
     * sweep goes out to the cast's pull radius; a copy reaching past it shows its ring when the sweep ends there.
     */
    static void renderTell(ClientLevel level, FxDraw.Ctx ctx, Vec3 centre, float castTicks, float fade, float pullRadius) {
        if (tell == null || !HeavenSky55.evolved() || fade <= 0) return;
        renderTell(Ground.of(level), ctx, ctx.additive(), centre, castTicks, fade, pullRadius);
    }

    /** The tell's draws into {@code add} (the additive light), over {@code ground}. */
    static void renderTell(Ground ground, FxDraw.Ctx ctx, VertexConsumer add, Vec3 centre, float castTicks, float fade,
                           float pullRadius) {
        Tell t = tell;
        if (t == null || !HeavenSky55.evolved() || fade <= 0) return;
        float sweep = HeavenRealmTimeline.sweepRadius(castTicks, pullRadius);
        int r = t.radius();
        if (castTicks > HeavenCopy.tellPassed(r, pullRadius)) {
            groundRing(ground, add, ctx, centre, r, 1.5 / 16, FxDraw.premultiply(HeavenCopy.LIGHT_PURPLE, 0.75F * fade));
            groundRing(ground, add, ctx, centre, r, 0.5 / 16, FxDraw.premultiply(HeavenCopy.RIM_WHITE, 0.6F * fade));
        }
        int cx = Mth.floor(centre.x), cz = Mth.floor(centre.z);
        double fx = centre.x - cx, fz = centre.z - cz;
        // only the ring the shimmer can be in (up to 6 behind the sweep, inside the copy), with a block to spare
        double outer = Math.min(sweep, r) + 1.0, inner = Math.max(0.0, sweep - 7.0);
        for (int dz = Math.max(-r, (int) Math.floor(fz - 0.5 - outer)); dz <= Math.min(r, (int) Math.ceil(fz - 0.5 + outer)); dz++) {
            double zc = dz + 0.5 - fz;
            double o2 = outer * outer - zc * zc;
            if (o2 < 0) continue;
            double xo = Math.sqrt(o2);
            double i2 = inner * inner - zc * zc;
            double xi = i2 > 0 ? Math.sqrt(i2) : -1.0;
            int gapEnd = xi > 0 ? (int) Math.ceil(fx - 0.5 + xi) - 1 : Integer.MIN_VALUE;
            for (int dx = Math.max(-r, (int) Math.floor(fx - 0.5 - xo)); dx <= Math.min(r, (int) Math.ceil(fx - 0.5 + xo)); dx++) {
                double xc = dx + 0.5 - fx;
                if (xi > 0 && xc > -xi && xc < xi) {
                    dx = Math.max(dx, gapEnd);
                    continue;
                }
                double rr = Math.hypot(xc, zc);
                double lv = HeavenCopy.tellShimmer(sweep - rr, rr, r);
                if (lv <= 0) continue;
                int top = ground.top(cx + dx, cz + dz);
                if (top <= ground.bottom()) continue;
                float y = ctx.ry(top) + 0.004F;
                float x0 = ctx.rx(cx + dx), z0 = ctx.rz(cz + dz), tx = 1.0F / 16.0F;
                int argb = FxDraw.premultiply(HeavenCopy.LIGHT_PURPLE, (float) lv * fade);
                // the block's texel-grid edges at x = 0 and z = 0 (the prototype's tex 0 rows)
                FxDraw.quad(add, ctx.pose(), x0, y, z0, x0, y, z0 + 1, x0 + tx, y, z0 + 1, x0 + tx, y, z0, argb, 0, 1, 0);
                FxDraw.quad(add, ctx.pose(), x0 + tx, y, z0, x0 + tx, y, z0 + tx, x0 + 1, y, z0 + tx, x0 + 1, y, z0, argb, 0, 1, 0);
            }
        }
        double k = HeavenCopy.tellRise(castTicks, r, pullRadius);
        if (k > 0) {
            double y0 = centre.y;
            double y1 = y0 + t.height() * k;
            int seg = Math.max(48, (int) Math.ceil(r * 2 * Math.PI / 1.5));
            for (int s = 0; s < 4; s++) {
                double ya = y0 + t.height() * s / 4.0, yb = Math.min(y1, y0 + t.height() * (s + 1) / 4.0);
                if (yb <= ya) break;
                int argb = FxDraw.premultiply(HeavenCopy.mix(HeavenCopy.LIGHT_PURPLE, 0.8, HeavenCopy.RIM_WHITE, 0.2),
                        (float) (HeavenCopy.tellCurtain((s + 0.5) / 4.0) * fade));
                for (int i = 0; i < seg; i++) {
                    double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
                    float xa = ctx.rx(centre.x + r * Math.cos(a0)), za = ctx.rz(centre.z + r * Math.sin(a0));
                    float xb = ctx.rx(centre.x + r * Math.cos(a1)), zb = ctx.rz(centre.z + r * Math.sin(a1));
                    FxDraw.quad(add, ctx.pose(), xa, ctx.ry(ya), za, xb, ctx.ry(ya), zb, xb, ctx.ry(yb), zb, xa, ctx.ry(yb), za, argb, 0, 1, 0);
                    FxDraw.quad(add, ctx.pose(), xa, ctx.ry(yb), za, xb, ctx.ry(yb), zb, xb, ctx.ry(ya), zb, xa, ctx.ry(ya), za, argb, 0, 1, 0);
                }
            }
        }
    }

    /** A flat line of half width {@code half} on the terrain around the centre at radius r (unloaded ground: the centre's). */
    static void groundRing(Ground ground, VertexConsumer out, FxDraw.Ctx ctx, Vec3 centre, double r, double half, int argb) {
        int seg = Mth.clamp(Mth.ceil(r * Mth.TWO_PI * 2), 32, TELL_RING_SEGMENTS_MAX);
        for (int i = 0; i < seg; i++) {
            double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
            double mx = centre.x + r * Math.cos(0.5 * (a0 + a1)), mz = centre.z + r * Math.sin(0.5 * (a0 + a1));
            int top = ground.top(Mth.floor(mx), Mth.floor(mz));
            float y = (top <= ground.bottom() ? ctx.ry(centre.y) : ctx.ry(top)) + 0.006F;
            double ri = r - half, ro = r + half;
            FxDraw.quad(out, ctx.pose(), ctx.rx(centre.x + ri * Math.cos(a0)), y, ctx.rz(centre.z + ri * Math.sin(a0)),
                    ctx.rx(centre.x + ri * Math.cos(a1)), y, ctx.rz(centre.z + ri * Math.sin(a1)),
                    ctx.rx(centre.x + ro * Math.cos(a1)), y, ctx.rz(centre.z + ro * Math.sin(a1)),
                    ctx.rx(centre.x + ro * Math.cos(a0)), y, ctx.rz(centre.z + ro * Math.sin(a0)), argb, 0, 1, 0);
        }
    }
}
