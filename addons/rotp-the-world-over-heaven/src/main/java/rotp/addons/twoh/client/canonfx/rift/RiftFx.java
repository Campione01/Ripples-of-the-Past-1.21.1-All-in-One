package rotp.addons.twoh.client.canonfx.rift;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The rifts: the anomaly of the dark space entering the real world, minimal form (CANON-FX.md 3.7). Three places: where
 * the realm took people (RIFT until RIFT_END), the holder's area world rules (the zone sync), and the feet of a holder at
 * full power. Pictures only: no block changes, no collision. At most {@link #CAP} elements are drawn, the nearest first,
 * none beyond {@link #RANGE} blocks; at most {@link #MOTE_CAP} motes. Nothing in the realm itself.
 */
@OnlyIn(Dist.CLIENT)
public final class RiftFx {
    public static final int CAP = 48;
    public static final double RANGE = 96.0;
    public static final int MOTE_CAP = 256;
    private static final int LOOKUPS_PER_TICK = 24;
    private static final int[] MOTE_COLOURS = {0xFFFFFF, 0xC9A7F0, 0xF4C95D};
    private static final Vec3 NOWHERE = new Vec3(Double.NaN, Double.NaN, Double.NaN);

    /** A zone of area scope from the zone sync. */
    public record Zone(long id, BlockPos centre, int radius) {}

    /** One element to draw this frame, in the world. */
    public record Drawn(RiftLayout.Element element, double x, double y, double z, float open, float strength) {}

    /**
     * A mote as both versions draw it: where, its colour, its age and life (ticks), big (the first of an opening's two
     * and every edge mote) or not, how open its opening is (1 at a zone's edge), and whether it is a zone's edge mote.
     */
    public record Mote(double x, double y, double z, int rgb, float age, float life, boolean big, float open,
                       boolean edge) {}

    private static final class Site {
        final long session;
        final Vec3 centre;
        final float radius;
        final long opened;
        long ended = Long.MAX_VALUE;
        final List<RiftLayout.Element> elements;
        /** Each element's place once found; null until then, {@link #NOWHERE} when no flat spot was found. */
        final Vec3[] at;

        Site(long session, Vec3 centre, float radius, long opened) {
            this.session = session;
            this.centre = centre;
            this.radius = radius;
            this.opened = opened;
            this.elements = RiftLayout.site(session, radius);
            this.at = new Vec3[elements.size()];
        }
    }

    private record FeetCrack(double x, double y, double z, int sprite, int rot, long left) {}

    private static final class Feet {
        Vec3 last;
        long lastSpawn = Long.MIN_VALUE;
        int count;
        final Deque<FeetCrack> cracks = new ArrayDeque<>();
    }

    private static final Map<Long, Site> SITES = new HashMap<>();
    private static final List<Zone> ZONES = new ArrayList<>();
    /** Where each zone slit lies this cycle: {cycle, x, y, z}; y NaN when no flat spot on its arc was found. */
    private static final Map<Long, double[]> SLIT_AT = new HashMap<>();
    private static final Set<Integer> FULL_POWER = new HashSet<>();
    private static final Map<Integer, Feet> FEET = new HashMap<>();
    private static final List<Drawn> FRAME = new ArrayList<>();
    private static boolean localFullPower;
    private static int lookups;

    private RiftFx() {}

    // ---- entry points (A9) ----

    /**
     * realm_fx RIFT: the cast point, the radius (42), the session id and the server's game time at the opening (A9); also
     * sent to newcomers. The site counts from the server's opening, so a player who comes late sees the cracks as far
     * open as everyone else, never the opening played again.
     */
    public static void rift(ClientLevel level, Vec3 centre, float radius, long session, long openedAtGameTime) {
        receive(FxClock.ticks(level), level.getGameTime(), centre, radius, session, openedAtGameTime);
    }

    /**
     * One RIFT, {@code now} on this session's clock and {@code gameNow} the game time it stands for. A site already open
     * is kept as it is. An opening time of 0 or less (none given) is taken as now: the opening plays.
     */
    static void receive(long now, long gameNow, Vec3 centre, float radius, long session, long openedAtGameTime) {
        Site old = SITES.get(session);
        if (old != null && old.ended == Long.MAX_VALUE) {
            return;
        }
        long opened = clock(now, gameNow, openedAtGameTime > 0L ? openedAtGameTime : gameNow);
        SITES.put(session, new Site(session, centre, radius, opened));
    }

    /** A server game time on this session's clock. */
    static long clock(long now, long gameNow, long gameTime) {
        return now - (gameNow - gameTime);
    }

    /** realm_fx RIFT_END, however the session ended. */
    public static void riftEnd(ClientLevel level, long session) {
        Site site = SITES.get(session);
        if (site != null && site.ended == Long.MAX_VALUE) {
            site.ended = FxClock.ticks(level);
        }
    }

    /** The zone sync's zones of area scope (all of this dimension's, as the sync sends them). */
    public static void zones(List<Zone> zones) {
        ZONES.clear();
        ZONES.addAll(zones);
        SLIT_AT.keySet().removeIf(key -> zones.stream().noneMatch(z -> key / 64 == z.id()));
    }

    /** The full-power bit of another holder's Stand data, by the holder's entity id. */
    public static void fullPower(int holderEntityId, boolean on) {
        if (on) {
            FULL_POWER.add(holderEntityId);
        } else {
            FULL_POWER.remove(holderEntityId);
        }
    }

    /** corpse_power's full-power flag for the local holder. */
    public static void localFullPower(boolean on) {
        localFullPower = on;
    }

    // ---- per tick ----

    public static void tick(ClientLevel level) {
        long now = FxClock.ticks(level);
        lookups = LOOKUPS_PER_TICK;
        SITES.values().removeIf(s -> s.ended != Long.MAX_VALUE && now - s.ended > RiftLayout.SITE_CLOSE_TICKS + 2);
        if (HeavenRealm.isRealm(level)) {
            return;
        }
        for (Site s : SITES.values()) {
            for (int i = 0; i < s.elements.size() && lookups > 0; i++) {
                if (s.at[i] == null) {
                    s.at[i] = place(level, s.centre, s.elements.get(i), s.session * 131 + i);
                }
            }
        }
        feet(level, now);
    }

    /**
     * The element's place: a shard over the ground at its column; a crack on the first of three spots near its own that
     * is flat. Null while its chunk is not here (tried again later), {@link #NOWHERE} when none of the spots is flat.
     */
    private static Vec3 place(ClientLevel level, Vec3 centre, RiftLayout.Element e, long seed) {
        lookups--;
        double x = centre.x + e.dx();
        double z = centre.z + e.dz();
        if (!level.getChunkSource().hasChunk(net.minecraft.util.Mth.floor(x) >> 4, net.minecraft.util.Mth.floor(z) >> 4)) {
            return null;
        }
        if (e.kind() == 1) {
            double g = RiftGround.under(level, x, z);
            return new Vec3(x, (Double.isNaN(g) ? centre.y : g) + e.height(), z);
        }
        CanonRandom rng = new CanonRandom(seed);
        float width = e.size() / RiftAtlas.aspect(e.sprite());
        for (int c = 0; c < 3; c++) {
            double ox = c == 0 ? 0.0 : CanonRandom.snap((rng.f() - 0.5F) * 4.0F);
            double oz = c == 0 ? 0.0 : CanonRandom.snap((rng.f() - 0.5F) * 4.0F);
            double y = RiftGround.flat(level, x + ox, z + oz, e.size(), width, e.rot());
            if (!Double.isNaN(y)) {
                return new Vec3(x + ox, y, z + oz);
            }
        }
        return NOWHERE;
    }

    private static void feet(ClientLevel level, long now) {
        Set<Integer> holders = new HashSet<>(FULL_POWER);
        Minecraft mc = Minecraft.getInstance();
        if (localFullPower && mc.player != null) {
            holders.add(mc.player.getId());
        }
        FEET.keySet().removeIf(id -> !holders.contains(id) && FEET.get(id).cracks.isEmpty());
        for (Integer id : holders) {
            Entity holder = level.getEntity(id);
            Feet f = FEET.computeIfAbsent(id, k -> new Feet());
            if (holder == null) {
                continue;
            }
            Vec3 at = holder.position();
            float since = f.lastSpawn == Long.MIN_VALUE ? Float.MAX_VALUE : now - f.lastSpawn;
            double moved = f.last == null ? Double.MAX_VALUE : f.last.distanceTo(at);
            // a block has no feet: the cracks would tell him from the real ones
            if (holder.onGround() && RiftLayout.feetDue(since, moved) && !LookRenderer.isSeenAsThing(holder)) {
                double dx = f.last == null ? 1.0 : at.x - f.last.x;
                double dz = f.last == null ? 0.0 : at.z - f.last.z;
                int rot = Math.abs(dx) >= Math.abs(dz) ? 0 : 1;
                int sprite = RiftAtlas.SMALL + f.count % 4;
                double y = RiftGround.flat(level, at.x, at.z, 1.25F, 1.25F / RiftAtlas.aspect(sprite), rot);
                if (!Double.isNaN(y) && Math.abs(y - at.y) < 0.6) {
                    f.cracks.addLast(new FeetCrack(at.x, y, at.z, sprite, rot, now));
                    f.count++;
                    while (f.cracks.size() > RiftLayout.FEET_MAX) {
                        f.cracks.removeFirst();
                    }
                }
                f.lastSpawn = now;
                f.last = at;
            }
        }
        for (Feet f : FEET.values()) {
            f.cracks.removeIf(c -> now - c.left > RiftLayout.feetLife());
        }
    }

    // ---- per frame ----

    /** Frame start: the elements to draw, nearest first, at most {@link #CAP}. */
    public static void beginFrame(ClientLevel level, Vec3 camera, float now) {
        FRAME.clear();
        if (level == null || HeavenRealm.isRealm(level) || !CanonFxConfig.realmRifts()) {
            return;
        }
        List<Drawn> all = new ArrayList<>();
        for (Site s : SITES.values()) {
            for (int i = 0; i < s.elements.size(); i++) {
                RiftLayout.Element e = s.elements.get(i);
                Vec3 at = s.at[i];
                if (at == null || at == NOWHERE) {
                    continue;
                }
                float open = open(s, e, now);
                if (open > 0.0F) {
                    all.add(new Drawn(e, at.x, at.y, at.z, open, 1.0F));
                }
            }
        }
        float[] slitOpen = new float[1];
        long[] cycle = new long[1];
        for (Zone z : ZONES) {
            int slits = RiftLayout.zoneSlits(z.radius());
            for (int slot = 0; slot < slits; slot++) {
                RiftLayout.Element e = RiftLayout.zoneSlit(z.id(), slot, z.radius(), now, slitOpen, cycle);
                if (slitOpen[0] <= 0.0F) {
                    continue;
                }
                long key = z.id() * 64 + slot;
                double[] placed = SLIT_AT.get(key);
                if (placed == null || placed[0] != cycle[0]) {
                    placed = slitPlace(level, z, e, cycle[0]);
                    SLIT_AT.put(key, placed);
                }
                if (!Double.isNaN(placed[2])) {
                    all.add(new Drawn(e, placed[1], placed[2], placed[3], slitOpen[0], 1.0F));
                }
            }
        }
        for (Feet f : FEET.values()) {
            for (FeetCrack c : f.cracks) {
                float open = RiftLayout.feetOpening(now - c.left);
                if (open > 0.0F) {
                    all.add(new Drawn(new RiftLayout.Element(0, c.sprite, 0, 0, 0, 1.25F, c.rot, 0, 0), c.x, c.y, c.z, open,
                            1.0F));
                }
            }
        }
        select(all, camera, FRAME);
    }

    /** A zone slit's place: the first flat spot of five along the edge's tangent, at most 1.6 blocks from its own. */
    private static double[] slitPlace(ClientLevel level, Zone z, RiftLayout.Element e, long cycle) {
        double x = z.centre().getX() + 0.5 + e.dx();
        double zz = z.centre().getZ() + 0.5 + e.dz();
        double tx = -Math.sin(e.yaw());
        double tz = Math.cos(e.yaw());
        float width = e.size() / RiftAtlas.aspect(e.sprite());
        for (double step : SLIT_STEPS) {
            double px = x + CanonRandom.snap((float) (tx * step));
            double pz = zz + CanonRandom.snap((float) (tz * step));
            double y = RiftGround.flat(level, px, pz, e.size(), width, e.rot());
            if (!Double.isNaN(y)) {
                return new double[] {cycle, px, y, pz};
            }
        }
        return new double[] {cycle, x, Double.NaN, zz};
    }

    private static final double[] SLIT_STEPS = {0.0, 0.8, -0.8, 1.6, -1.6};

    private static float open(Site s, RiftLayout.Element e, float now) {
        float open = RiftLayout.siteOpening(e.r(), s.radius, now - s.opened);
        if (s.ended != Long.MAX_VALUE) {
            open = Math.min(open, RiftLayout.siteClosing(e.r(), s.radius, now - s.ended));
        }
        return open;
    }

    /** How far a site's element is open at {@code now}, as a frame draws it (for the contract); -1 without the site. */
    static float openOf(long session, int element, float now) {
        Site s = SITES.get(session);
        return s == null ? -1.0F : open(s, s.elements.get(element), now);
    }

    /** The nearest {@link #CAP} within {@link #RANGE}. */
    static void select(List<Drawn> all, Vec3 camera, List<Drawn> out) {
        all.removeIf(d -> camera.distanceToSqr(d.x, d.y, d.z) > RANGE * RANGE);
        all.sort(Comparator.comparingDouble(d -> camera.distanceToSqr(d.x, d.y, d.z)));
        out.addAll(all.subList(0, Math.min(CAP, all.size())));
    }

    public static List<Drawn> frame() {
        return FRAME;
    }

    /** Square motes rising from the drawn openings and along the zones' edges, at most {@link #MOTE_CAP}. */
    public static void renderMotes(FxDraw.Ctx ctx, ClientLevel level, float now) {
        VertexConsumer out = ctx.additive();
        for (Mote m : motes(level, ctx.camera(), now)) {
            float strength = m.edge() ? 0.85F * (1.0F - m.age() / m.life()) : 0.9F * (1.0F - m.age() / m.life()) * m.open();
            FxDraw.squareAt(out, ctx, m.x(), m.y(), m.z(), FxDraw.PX * (m.big() ? 1.0F : 0.5F),
                    FxDraw.premultiply(m.rgb(), strength));
        }
    }

    /** The motes rising from the drawn openings and along the zones' edges this frame, at most {@link #MOTE_CAP}. */
    public static List<Mote> motes(ClientLevel level, Vec3 cam, float now) {
        List<Mote> out = new ArrayList<>();
        if (level == null || HeavenRealm.isRealm(level) || !CanonFxConfig.realmRifts()) {
            return out;
        }
        int budget = MOTE_CAP;
        for (Drawn d : FRAME) {
            if (d.element.kind() != 0 || budget <= 0) {
                continue;
            }
            CanonRandom rng = new CanonRandom((long) (d.x * 31) * 7 + (long) (d.z * 17) * 13);
            for (int j = 0; j < 2 && budget > 0; j++, budget--) {
                float age = (now + rng.f() * 40.0F) % 40.0F;
                double ox = (rng.f() - 0.5) * d.element.size() * 0.8;
                double oz = (rng.f() - 0.5) * 0.3;
                if (d.element.rot() % 2 == 1) {
                    double t = ox;
                    ox = oz;
                    oz = t;
                }
                int rgb = MOTE_COLOURS[(int) (rng.f() * 3) % 3];
                out.add(new Mote(d.x + ox, d.y + 0.1 + age * 0.03, d.z + oz, rgb, age, 40.0F, j == 0, d.open, false));
            }
        }
        for (Zone z : ZONES) {
            int n = RiftLayout.boundaryCount(z.radius());
            CanonRandom rng = new CanonRandom(z.id() * 977);
            for (int i = 0; i < n && budget > 0; i++) {
                double a = 2 * Math.PI * i / n + rng.f() * 0.05;
                float age = (now + rng.f() * RiftLayout.BOUNDARY_LIFE) % RiftLayout.BOUNDARY_LIFE;
                double x = z.centre().getX() + 0.5 + Math.cos(a) * z.radius();
                double zz = z.centre().getZ() + 0.5 + Math.sin(a) * z.radius();
                if (cam.distanceToSqr(x, cam.y, zz) > RANGE * RANGE) {
                    continue;
                }
                double g = RiftGround.top(level, x, zz);
                if (Double.isNaN(g)) {
                    continue;
                }
                budget--;
                out.add(new Mote(x, g + 0.1 + age * 0.035, zz, MOTE_COLOURS[i % 3], age, RiftLayout.BOUNDARY_LIFE, true,
                        1.0F, true));
            }
        }
        return out;
    }

    /** The zones of area scope this client knows (their edges carry motes even with nothing open). */
    public static int zones() {
        return ZONES.size();
    }

    public static int sites() {
        return SITES.size();
    }

    public static void clear() {
        SITES.clear();
        ZONES.clear();
        SLIT_AT.clear();
        FULL_POWER.clear();
        FEET.clear();
        FRAME.clear();
        localFullPower = false;
    }

    /** A dimension change: the places belong to the old world; the full-power bits stay with their holders. */
    public static void changedLevel() {
        SITES.clear();
        ZONES.clear();
        SLIT_AT.clear();
        FEET.clear();
        FRAME.clear();
    }

}
