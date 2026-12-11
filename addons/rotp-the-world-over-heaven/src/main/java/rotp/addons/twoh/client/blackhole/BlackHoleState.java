package rotp.addons.twoh.client.blackhole;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.function.IntFunction;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * What the client knows of the black holes (BLACKHOLE-FX.md 9), from the backend's {@code black_hole_fx} phases and the
 * hole entities {@code rotp_twoh:black_hole}. The public entry points are what the add-on's client hooks forward each
 * phase to; the effects read the records. Each hole keeps its own clock from its OPEN, which stops while the hole is
 * frozen in stopped time, and every ending starts from the shape the hole has at that moment. A record outlives its
 * entity until its ending is drawn. A hole this client begins to track with no OPEN (it came within range, or the
 * hole was opened before it arrived) gets its record from the entity, at the entity's age. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleState {
    public enum EndKind { BURST, FIZZLE, ZEROED }

    enum Phase { ACTIVE, COLLAPSING, FIZZLING, ZEROING }

    record Swallow(Vec3 pos, float at, boolean block) {}

    static final class Hole {
        final int id;
        final int casterId;
        final boolean virtual;
        @Nullable Vec3 centre;
        float yawDeg;
        boolean yawKnown;
        float clock;
        float prevClock;
        Phase phase = Phase.ACTIVE;
        float phaseStart;
        final BlackHoleTimeline.Shape from = new BlackHoleTimeline.Shape();
        final ArrayDeque<Swallow> swallows = new ArrayDeque<>();
        int waitingTicks;
        int goneTicks = -1;
        boolean frozen;
        boolean clamped;
        float aimedDistance;
        @Nullable BlackHoleSounds.Loop loop;
        boolean loopQuiet;
        boolean soundFrozen;

        Hole(int id, int casterId, boolean virtual) {
            this.id = id;
            this.casterId = casterId;
            this.virtual = virtual;
        }

        float renderClock(float partial) {
            return prevClock + (clock - prevClock) * partial;
        }

        float age(float t) {
            return t - phaseStart;
        }

        boolean burstDone(float t) {
            return phase == Phase.COLLAPSING && age(t) >= BlackHoleTimeline.COLLAPSE_TICKS;
        }
    }

    private static final int OPEN_WAIT_TICKS = 20;
    private static final int GONE_TICKS = 3;
    private static final int MAX_SWALLOWS = 16;
    private static final Int2ObjectOpenHashMap<Hole> HOLES = new Int2ObjectOpenHashMap<>();
    /** Hole entities this client began to track and has no record of yet: id to the ticks waited for its owner. */
    private static final Int2IntOpenHashMap TRACKED = new Int2IntOpenHashMap();
    private static int nextVirtual = -2;

    private BlackHoleState() {}

    @Nullable
    private static ClientLevel level() {
        return Minecraft.getInstance().level;
    }

    // ---- entry points for the backend's black_hole_fx phases ----

    /** CHARGE: the caster began to charge (no hole exists yet; the dot follows his action state). */
    public static void charge(int casterId, int standId, long startGameTime, int chargeTicks) {
        ClientLevel level = level();
        if (level != null) {
            BlackHoleCast.charge(level, casterId, standId, startGameTime, chargeTicks);
        }
    }

    /** CANCEL: the charge ended with no hole. */
    public static void cancelCharge(int casterId) {
        BlackHoleCast.cancel(casterId);
    }

    /** AIM, to the caster only, every five ticks of the charge: where a release would open the hole now. */
    public static void aim(Vec3 centre, boolean clamped, @Nullable String code) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.level != null) {
            BlackHoleCast.aim(mc.player.getId(), centre, clamped, code, mc.level.getGameTime());
        }
    }

    /** REFUSED, to the caster only: the release was refused; nothing opens. */
    public static void refused(@Nullable String code) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            BlackHoleCast.cancel(mc.player.getId());
        }
    }

    /** The release, when it is learnt otherwise than from the caster's action state. */
    public static void release(int casterId) {
        ClientLevel level = level();
        if (level != null) {
            BlackHoleCast.release(level, casterId);
        }
    }

    /** OPEN: the hole entity {@code holeId} formed at the target; its position and yaw come from the entity. */
    public static void open(int casterId, int holeId, boolean clamped, float aimedDistance) {
        BlackHoleCast.opened(casterId);
        Hole h = HOLES.get(holeId);
        if (h == null) {
            h = new Hole(holeId, casterId, false);
            HOLES.put(holeId, h);
        }
        h.clamped = clamped;
        h.aimedDistance = aimedDistance;
    }

    /** The hole entity {@code entityId} joined this client's level (it began to track it). */
    public static void tracked(int entityId) {
        TRACKED.put(entityId, 0);
    }

    /**
     * What this client's copy of a hole entity says; the owner is -1 until the entity's synced data arrived;
     * {@code collapseLeft} is the server's collapse ticks still to run while it is ending.
     */
    record Seen(int ownerId, Vec3 centre, float yawDeg, int age, boolean ending, int collapseLeft) {}

    /**
     * The tracked holes with no record get one once their owner is known; an OPEN that made one first is kept as it is.
     * {@code lookup} gives null for an entity that is gone or is no hole.
     */
    static void adoptTracked(IntFunction<Seen> lookup) {
        var it = TRACKED.int2IntEntrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            int id = entry.getIntKey();
            Seen seen = HOLES.containsKey(id) ? null : lookup.apply(id);
            if (seen == null) {
                it.remove();
            } else if (seen.ownerId() >= 0) {
                adopt(id, seen);
                it.remove();
            } else if (entry.getIntValue() >= OPEN_WAIT_TICKS) {
                it.remove();
            } else {
                entry.setValue(entry.getIntValue() + 1);
            }
        }
    }

    /**
     * A record from the entity alone: its clock at the entity's age (which, like the clock, stands still in stopped
     * time), so the disc is as grown as it is for everyone else. A collapsing hole joins its collapse where the server
     * has it (the ticks it has left), so the burst comes when it comes for everyone else.
     */
    static Hole adopt(int id, Seen seen) {
        Hole h = new Hole(id, seen.ownerId(), false);
        h.centre = seen.centre();
        h.yawDeg = seen.yawDeg();
        h.yawKnown = true;
        h.clock = h.prevClock = Math.max(0, seen.age());
        if (seen.ending()) {
            toPhase(h, Phase.COLLAPSING);
            int left = Math.max(0, Math.min(BlackHoleTimeline.COLLAPSE_TICKS, seen.collapseLeft()));
            h.phaseStart = h.clock - (BlackHoleTimeline.COLLAPSE_TICKS - left);
        }
        HOLES.put(id, h);
        return h;
    }

    @Nullable
    private static Seen seen(ClientLevel level, int id) {
        return level.getEntity(id) instanceof BlackHoleEntity e && !e.isRemoved()
                ? new Seen(e.ownerId(), e.position(), e.getYRot(), e.age(), e.ending(), e.collapseLeft()) : null;
    }

    /** A hole with no entity, at a given place (the isolate's fixture); returns its id for the other entry points. */
    public static int openVirtual(int casterId, Vec3 centre, float yawDeg) {
        BlackHoleCast.opened(casterId);
        int id = nextVirtual--;
        Hole h = new Hole(id, casterId, true);
        h.centre = centre;
        h.yawDeg = yawDeg;
        h.yawKnown = true;
        HOLES.put(id, h);
        return id;
    }

    /** SWALLOW: one position the hole swallowed this tick, with its kind (item, projectile, block, other). */
    public static void swallow(int holeId, Vec3 position, @Nullable String kind) {
        Hole h = HOLES.get(holeId);
        if (h == null || h.centre == null) {
            return;
        }
        boolean block = "block".equalsIgnoreCase(kind) || "BLOCK".equals(kind);
        h.swallows.addLast(new Swallow(position, h.clock, block));
        while (h.swallows.size() > MAX_SWALLOWS) {
            h.swallows.removeFirst();
        }
        // with the server's debris stream the torn-up blocks are drawn as they really fly (BlackHoleDebrisClient)
        if (block && !BlackHoleDebrisClient.negotiated()) {
            ClientLevel level = level();
            if (level != null) {
                BlackHoleInfall.fragment(level, h, position);
            }
        }
    }

    /** COLLAPSE: the end command; the fist closes and the burst comes four ticks later. */
    public static void collapse(int holeId) {
        Hole h = HOLES.get(holeId);
        if (h != null && h.phase == Phase.ACTIVE) {
            toPhase(h, Phase.COLLAPSING);
            fadeLoop(h, BlackHoleTimeline.LOOP_COLLAPSE_FADE_TICKS);
        }
    }

    /** END: BURST (the burst lands now), FIZZLE (no burst) or ZEROED (Gold Experience Requiem's return to zero). */
    public static void end(int holeId, EndKind kind) {
        Hole h = HOLES.get(holeId);
        if (h == null) {
            return;
        }
        boolean beforeBurst = h.phase == Phase.ACTIVE
                || (h.phase == Phase.COLLAPSING && h.age(h.clock) < BlackHoleTimeline.COLLAPSE_TICKS);
        switch (kind) {
            case BURST -> {
                if (h.phase == Phase.ACTIVE) {
                    toPhase(h, Phase.COLLAPSING);
                }
                if (h.phase == Phase.COLLAPSING && h.age(h.clock) < BlackHoleTimeline.COLLAPSE_TICKS) {
                    h.phaseStart = h.clock - BlackHoleTimeline.COLLAPSE_TICKS;
                }
                fadeLoop(h, 0);
            }
            case FIZZLE -> {
                if (beforeBurst) {
                    toPhase(h, Phase.FIZZLING);
                    fadeLoop(h, BlackHoleTimeline.LOOP_FIZZLE_FADE_TICKS);
                }
            }
            case ZEROED -> {
                if (beforeBurst) {
                    toPhase(h, Phase.ZEROING);
                    fadeLoop(h, BlackHoleTimeline.LOOP_ZERO_FADE_TICKS);
                }
            }
        }
    }

    public static void reset() {
        for (Hole h : HOLES.values()) {
            if (h.loop != null) {
                h.loop.stopNow();
            }
        }
        HOLES.clear();
        TRACKED.clear();
        BlackHoleCast.reset();
        BlackHoleInfall.clear();
    }

    // ---- inside ----

    private static void toPhase(Hole h, Phase phase) {
        shape(h, h.clock, h.from);
        h.phase = phase;
        h.phaseStart = h.clock;
    }

    private static void fadeLoop(Hole h, int ticks) {
        if (h.loop != null) {
            h.loop.fadeTo(0.0F, ticks, true);
        }
    }

    /** The hole's shape at its own time {@code t}. */
    static void shape(Hole h, float t, BlackHoleTimeline.Shape out) {
        float age = h.age(t);
        switch (h.phase) {
            case ACTIVE -> {
                if (h.frozen && h.clock == 0.0F) {
                    BlackHoleTimeline.formWaiting(out);
                } else {
                    BlackHoleTimeline.form(out, t);
                }
            }
            case COLLAPSING -> BlackHoleTimeline.collapse(out, h.from, age);
            case FIZZLING -> BlackHoleTimeline.fizzle(out, h.from, age);
            case ZEROING -> BlackHoleTimeline.zeroed(out, h.from, age);
        }
    }

    private static boolean over(Hole h) {
        float age = h.age(h.clock);
        return switch (h.phase) {
            case ACTIVE -> false;
            case COLLAPSING -> age >= BlackHoleTimeline.burstEndTicks();
            case FIZZLING -> age >= BlackHoleTimeline.FIZZLE_TICKS;
            case ZEROING -> age >= BlackHoleTimeline.zeroedEndTicks();
        };
    }

    /** The client tick: entities, clocks, the loop, the records that are done. */
    static void tick(ClientLevel level) {
        BlackHoleCast.tick(level);
        if (!TRACKED.isEmpty()) {
            adoptTracked(id -> seen(level, id));
        }
        Iterator<Int2ObjectMap.Entry<Hole>> it = HOLES.int2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            Hole h = it.next().getValue();
            Entity e = h.virtual ? null : level.getEntity(h.id);
            if (!h.virtual) {
                if (e != null && !e.isRemoved()) {
                    h.centre = e.position();
                    if (!h.yawKnown) {
                        h.yawDeg = e.getYRot();
                        h.yawKnown = true;
                    }
                    h.waitingTicks = 0;
                    h.goneTicks = -1;
                } else if (h.centre == null) {
                    if (++h.waitingTicks > OPEN_WAIT_TICKS) {
                        drop(h);
                        it.remove();
                    }
                    continue;
                } else if ((h.phase == Phase.ACTIVE || (h.phase == Phase.COLLAPSING && !h.burstDone(h.clock)))
                        && ++h.goneTicks > GONE_TICKS) {
                    // gone with no ending: it left this client's tracking
                    drop(h);
                    it.remove();
                    continue;
                }
            }
            h.frozen = e != null && !e.isRemoved() ? ClientTimeStopHandler.isEntityVisuallyFrozen(e)
                    : h.virtual && TimeStopState.isClientPhysicsCovered(level, new ChunkPos(BlockPos.containing(h.centre)));
            h.prevClock = h.clock;
            if (!h.frozen) {
                h.clock += 1.0F;
            }
            while (!h.swallows.isEmpty() && h.clock - h.swallows.peekFirst().at() > BlackHoleTimeline.SWALLOW_RING_TICKS) {
                h.swallows.removeFirst();
            }
            sound(h, e);
            if (over(h)) {
                drop(h);
                it.remove();
            }
        }
    }

    private static void sound(Hole h, @Nullable Entity e) {
        if (h.loop != null && h.loop.isStopped()) {
            h.loop = null;
        }
        if (h.phase != Phase.ACTIVE) {
            return;
        }
        if (h.loop == null && h.centre != null && !h.loopQuiet) {
            h.loop = BlackHoleSounds.start(BlackHoleSounds.LOOP, e, h.centre);
            h.loopQuiet = h.loop == null;
            h.soundFrozen = false;
        }
        if (h.loop != null && !h.loop.fadingOut()) {
            h.loop.follow(e, h.centre);
            if (h.frozen != h.soundFrozen) {
                h.soundFrozen = h.frozen;
                h.loop.fadeTo(h.frozen ? 0.0F : 1.0F, BlackHoleTimeline.LOOP_FROZEN_FADE_TICKS, false);
            }
        }
    }

    private static void drop(Hole h) {
        BlackHoleDebrisClient.VIEW.untracked(h.id);
        if (h.loop != null && !h.loop.fadingOut()) {
            h.loop.fadeTo(0.0F, BlackHoleTimeline.LOOP_FIZZLE_FADE_TICKS, true);
        }
    }

    static Iterable<Hole> holes() {
        return HOLES.values();
    }

    static boolean any() {
        return !HOLES.isEmpty() || BlackHoleCast.any();
    }

    @Nullable
    static Hole hole(int id) {
        return HOLES.get(id);
    }

    /** Where the client draws hole {@code holeId}, or null while it does not know it. */
    @Nullable
    public static Vec3 centre(int holeId) {
        Hole h = HOLES.get(holeId);
        return h == null ? null : h.centre;
    }
}
