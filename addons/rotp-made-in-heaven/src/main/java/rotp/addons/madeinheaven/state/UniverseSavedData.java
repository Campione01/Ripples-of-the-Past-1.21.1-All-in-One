package rotp.addons.madeinheaven.state;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.api.time.TimeImmunities;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The universe's saved record (DESIGN A.3, DECISIONS rounds 4 and 5), in the Overworld's data storage. The climb is
 * never saved: a restart during it ends it as before. Everything from the decision on is, so a restart in the
 * cinematic applies the cut that was due and one in the catch-up continues it. The cut changes the day time
 * (level.dat), players (playerdata) and this file, all written by the same save: a crash before it leaves all three
 * as before the cut, and {@link #cutDone()} keeps a cut from being applied twice.
 */
public final class UniverseSavedData extends SavedData implements UniverseView {
    public static final String FILE = MadeInHeavenAddon.MOD_ID + "_universe";

    private int epoch;
    private long skySeed;
    private UniverseStage stage = UniverseStage.NONE;
    private boolean cutStarted;
    private boolean cutDone;
    @Nullable private UUID ownerUuid;
    private long t0;
    private long preResetDayTime;
    private TimeAccelerationMode mode = TimeAccelerationMode.WORLD_ACCELERATES;
    private boolean ownerDiedBeforeCut;
    private CinematicKind cinematicKind = CinematicKind.NONE;
    private long cinematicStart;

    @Nullable UUID criticalSession;
    int criticalElapsed = -1;
    int criticalLastTick;
    @Nullable private UUID criticalOwner;
    private long criticalPoint = -1L;
    final ResetOrbit resetOrbit = new ResetOrbit();
    private final Set<UUID> criticalParticipants = new LinkedHashSet<>();
    private final Set<UUID> criticalPendingArrival = new LinkedHashSet<>();
    private int inventoryResetGeneration;
    private final Map<UUID, Integer> pendingInventoryResets = new LinkedHashMap<>();

    private boolean catchUpPending;
    private boolean catchUpRunning;
    private long curveStart;
    private long curveDistance;
    private double curveGrowth = CatchUpCurve.DEFAULT_GROWTH;
    private int curvePhaseTicks = CatchUpCurve.PHASE_TICKS;
    private long curveTick;

    private final Set<UUID> survivors = new LinkedHashSet<>();
    private final Set<UUID> pendingArrival = new LinkedHashSet<>();
    private final Set<UUID> deadPending = new LinkedHashSet<>();
    private final Set<UUID> rebirthPending = new LinkedHashSet<>();
    private final Set<UUID> reborn = new LinkedHashSet<>();
    private final Map<UUID, ListTag> heldItems = new LinkedHashMap<>();

    private int resetCount;
    private long lastResetGameTime = -1L;
    private long lastResetWallClock = -1L;
    private long completedGameTime = -1L;
    private long completedWallClock = -1L;

    @Nullable private CompoundTag archive;
    private final Set<Integer> keptArchives = new LinkedHashSet<>();

    private int forgetGeneration;
    private final Map<UUID, Integer> forgotten = new HashMap<>();

    // Not saved: a restart gives the owner five seconds again and the governor a fresh start, and the
    // cinematic's hold is made of transient modifiers and pauses.
    int ownerOfflineTicks;
    boolean ownerSeenSinceStart;
    final CatchUpGovernor governor = new CatchUpGovernor();
    boolean holdingWorld;

    public static UniverseSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(UniverseSavedData::new, UniverseSavedData::load), FILE);
    }

    @Override
    public boolean blocksClimb() {
        return criticalInProgress() || UniverseView.super.blocksClimb();
    }

    boolean criticalInProgress() {
        return criticalElapsed >= 0;
    }

    /** @param point the Overworld's game time now; the rules about who is left out are asked with it, later ones too */
    void beginCritical(UUID session, UUID owner, long point, int serverTick) {
        criticalSession = session;
        criticalOwner = owner;
        criticalPoint = point;
        criticalElapsed = 0;
        criticalLastTick = serverTick;
        criticalParticipants.clear();
        setDirty();
    }

    long criticalPoint() {
        return criticalPoint;
    }

    @Nullable
    UUID criticalOwner() {
        return criticalOwner;
    }

    void trackCriticalParticipant(UUID player) {
        if (criticalInProgress() && criticalParticipants.add(player)) {
            setDirty();
        }
    }

    int stepCritical(int serverTick) {
        criticalLastTick = serverTick;
        criticalElapsed++;
        setDirty();
        return criticalElapsed;
    }

    void queueCriticalArrivals() {
        criticalPendingArrival.addAll(criticalParticipants);
        setDirty();
    }

    boolean awaitsCriticalArrival(UUID player) {
        return criticalPendingArrival.contains(player);
    }

    void finishCriticalArrival(UUID player) {
        if (criticalPendingArrival.remove(player)) {
            setDirty();
        }
    }

    int nextInventoryResetGeneration() {
        setDirty();
        return ++inventoryResetGeneration;
    }

    void queueInventoryReset(UUID player, int generation) {
        pendingInventoryResets.put(player, generation);
        setDirty();
    }

    int consumeInventoryReset(UUID player) {
        Integer generation = pendingInventoryResets.remove(player);
        if (generation == null) {
            return 0;
        }
        setDirty();
        return generation;
    }

    void finishCritical() {
        criticalElapsed = -1;
        criticalParticipants.clear();
        resetCount++;
        setDirty();
    }

    @Override
    public int epoch() {
        return epoch;
    }

    @Override
    public long skySeed() {
        return skySeed;
    }

    @Override
    public UniverseStage stage() {
        return stage;
    }

    public boolean cutStarted() {
        return cutStarted;
    }

    public boolean cutDone() {
        return cutDone;
    }

    @Override
    @Nullable
    public UUID ownerUuid() {
        return ownerUuid;
    }

    @Override
    public long t0() {
        return t0;
    }

    /** The day time the old universe had reached when the reset was decided. */
    public long preResetDayTime() {
        return preResetDayTime;
    }

    /** The acceleration mode of the climb that crossed, which the catch-up keeps. */
    public TimeAccelerationMode mode() {
        return mode;
    }

    public boolean ownerDiedBeforeCut() {
        return ownerDiedBeforeCut;
    }

    @Override
    public CinematicKind cinematicKind() {
        return cinematicKind;
    }

    @Override
    public long cinematicStart() {
        return cinematicStart;
    }

    @Override
    public boolean catchUpPending() {
        return catchUpPending;
    }

    @Override
    public boolean catchUpRunning() {
        return catchUpRunning;
    }

    public long curveStart() {
        return curveStart;
    }

    public long curveTick() {
        return curveTick;
    }

    public CatchUpCurve curve() {
        return CatchUpCurve.of(curveDistance, curveGrowth, curvePhaseTicks);
    }

    @Override
    public float catchUpProgress() {
        if (stage == UniverseStage.COMPLETE) {
            return 1.0F;
        }
        if (stage != UniverseStage.CATCH_UP || curveDistance <= 0L) {
            return 0.0F;
        }
        CatchUpCurve curve = curve();
        return (float) curve.position(curveTick) / curve.distance();
    }

    /** Who lived through the acceleration into this universe: online at the cut, or arrived later at login. */
    public Set<UUID> survivors() {
        return Collections.unmodifiableSet(survivors);
    }

    public boolean isSurvivor(UUID player) {
        return survivors.contains(player);
    }

    /** Survivors who were offline at the cut and arrive at their next login. */
    public Set<UUID> pendingArrival() {
        return Collections.unmodifiableSet(pendingArrival);
    }

    /** Who died between the climb's start and the cut: they spectate until the catch-up ends. */
    public Set<UUID> deadPending() {
        return Collections.unmodifiableSet(deadPending);
    }

    /** The dead whose catch-up ended while they were away: reborn at their next login. */
    public Set<UUID> rebirthPending() {
        return Collections.unmodifiableSet(rebirthPending);
    }

    /** The dead reborn as new persons in this universe: no visions for them. */
    public Set<UUID> reborn() {
        return Collections.unmodifiableSet(reborn);
    }

    public boolean isReborn(UUID player) {
        return reborn.contains(player);
    }

    public int resetCount() {
        return resetCount;
    }

    public long lastResetGameTime() {
        return lastResetGameTime;
    }

    public long lastResetWallClock() {
        return lastResetWallClock;
    }

    /** The universe reset of this user, as the rules of the core about who is exempt from it are told. */
    static TimeImmunities.Rewinder rewinder(@Nullable UUID owner) {
        return new TimeImmunities.Rewinder(MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME), owner);
    }

    /** The cut's actual game time stays authoritative for actions performed after it, including a later login. */
    public boolean exemptFromCut(Entity entity) {
        return lastResetGameTime >= 0L
                && TimeImmunities.exemptFromRewind(entity, lastResetGameTime, rewinder(ownerUuid));
    }

    /** Whether a rule leaves this being out of the merged climb's crossing; asked about the absent when they return. */
    boolean exemptFromCrossing(Entity entity) {
        return criticalPoint >= 0L && TimeImmunities.exemptFromRewind(entity, criticalPoint, rewinder(criticalOwner));
    }

    /** Before the cut, the player-facing effects use the cinematic's scheduled crossing. */
    boolean exemptFromPendingCut(Entity entity) {
        return TimeImmunities.exemptFromRewind(entity, cinematicStart + UniverseTimeline.CUT_TICK, rewinder(ownerUuid));
    }

    boolean exemptFromCinematic(Entity entity) {
        return switch (cinematicKind) {
            case RESET -> cutDone ? exemptFromCut(entity) : exemptFromPendingCut(entity);
            case SECOND_RESET -> exemptFromCut(entity);
            default -> false;
        };
    }

    /** The game time the catch-up reached T0 at; -1 if it has not. */
    public long completedGameTime() {
        return completedGameTime;
    }

    public long completedWallClock() {
        return completedWallClock;
    }

    @Nullable
    public CompoundTag archive() {
        return archive == null ? null : archive.copy();
    }

    /** The epoch whose archive is on disk now, -1 if none. */
    public int archiveEpoch() {
        return archive == null ? -1 : archive.getInt("Epoch");
    }

    /** Epochs whose archive a second reset kept for administrators. */
    public Set<Integer> keptArchives() {
        return Collections.unmodifiableSet(keptArchives);
    }

    // The services' writes, all marking the record dirty.

    void beginReset(UUID owner, long startDayTime, long dayTimeNow, TimeAccelerationMode crossingMode,
            Set<UUID> dead, long gameTime) {
        stage = UniverseStage.CINEMATIC;
        cutStarted = false;
        cutDone = false;
        ownerUuid = owner;
        t0 = startDayTime;
        preResetDayTime = dayTimeNow;
        mode = crossingMode;
        ownerDiedBeforeCut = false;
        catchUpPending = false;
        catchUpRunning = false;
        curveTick = 0L;
        curveDistance = 0L;
        survivors.clear();
        pendingArrival.clear();
        deadPending.clear();
        deadPending.addAll(dead);
        deadPending.remove(owner);
        completedGameTime = -1L;
        completedWallClock = -1L;
        startCinematic(CinematicKind.RESET, gameTime);
    }

    void startCinematic(CinematicKind kind, long gameTime) {
        cinematicKind = kind;
        cinematicStart = gameTime;
        setDirty();
    }

    void endCinematic() {
        if (cinematicKind != CinematicKind.NONE) {
            cinematicKind = CinematicKind.NONE;
            setDirty();
        }
    }

    void markOwnerDiedBeforeCut() {
        ownerDiedBeforeCut = true;
        setDirty();
    }

    void startCut(CompoundTag record) {
        cutStarted = true;
        if (archive == null) {
            archive = record.copy();
        }
        setDirty();
    }

    void advanceEpoch(long seed, long gameTime, long wallClock) {
        epoch++;
        skySeed = seed;
        resetCount++;
        lastResetGameTime = gameTime;
        lastResetWallClock = wallClock;
        reborn.clear();
        setDirty();
    }

    void finishCut() {
        cutDone = true;
        stage = UniverseStage.CATCH_UP;
        catchUpPending = true;
        setDirty();
    }

    void addDead(UUID player) {
        if (!player.equals(ownerUuid) && deadPending.add(player)) {
            setDirty();
        }
    }

    void addPendingArrival(UUID player) {
        if (pendingArrival.add(player)) {
            setDirty();
        }
    }

    void arrived(UUID player) {
        pendingArrival.remove(player);
        survivors.add(player);
        setDirty();
    }

    void excludeFromReset(UUID player) {
        boolean changed = pendingArrival.remove(player);
        changed |= deadPending.remove(player);
        changed |= rebirthPending.remove(player);
        changed |= survivors.remove(player);
        if (changed) {
            setDirty();
        }
    }

    void startCurve(long startDayTime, CatchUpCurve curve) {
        catchUpPending = false;
        catchUpRunning = true;
        curveStart = startDayTime;
        curveDistance = curve.distance();
        curveGrowth = curve.growth();
        curvePhaseTicks = curve.phaseTicks();
        curveTick = 0L;
        ownerOfflineTicks = 0;
        governor.reset();
        setDirty();
    }

    void stepCurve(long tick) {
        curveTick = tick;
        setDirty();
    }

    void stopCatchUp() {
        catchUpPending = false;
        catchUpRunning = false;
        ownerOfflineTicks = 0;
        governor.reset();
        setDirty();
    }

    void complete(long gameTime, long wallClock) {
        stopCatchUp();
        stage = UniverseStage.COMPLETE;
        completedGameTime = gameTime;
        completedWallClock = wallClock;
        setDirty();
    }

    void secondReset() {
        stopCatchUp();
        stage = UniverseStage.SECOND_RESET;
        ownerDiedBeforeCut = false;
        setDirty();
    }

    /** The dead of the reset whose catch-up just ended: moved on to rebirth, now or at their next login. */
    Set<UUID> takeDeadForRebirth() {
        Set<UUID> due = new LinkedHashSet<>(deadPending);
        deadPending.clear();
        rebirthPending.addAll(due);
        setDirty();
        return due;
    }

    void markReborn(UUID player) {
        rebirthPending.remove(player);
        deadPending.remove(player);
        reborn.add(player);
        setDirty();
    }

    void holdItems(UUID player, ListTag items) {
        ListTag held = heldItems.computeIfAbsent(player, ignored -> new ListTag());
        held.addAll(items);
        setDirty();
    }

    @Nullable
    ListTag takeHeldItems(UUID player) {
        ListTag items = heldItems.remove(player);
        if (items != null) {
            setDirty();
        }
        return items;
    }

    /**
     * A player has another id from now on: if the former one is among the dead they are, with the drops held for it. What waits
     * for the new one was meant for a body of an earlier time under that name, which nobody has any more.
     */
    void deadGoesOnAs(UUID former, UUID player) {
        boolean emptyingWaited = pendingInventoryResets.remove(player) != null;
        boolean arrivalWaited = criticalPendingArrival.remove(player);
        if (emptyingWaited || arrivalWaited) {
            setDirty();
        }
        ListTag held = takeHeldItems(former);
        if (held != null) {
            holdItems(player, held);
        }
        if (deadPending.remove(former)) {
            deadPending.add(player);
            setDirty();
        }
        if (rebirthPending.remove(former)) {
            rebirthPending.add(player);
            setDirty();
        }
    }

    boolean holdsItems(UUID player) {
        return heldItems.containsKey(player);
    }

    /** Deleted when the catch-up completes (DECISIONS round 2). */
    void dropArchive() {
        archive = null;
        setDirty();
    }

    /** Kept for administrators after a second reset. */
    void keepArchive() {
        if (archive != null) {
            keptArchives.add(archive.getInt("Epoch"));
        }
        archive = null;
        setDirty();
    }

    int forget(UUID player) {
        forgotten.put(player, ++forgetGeneration);
        setDirty();
        return forgetGeneration;
    }

    int forgetGeneration() {
        return forgetGeneration;
    }

    /** The generation at which this player became a new person, 0 if he never did. */
    int forgottenAt(UUID player) {
        return forgotten.getOrDefault(player, 0);
    }

    boolean forgetsAnyone() {
        return !forgotten.isEmpty();
    }

    /** Back to no universe reset at all; for tests and administrators. */
    public void wipe() {
        resetOrbit.clear();
        epoch = 0;
        skySeed = 0L;
        stage = UniverseStage.NONE;
        cutStarted = false;
        cutDone = false;
        ownerUuid = null;
        t0 = 0L;
        preResetDayTime = 0L;
        mode = TimeAccelerationMode.WORLD_ACCELERATES;
        ownerDiedBeforeCut = false;
        cinematicKind = CinematicKind.NONE;
        cinematicStart = 0L;
        curveTick = 0L;
        curveDistance = 0L;
        curveStart = 0L;
        stopCatchUp();
        survivors.clear();
        pendingArrival.clear();
        deadPending.clear();
        rebirthPending.clear();
        reborn.clear();
        heldItems.clear();
        resetCount = 0;
        criticalSession = null;
        criticalOwner = null;
        criticalPoint = -1L;
        criticalElapsed = -1;
        criticalParticipants.clear();
        criticalPendingArrival.clear();
        // Player data retains its applied generation across a universe-state wipe.
        pendingInventoryResets.clear();
        lastResetGameTime = -1L;
        lastResetWallClock = -1L;
        completedGameTime = -1L;
        completedWallClock = -1L;
        archive = null;
        keptArchives.clear();
        forgetGeneration = 0;
        forgotten.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        resetOrbit.save(tag);
        tag.putInt("Epoch", epoch);
        tag.putLong("SkySeed", skySeed);
        tag.putString("Stage", stage.name());
        tag.putBoolean("CutStarted", cutStarted);
        tag.putBoolean("CutDone", cutDone);
        if (ownerUuid != null) {
            tag.putUUID("Owner", ownerUuid);
        }
        tag.putLong("T0", t0);
        tag.putLong("PreResetDayTime", preResetDayTime);
        tag.putString("Mode", mode.name());
        tag.putBoolean("OwnerDiedBeforeCut", ownerDiedBeforeCut);
        tag.putString("Cinematic", cinematicKind.name());
        tag.putLong("CinematicStart", cinematicStart);
        tag.putBoolean("CatchUpPending", catchUpPending);
        tag.putBoolean("CatchUpRunning", catchUpRunning);
        tag.putLong("CurveStart", curveStart);
        tag.putLong("CurveDistance", curveDistance);
        tag.putDouble("CurveGrowth", curveGrowth);
        tag.putInt("CurvePhaseTicks", curvePhaseTicks);
        tag.putLong("CurveTick", curveTick);
        tag.put("Survivors", uuids(survivors));
        tag.put("PendingArrival", uuids(pendingArrival));
        tag.put("DeadPending", uuids(deadPending));
        tag.put("RebirthPending", uuids(rebirthPending));
        tag.put("Reborn", uuids(reborn));
        CompoundTag held = new CompoundTag();
        heldItems.forEach((player, items) -> held.put(player.toString(), items.copy()));
        tag.put("HeldItems", held);
        tag.putInt("ResetCount", resetCount);
        tag.putInt("InventoryResetGeneration", inventoryResetGeneration);
        CompoundTag inventoryResets = new CompoundTag();
        pendingInventoryResets.forEach((player, generation) -> inventoryResets.putInt(player.toString(), generation));
        tag.put("PendingInventoryResets", inventoryResets);
        if (criticalSession != null) {
            tag.putUUID("CriticalSession", criticalSession);
            if (criticalOwner != null) {
                tag.putUUID("CriticalOwner", criticalOwner);
            }
            tag.putLong("CriticalPoint", criticalPoint);
            tag.putInt("CriticalElapsed", criticalElapsed);
            tag.put("CriticalParticipants", uuids(criticalParticipants));
            tag.put("CriticalPendingArrival", uuids(criticalPendingArrival));
        }
        tag.putLong("LastResetGameTime", lastResetGameTime);
        tag.putLong("LastResetWallClock", lastResetWallClock);
        tag.putLong("CompletedGameTime", completedGameTime);
        tag.putLong("CompletedWallClock", completedWallClock);
        if (archive != null) {
            tag.put("Archive", archive.copy());
        }
        tag.putIntArray("KeptArchives", keptArchives.stream().mapToInt(Integer::intValue).toArray());
        tag.putInt("ForgetGeneration", forgetGeneration);
        CompoundTag forgottenTag = new CompoundTag();
        forgotten.forEach((player, generation) -> forgottenTag.putInt(player.toString(), generation));
        tag.put("Forgotten", forgottenTag);
        return tag;
    }

    public static UniverseSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        UniverseSavedData data = new UniverseSavedData();
        data.resetOrbit.load(tag);
        data.epoch = tag.getInt("Epoch");
        data.skySeed = tag.getLong("SkySeed");
        data.stage = enumOf(UniverseStage.class, tag.getString("Stage"), UniverseStage.NONE);
        data.cutStarted = tag.getBoolean("CutStarted");
        data.cutDone = tag.getBoolean("CutDone");
        data.ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        data.t0 = tag.getLong("T0");
        data.preResetDayTime = tag.getLong("PreResetDayTime");
        data.mode = enumOf(TimeAccelerationMode.class, tag.getString("Mode"), TimeAccelerationMode.WORLD_ACCELERATES);
        data.ownerDiedBeforeCut = tag.getBoolean("OwnerDiedBeforeCut");
        data.cinematicKind = enumOf(CinematicKind.class, tag.getString("Cinematic"), CinematicKind.NONE);
        data.cinematicStart = tag.getLong("CinematicStart");
        data.catchUpPending = tag.getBoolean("CatchUpPending");
        data.catchUpRunning = tag.getBoolean("CatchUpRunning");
        data.curveStart = tag.getLong("CurveStart");
        data.curveDistance = tag.getLong("CurveDistance");
        data.curveGrowth = tag.contains("CurveGrowth", Tag.TAG_DOUBLE)
                ? tag.getDouble("CurveGrowth") : CatchUpCurve.DEFAULT_GROWTH;
        data.curvePhaseTicks = tag.contains("CurvePhaseTicks", Tag.TAG_INT)
                ? tag.getInt("CurvePhaseTicks") : CatchUpCurve.PHASE_TICKS;
        data.curveTick = tag.getLong("CurveTick");
        readUuids(tag.getList("Survivors", Tag.TAG_INT_ARRAY), data.survivors);
        readUuids(tag.getList("PendingArrival", Tag.TAG_INT_ARRAY), data.pendingArrival);
        readUuids(tag.getList("DeadPending", Tag.TAG_INT_ARRAY), data.deadPending);
        readUuids(tag.getList("RebirthPending", Tag.TAG_INT_ARRAY), data.rebirthPending);
        readUuids(tag.getList("Reborn", Tag.TAG_INT_ARRAY), data.reborn);
        CompoundTag held = tag.getCompound("HeldItems");
        for (String key : held.getAllKeys()) {
            UUID player = uuidOf(key);
            if (player != null) {
                data.heldItems.put(player, held.getList(key, Tag.TAG_COMPOUND).copy());
            }
        }
        data.resetCount = tag.getInt("ResetCount");
        data.inventoryResetGeneration = tag.getInt("InventoryResetGeneration");
        CompoundTag inventoryResets = tag.getCompound("PendingInventoryResets");
        for (String key : inventoryResets.getAllKeys()) {
            UUID player = uuidOf(key);
            int generation = inventoryResets.getInt(key);
            if (player != null && generation > 0) {
                data.pendingInventoryResets.put(player, generation);
            }
        }
        if (tag.hasUUID("CriticalSession")) {
            data.criticalSession = tag.getUUID("CriticalSession");
            data.criticalOwner = tag.hasUUID("CriticalOwner") ? tag.getUUID("CriticalOwner") : null;
            data.criticalPoint = tag.contains("CriticalPoint") ? tag.getLong("CriticalPoint") : -1L;
            data.criticalElapsed = Math.clamp(tag.getInt("CriticalElapsed"), -1, CriticalPointService.END_TICK - 1);
            readUuids(tag.getList("CriticalParticipants", Tag.TAG_INT_ARRAY), data.criticalParticipants);
            readUuids(tag.getList("CriticalPendingArrival", Tag.TAG_INT_ARRAY), data.criticalPendingArrival);
        }
        data.lastResetGameTime = tag.contains("LastResetGameTime") ? tag.getLong("LastResetGameTime") : -1L;
        data.lastResetWallClock = tag.contains("LastResetWallClock") ? tag.getLong("LastResetWallClock") : -1L;
        data.completedGameTime = tag.contains("CompletedGameTime") ? tag.getLong("CompletedGameTime") : -1L;
        data.completedWallClock = tag.contains("CompletedWallClock") ? tag.getLong("CompletedWallClock") : -1L;
        data.archive = tag.contains("Archive", Tag.TAG_COMPOUND) ? tag.getCompound("Archive").copy() : null;
        for (int kept : tag.getIntArray("KeptArchives")) {
            data.keptArchives.add(kept);
        }
        data.forgetGeneration = tag.getInt("ForgetGeneration");
        CompoundTag forgottenTag = tag.getCompound("Forgotten");
        for (String key : forgottenTag.getAllKeys()) {
            UUID player = uuidOf(key);
            if (player != null) {
                data.forgotten.put(player, forgottenTag.getInt(key));
            }
        }
        return data;
    }

    private static ListTag uuids(Set<UUID> players) {
        ListTag list = new ListTag();
        for (UUID player : players) {
            list.add(NbtUtils.createUUID(player));
        }
        return list;
    }

    private static void readUuids(ListTag list, Set<UUID> into) {
        for (Tag element : list) {
            try {
                into.add(NbtUtils.loadUUID(element));
            }
            catch (IllegalArgumentException ignored) {
                // a malformed entry is dropped
            }
        }
    }

    @Nullable
    private static UUID uuidOf(String text) {
        try {
            return UUID.fromString(text);
        }
        catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String name, E fallback) {
        try {
            return name.isEmpty() ? fallback : Enum.valueOf(type, name);
        }
        catch (IllegalArgumentException unknown) {
            return fallback;
        }
    }
}
