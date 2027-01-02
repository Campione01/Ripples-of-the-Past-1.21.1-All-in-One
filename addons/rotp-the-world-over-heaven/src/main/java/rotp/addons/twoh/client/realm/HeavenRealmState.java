package rotp.addons.twoh.client.realm;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.realm.RealmReach;
import rotp.core.client.util.functions.ClientUtil;

/**
 * What the client knows of Heaven Summon and the realm, from the backend's realm_fx messages (REALM-FX.md section 5) and
 * from its own level changes. The public entry points are what the payload handlers call; everything else reads
 * {@link #frame}. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenRealmState {
    public enum EndKind { EARLY, EXHAUSTED, ABRUPT }

    /** A lead-in seen in the origin world. */
    public record Cast(int casterId, long startGameTime, int leadInTicks, float pullRadius, IntList targets) {}

    /** The realm session the local player stands in. */
    public record Session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
                          long startGameTime, int nominalTicks) {}

    public record Ending(EndKind kind, long startGameTime, int ticksBeforeMove) {}

    /** Everything an effect needs in one frame. */
    public record Frame(boolean inRealm, @Nullable Session session, float elapsedTicks, float clockRemaining,
                        float overtime, float pulse, float drainPhase, float gather, float collapseLight,
                        float domeRadius, Vec3 domeCenter, float lightBoost, float white) {
        static final Frame NONE = new Frame(false, null, 0, 0, 0, 0, 0, 0, 0, 0, Vec3.ZERO, 0, 0);
    }

    @Nullable private static Cast cast;
    private static long cancelledAt = Long.MIN_VALUE;
    @Nullable private static Session session;
    /** The last SESSION's home-field flags (RealmFxPayload.HOME_FIELD ...). */
    private static int homeFieldFlags;
    @Nullable private static Ending ending;
    private static long overtimeStart = Long.MIN_VALUE;
    private static boolean bellPending;
    private static boolean realmShown;
    @Nullable private static ClientLevel seenLevel;
    private static boolean expectArrival;
    private static boolean expectReturn;
    private static long arrivalStartNanos = Long.MIN_VALUE;
    private static long returnStartNanos = Long.MIN_VALUE;
    private static boolean returnUnderShaders;

    private HeavenRealmState() {}

    // ---- entry points for the backend's messages ----

    public static void cast(int casterId, long startGameTime, int leadInTicks, float pullRadius, int[] targetIds) {
        cast = new Cast(casterId, startGameTime, leadInTicks, pullRadius, new IntArrayList(targetIds));
        cancelledAt = Long.MIN_VALUE;
    }

    public static void cancelCast(int casterId, long gameTime) {
        if (cast != null && cast.casterId() == casterId) {
            cancelledAt = gameTime;
        }
    }

    public static void session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
                               long startGameTime, int nominalSeconds) {
        session = new Session(arenaX, arenaZ, arenaRadius, floorY, casterId, startGameTime, nominalSeconds * 20);
        ending = null;
        overtimeStart = Long.MIN_VALUE;
        bellPending = true;
        ringBell();
    }

    /**
     * The server's OVERTIME phase, once, when the 45 s ran out and the caster keeps the realm on souls: the only thing
     * that turns the realm crimson and plays the overtime cue, so a realm that ends at 45 s never does.
     */
    public static void overtime(long startGameTime) {
        if (session == null || overtimeStart != Long.MIN_VALUE) {
            return;
        }
        overtimeStart = startGameTime;
        if (ending == null) {
            HeavenSounds.play(HeavenSounds.OVERTIME);
        }
    }

    /**
     * EARLY is the close by choice, and also the timed end with auto-continue off and the overtime cap; EXHAUSTED the
     * collapse; ABRUPT has no cue. An abrupt end during an announced one keeps the announced picture to its transfer.
     */
    public static void end(EndKind kind, long startGameTime, int ticksBeforeMove) {
        if (kind == EndKind.ABRUPT && ending != null && ending.kind() != EndKind.ABRUPT) {
            return;
        }
        ending = new Ending(kind, startGameTime, ticksBeforeMove);
        if (kind != EndKind.ABRUPT) {
            HeavenSounds.play(HeavenSounds.CLOSE);
        }
    }

    public static void blink(int standId, Vec3 from, Vec3 to, int targetId, long gameTime) {
        HeavenBlinkFx.onBlink(standId, from, to);
        HeavenBlinkHold.start(standId, targetId);
        HeavenFloorMarks.onBlink(from, to, targetId, gameTime);
    }

    /** Someone came back from the realm into this world (the backend's optional RETURN message). */
    public static void returned(Vec3 at) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            HeavenCastFx.returned(level, at);
        }
    }

    /** At logout: nothing of the last world is kept. */
    static void reset() {
        cast = null;
        cancelledAt = Long.MIN_VALUE;
        session = null;
        ending = null;
        overtimeStart = Long.MIN_VALUE;
        bellPending = false;
        realmShown = false;
        seenLevel = null;
        expectArrival = false;
        expectReturn = false;
        arrivalStartNanos = Long.MIN_VALUE;
        returnStartNanos = Long.MIN_VALUE;
    }

    // ---- level changes, from the transition screens and the render loop ----

    static void expectArrival() {
        expectArrival = true;
    }

    static void expectReturn() {
        expectReturn = true;
    }

    /** Once per frame before anything draws: notices a new level and starts the arrival or return fade. */
    static void beginFrame(ClientLevel level, boolean screenOpen, boolean shaderPack) {
        if (level != seenLevel) {
            seenLevel = level;
            cast = null;
            if (!HeavenRealm.isRealm(level)) {
                session = null;
                ending = null;
            }
            realmShown = false;
            HeavenMotes.clear();
            HeavenBlinkFx.clear();
            HeavenBlinkHold.clear();
        }
        if (screenOpen || level == null) {
            return;
        }
        if (HeavenRealm.isRealm(level) && !realmShown) {
            realmShown = true;
            ringBell();
        }
        if (expectArrival && HeavenRealm.isRealm(level)) {
            expectArrival = false;
            arrivalStartNanos = System.nanoTime();
        }
        if (expectReturn && !HeavenRealm.isRealm(level)) {
            expectReturn = false;
            returnStartNanos = System.nanoTime();
            returnUnderShaders = shaderPack;
        }
    }

    /** The opening bell, once a session: on SESSION, but never before the realm's first frame shows (REALM-FX.md 4.7). */
    private static void ringBell() {
        if (bellPending && realmShown && session != null) {
            bellPending = false;
            HeavenSounds.play(HeavenSounds.OPEN);
        }
    }

    @Nullable
    public static Cast cast() {
        return cast;
    }

    /** Ticks since the lead-in began, or since its cancel, which undoes it. */
    public static float castTicks(ClientLevel level, float partial) {
        return cast == null ? -1.0F : level.getGameTime() - cast.startGameTime() + partial;
    }

    public static float castFade(ClientLevel level, float partial) {
        if (cast == null) return 0.0F;
        if (cancelledAt == Long.MIN_VALUE) return 1.0F;
        return HeavenRealmTimeline.cancelFade(level.getGameTime() - cancelledAt + partial);
    }

    /**
     * How far the lead-in's white has risen up a pulled player's screen, 0 to 1 (REALM-FX.md 4.1). None when the
     * server moves him seamlessly (ADDENDUM-63): the old world stays in sight until Heaven's front replaces it.
     */
    static float castRise(ClientLevel level, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (cast == null || level == null || mc.player == null || HeavenRealm.isRealm(level) || !pulled(mc.player.getId())
                || HeavenSeamlessClient.active()) {
            return 0.0F;
        }
        float t = castTicks(level, partial);
        // a transfer that never came (a lost message) must not leave the screen white
        float stale = 1.0F - HeavenRealmTimeline.clamp01((t - cast.leadInTicks() - 40.0F) / HeavenRealmTimeline.CANCEL_TICKS);
        return HeavenRealmTimeline.castWhite(t) * castFade(level, partial) * stale;
    }

    public static boolean pulled(int entityId) {
        return cast != null && (cast.casterId() == entityId || cast.targets().contains(entityId));
    }

    @Nullable
    public static Session session() {
        return session;
    }

    /** Whether a point stands in the arena of the Heaven the local player is in, whoever cast it. */
    public static boolean insideArena(double x, double z) {
        return inArena(session, x, z);
    }

    /** Whether a point lies in a session's arena column (the default radius before the server gave one). */
    public static boolean inArena(@Nullable Session s, double x, double z) {
        if (s == null) {
            return false;
        }
        double r = arenaRadius(s);
        double dx = x - s.arenaX();
        double dz = z - s.arenaZ();
        return dx * dx + dz * dz <= r * r;
    }

    static void homeField(int flags) {
        homeFieldFlags = flags;
    }

    /** The local player's own realm while its home field's range is unbound (G6-D12, RealmReach); else null. */
    @Nullable
    public static RealmReach.ClientArena unboundArena() {
        Session s = session;
        int need = RealmFxPayload.HOME_FIELD | RealmFxPayload.UNBOUND_RANGE;
        if (s == null || (homeFieldFlags & need) != need) return null;
        return new RealmReach.ClientArena(s.casterId(), s.arenaX(), s.arenaZ(), arenaRadius(s));
    }

    @Nullable
    public static Ending ending() {
        return ending;
    }

    public static Frame frame(ClientLevel level, Vec3 camera, float partial) {
        float white = screenWhite(level, camera, partial);
        if (level == null || !HeavenRealm.isRealm(level)) {
            return white > 0 ? new Frame(false, null, 0, 0, 0, 0, 0, 0, 0, 0, Vec3.ZERO, 0, white) : Frame.NONE;
        }
        Session s = session;
        float elapsed = 0;
        float clock = 0;
        float overtime = 0;
        float pulse = 0;
        float phase = 0;
        if (s != null) {
            elapsed = level.getGameTime() - s.startGameTime() + partial;
            clock = HeavenRealmTimeline.clockRemaining(elapsed, s.nominalTicks());
            float over = overtimeStart == Long.MIN_VALUE ? -1.0F : level.getGameTime() - overtimeStart + partial;
            overtime = HeavenRealmTimeline.overtime(over);
            pulse = HeavenRealmTimeline.drainPulse(over);
            phase = HeavenRealmTimeline.drainPhase(over);
        }
        float gather = 0;
        float collapse = 0;
        float dome = 0;
        Vec3 domeCenter = Vec3.ZERO;
        float boost = 0;
        Ending e = ending;
        if (e != null) {
            float t = level.getGameTime() - e.startGameTime() + partial;
            if (e.kind() == EndKind.EARLY) {
                gather = HeavenRealmTimeline.earlyGather(t);
                dome = HeavenRealmTimeline.domeRadius(t, arenaRadius(s));
                domeCenter = casterPosition(level, s);
                boost = dome > 0 && camera.distanceTo(domeCenter) < dome ? 1.0F : 0.0F;
            } else if (e.kind() == EndKind.EXHAUSTED) {
                collapse = HeavenRealmTimeline.collapseLight(t);
                boost = collapse;
            }
        }
        return new Frame(true, s, elapsed, clock, overtime, pulse, phase, gather, collapse, dome, domeCenter, boost, white);
    }

    /** The caster's foot in the realm (or the arena's centre while he is out of sight); null with no session. */
    @Nullable
    static Vec3 casterFoot(ClientLevel level) {
        return session == null ? null : casterPosition(level, session);
    }

    /** The session's arena radius (the server's, 16 to 256 blocks), or the default realm's before any SESSION came. */
    static float arenaRadius(@Nullable Session s) {
        return s != null && s.arenaRadius() > 0.0F ? s.arenaRadius() : HeavenRealm.ARENA_RADIUS;
    }

    private static Vec3 casterPosition(ClientLevel level, @Nullable Session s) {
        if (s != null) {
            Entity caster = level.getEntity(s.casterId());
            if (caster != null) return caster.getPosition(ClientUtil.partialTick(caster));
            return new Vec3(s.arenaX(), s.floorY(), s.arenaZ());
        }
        return Vec3.ZERO;
    }

    /** The white over the whole screen: the lead-in's end for the pulled, the arrival, the endings, the return. */
    private static float screenWhite(ClientLevel level, Vec3 camera, float partial) {
        float white = 0.0F;
        long now = System.nanoTime();
        if (arrivalStartNanos != Long.MIN_VALUE) {
            float ticks = (now - arrivalStartNanos) / 5.0E7F;
            float w = HeavenRealmTimeline.arrivalWhite(ticks);
            if (w <= 0) arrivalStartNanos = Long.MIN_VALUE;
            white = Math.max(white, w);
        }
        if (returnStartNanos != Long.MIN_VALUE) {
            float ticks = (now - returnStartNanos) / 5.0E7F;
            float w = HeavenRealmTimeline.returnWhite(ticks, returnUnderShaders);
            if (w <= 0) returnStartNanos = Long.MIN_VALUE;
            white = Math.max(white, w);
        }
        // a seamless return keeps the realm in sight to the move: its front draws the realm in (ADDENDUM-63)
        if (level == null || HeavenSeamlessClient.active()) return white;
        Ending e = ending;
        if (e != null && HeavenRealm.isRealm(level)) {
            float t = level.getGameTime() - e.startGameTime() + partial;
            if (e.kind() == EndKind.EARLY) {
                Vec3 c = casterPosition(level, session);
                white = Math.max(white, HeavenRealmTimeline.earlyWhite(t, (float) camera.distanceTo(c), arenaRadius(session)));
            } else if (e.kind() == EndKind.EXHAUSTED) {
                white = Math.max(white, HeavenRealmTimeline.collapseWhite(t));
            }
        }
        return white;
    }
}
