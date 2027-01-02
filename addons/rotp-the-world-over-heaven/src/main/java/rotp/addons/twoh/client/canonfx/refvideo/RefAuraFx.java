package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.addons.twoh.client.realm.HeavenRealm;
import rotp.addons.twoh.client.realm.HeavenRealmState;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Who carries the reference-video aura this frame and its classic picture (ADDENDUM-55 section 1): every user of The
 * World Over Heaven whose Stand is out and seen by this client, but not this player in first person, nor whoever is seen
 * as a block or another thing, nor who ascends, until the burst; and, during realm_cast, the caster's Stand (in over 3
 * ticks, full to the pull, the realm's cancel fade). Only with the core's Stand aura on; its opacity setting scales the aura (1 at the default 0.9). Within 48
 * blocks. The classic picture: the tongues as texels on a plane turned to the camera BEHIND blocks behind the body's
 * centre, the shards, the glints (added light), and at the arms' opening the purple bolts.
 */
@OnlyIn(Dist.CLIENT)
public final class RefAuraFx {
    public static final double RANGE = 48.0;

    /** One body with the aura: where, how big, its seed, strength (setting x envelope), Heaven's armament, a Stand. */
    public record Body(Entity entity, Vec3 feet, double h, double w, long seed, double strength, boolean armament,
                       double castTick, double yaw) {
        public Vec3 centre() {
            return feet.add(0.0, RefAura.CENTRE * h, 0.0);
        }

        /** A Stand in realm_cast (castTick its tick), else a user (castTick -1). */
        public boolean casting() {
            return castTick >= 0;
        }
    }

    /** The Stands of the client's level in the order they came in, so that no frame walks through all its entities. */
    private static final List<StandEntity> STANDS = new ArrayList<>();
    private static IntPredicate armed = id -> false;

    private RefAuraFx() {}

    /** A Stand comes into the client's level; whatever had its id goes, as it does there. Client thread. */
    public static void joined(StandEntity stand) {
        STANDS.removeIf(other -> other.isRemoved() || other.getId() == stand.getId());
        STANDS.add(stand);
    }

    /** This level is gone, and its Stands with it. Client thread. */
    public static void left(ClientLevel level) {
        STANDS.removeIf(stand -> stand.level() == level);
    }

    /** Heaven's armament on an entity (the electric lane's ArmamentFx.armed): its roots then move out 0.2 block. */
    public static void armedBy(IntPredicate armedById) {
        armed = armedById;
    }

    /** The core's Stand aura setting as our strength, 0 when it is off. */
    public static double settingStrength() {
        StandAuraSettings s = ClientModSettings.getSettingsReadOnly().standAura;
        return s == null || !s.enabled ? 0.0 : RefAura.globalAlphaFactor(s.globalAlpha);
    }

    public static List<Body> bodies(ClientLevel level, Vec3 camera, float partial) {
        List<Body> out = new ArrayList<>();
        double k = settingStrength();
        if (k <= 0.0) {
            return out;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity self = mc.getCameraEntity();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        HeavenRealmState.Cast cast = HeavenRealm.isRealm(level) ? null : HeavenRealmState.cast();
        double castTick = cast == null ? -1.0 : HeavenRealmState.castTicks(level, partial);
        double env = cast == null ? 0.0
                : RefAura.castEnvelope(castTick, cast.leadInTicks()) * HeavenRealmState.castFade(level, partial);
        for (StandEntity stand : STANDS) {
            if (level.getEntity(stand.getId()) != stand || !(stand.getUser() instanceof LivingEntity user)
                    || !TwohStands.isTwoh(user) || !seen(stand)) {
                continue;
            }
            double ascending = AscensionFx.aura(user.getId(), partial);
            if (ascending > 0.0 && !(firstPerson && user == self) && hasBody(user) && near(user, camera, partial)) {
                out.add(body(user, partial, k * ascending, armed.test(user.getId()), -1.0));
            }
            if (env > 0.0 && user.getId() == cast.casterId() && near(stand, camera, partial)) {
                out.add(body(stand, partial, k * env, false, castTick));
            }
        }
        return out;
    }

    /** Not while a block or another thing is seen in his place, nor while he lies in one: what is left of him beside it is no body. */
    private static boolean hasBody(LivingEntity user) {
        return !LookRenderer.isSeenAsThing(user) && !PlayerVessels.isBound(user);
    }

    static boolean seen(Entity stand) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null || !stand.isInvisibleTo(mc.player);
    }

    private static boolean near(Entity e, Vec3 camera, float partial) {
        return e.getPosition(partial).distanceToSqr(camera) <= RANGE * RANGE;
    }

    private static Body body(Entity e, float partial, double strength, boolean armament, double castTick) {
        float drawn = FxShapes.drawnTick(e, partial);
        double yaw = e instanceof LivingEntity le ? Mth.rotLerp(drawn, le.yBodyRotO, le.yBodyRot) : e.getYRot();
        return new Body(e, e.getPosition(drawn), e.getBbHeight(), e.getBbWidth(), e.getId(), strength, armament,
                castTick, yaw);
    }

    /** The cast's three bolt origins (right palm, left palm, chest) in the world for a Stand body. */
    public static List<Vec3> castOrigins(Body b) {
        List<Vec3> out = new ArrayList<>(3);
        for (double[] p : RefAura.castPoints(b.castTick())) {
            out.add(RefAura.modelToWorld(b.feet(), b.yaw(), p));
        }
        return out;
    }

    /** One draw of the classic picture: texels at a point of a plane turned to the camera, opaque or added light. */
    public record Draw(Vec3 at, Long2IntLinkedOpenHashMap texels, boolean additive) {}

    /**
     * The classic picture of one body at {@code now} for a camera with these right, up and forward axes, in the mock's
     * order (refvideo_mock.classic_aura, then burst_classic on a Stand in realm_cast); the burst alone where
     * {@code aura} is false.
     */
    private static List<Draw> draws(Body b, double now, Vector3f r, Vector3f u, Vector3f f, boolean aura) {
        List<Draw> out = new ArrayList<>();
        Vec3 c = b.centre();
        double density = b.strength();
        if (aura) {
            out.add(new Draw(at(c, r, u, f, 0, 0, RefAura.BEHIND),
                    RefAura.classicGrid(b.seed(), now, b.h(), b.w(), density, b.armament()), false));
            for (RefAura.Shard sh : RefAura.shards(b.seed(), now, b.h(), b.w(), b.armament())) {
                out.add(new Draw(at(c, r, u, f, sh.x(), sh.y(), sh.depth()), RefAura.shardTexels(sh, density), false));
            }
            for (RefAura.Glint g : RefAura.glints(b.seed(), now, b.h(), b.w())) {
                out.add(new Draw(at(c, r, u, f, g.x(), g.y(), RefAura.GLINT_DEPTH), RefAura.glintTexels(g), true));
            }
        }
        if (b.casting()) {
            List<Vec3> origins = castOrigins(b);
            for (List<Vec3> pts : RefAura.burstBolts(b.seed(), b.castTick(), origins)) {
                out.add(new Draw(pts.get(0), boltTexels(pts, r, u), false));
            }
            if (b.castTick() >= RefAura.BURST_FROM && b.castTick() < RefAura.BURST_FROM + 1) {
                for (Vec3 o : origins.subList(0, 2)) {
                    out.add(new Draw(o.subtract(f.x() * 0.1, f.y() * 0.1, f.z() * 0.1), palmFlash(), true));
                }
            }
        }
        return out;
    }

    /**
     * AFTER_PARTICLES, the classic picture of every body: {@code now} the canon FX clock with the partial tick. Without
     * {@code aura} the bolts of a cast alone, for bodies whose aura is drawn otherwise.
     */
    public static void render(FxDraw.Ctx ctx, List<Body> bodies, float now, boolean aura) {
        if (bodies.isEmpty()) {
            return;
        }
        Vector3f r = TexelPlane.right(ctx);
        Vector3f u = new Vector3f(ctx.up());
        Vector3f f = new Vector3f(ctx.left()).cross(ctx.up()).normalize();
        for (Body b : bodies) {
            for (Draw d : draws(b, StoppedTime.now(b.entity(), now), r, u, f, aura)) {
                VertexConsumer out = d.additive() ? ctx.additive() : ctx.opaque();
                TexelPlane.draw(out, ctx, d.at(), d.texels());
            }
        }
    }

    /** The billboard point (x, y) at depth (toward the camera's far side) of a body's centre. */
    static Vec3 at(Vec3 c, Vector3f r, Vector3f u, Vector3f f, double x, double y, double depth) {
        return c.add(r.x() * x + u.x() * y + f.x() * depth, r.y() * x + u.y() * y + f.y() * depth,
                r.z() * x + u.z() * y + f.z() * depth);
    }

    /** A bolt on its first point's plane: a pale core one texel wide, a violet texel on each side (burst_classic). */
    public static Long2IntLinkedOpenHashMap boltTexels(List<Vec3> pts, Vector3f r, Vector3f u) {
        Vec3 o = pts.get(0);
        List<long[]> core = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.LinkedHashSet<>();
        for (int k = 0; k + 1 < pts.size(); k++) {
            Vec3 a = pts.get(k).subtract(o);
            Vec3 c = pts.get(k + 1).subtract(o);
            int ai = (int) Math.floor(dot(a, r) / RefAura.PX);
            int aj = (int) Math.floor(dot(a, u) / RefAura.PX);
            int bi = (int) Math.floor(dot(c, r) / RefAura.PX);
            int bj = (int) Math.floor(dot(c, u) / RefAura.PX);
            for (int[] q : Texels.bresenham(ai, aj, bi, bj)) {
                long key = Texels.pack(q[0], q[1]);
                if (seen.add(key)) {
                    core.add(new long[] {q[0], q[1]});
                }
            }
        }
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        for (long[] q : core) {
            int i = (int) q[0];
            int j = (int) q[1];
            out.put(Texels.pack(i + 1, j), RefAura.BURST_GLOW);
            out.put(Texels.pack(i - 1, j), RefAura.BURST_GLOW);
            out.put(Texels.pack(i, j + 1), RefAura.BURST_GLOW);
            out.put(Texels.pack(i, j - 1), RefAura.BURST_GLOW);
        }
        for (long[] q : core) {
            out.put(Texels.pack((int) q[0], (int) q[1]), RefAura.BURST_CORE);
        }
        return out;
    }

    /** The palm's flash at tick 20: a 3 x 3 pale core and four violet texels two out. */
    public static Long2IntLinkedOpenHashMap palmFlash() {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                out.put(Texels.pack(i, j), RefAura.BURST_CORE);
            }
        }
        out.put(Texels.pack(2, 0), RefAura.BURST_GLOW);
        out.put(Texels.pack(-2, 0), RefAura.BURST_GLOW);
        out.put(Texels.pack(0, 2), RefAura.BURST_GLOW);
        out.put(Texels.pack(0, -2), RefAura.BURST_GLOW);
        return out;
    }

    private static double dot(Vec3 a, Vector3f b) {
        return a.x * b.x() + a.y * b.y() + a.z * b.z();
    }
}
