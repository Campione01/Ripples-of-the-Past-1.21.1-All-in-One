package rotp.addons.madeinheaven.state;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class TimeAccelerationState {
    @Nullable private UUID ownerUuid;
    @Nullable private UUID occurrenceId;
    private boolean active;
    private int phase;
    private int tickCounter;
    private int pausedAtServerTick;
    private TimeAccelerationMode mode =
            TimeAccelerationMode.WORLD_ACCELERATES;
    private TimeAccelerationKind kind = TimeAccelerationKind.CLIMB;
    private boolean mergedClimb;
    @Nullable UUID flowField;
    boolean thinkingActive;
    @Nullable private ClimbSnapshot clientClimb;
    // A catch-up may run in every dimension; the climb only in the Overworld.
    private boolean allLevels;
    // Rule G3: the day time the acceleration has set; no rewind sets it back.
    private boolean ownsDayTime;
    private long dayTime;
    // Explicit for a stopped clock, the saved catch-up curve and client snapshots.
    private long clockOverride = -1L;
    final WorldAging aging = new WorldAging();

    public long dayTicksPerTick() {
        if (!active) {
            return 1L;
        }
        return clockOverride >= 0L ? clockOverride : TimeAccelerationRates.dayTicksPerTick(phase);
    }

    public boolean setClockRate(long rate) {
        long previous = dayTicksPerTick();
        clockOverride = rate;
        return previous != dayTicksPerTick();
    }
    // T0: the day time the climb started at, which a new universe catches up with.
    private long startDayTime;
    // The catch-up's governed multiplier of random ticks, block entities and non-living entities; 0: not governed.
    private int governedMultiplier;
    // A World effect alteration limits the native multiplier throughout this session. Zero means no limit.
    private int multiplierLimit;
    private boolean weatherReleased;
    // Players who died during the climb: the dead of a reset.
    private final Set<UUID> deadDuringClimb = new LinkedHashSet<>();
    // 1.16 kept one count per time stopper across accelerations and only
    // reset it when it cut that time stop short.
    private final Map<LivingEntity, Integer> timeStopTicks =
            new WeakHashMap<>();

    @Nullable
    public UUID ownerUuid() {
        return ownerUuid;
    }

    public boolean active() {
        return active;
    }

    @Nullable
    UUID occurrenceId() {
        return occurrenceId;
    }

    public boolean hasSession() {
        return ownerUuid != null;
    }

    public boolean ownsSession(UUID candidate) {
        return candidate.equals(ownerUuid);
    }

    public int phase() {
        return phase;
    }

    public int tickCounter() {
        return tickCounter;
    }

    public TimeAccelerationMode mode() {
        return mode;
    }

    public TimeAccelerationKind kind() {
        return kind;
    }

    public boolean isCatchUp() {
        return hasSession() && kind == TimeAccelerationKind.CATCH_UP;
    }

    public boolean isMergedClimb() {
        return mergedClimb;
    }

    public record ClimbSnapshot(UUID session, float progress, float motionRate, float skyRate,
            boolean thinkingActive, float thoughtRate) {}

    @Nullable
    public ClimbSnapshot climbSnapshot() {
        if (clientClimb != null) {
            return clientClimb;
        }
        if (!mergedClimb || occurrenceId == null) {
            return null;
        }
        float progress = ClimbTimeFlow.progress(tickCounter);
        return new ClimbSnapshot(occurrenceId, progress, active ? worldTickMultiplier() : 1.0F,
                dayTicksPerTick(),
                thinkingActive, thinkingActive ? ClimbTimeFlow.thoughtRate(progress) : 1.0F);
    }

    public boolean allLevels() {
        return allLevels;
    }

    /** Whether this session's time runs in the level: the climb's in the Overworld, a catch-up's maybe everywhere. */
    public boolean covers(Level level) {
        return level.dimension() == Level.OVERWORLD
                || allLevels && kind == TimeAccelerationKind.CATCH_UP;
    }

    public boolean othersFallBehind() {
        return active && mode == TimeAccelerationMode.OTHERS_FALL_BEHIND;
    }

    public boolean worldAccelerates() {
        return active && mode == TimeAccelerationMode.WORLD_ACCELERATES;
    }

    boolean acceleratesWeather() {
        return worldAccelerates() && !weatherReleased;
    }

    void releaseWeather() {
        weatherReleased = true;
    }

    public boolean isOwner(UUID candidate) {
        return active && ownsSession(candidate);
    }

    public void begin(UUID owner, TimeAccelerationMode nextMode) {
        ownerUuid = owner;
        occurrenceId = UUID.randomUUID();
        active = true;
        phase = 0;
        tickCounter = 0;
        pausedAtServerTick = 0;
        mode = nextMode;
        mergedClimb = false;
        thinkingActive = false;
        ownsDayTime = false;
        kind = TimeAccelerationKind.CLIMB;
        allLevels = false;
        governedMultiplier = 0;
        multiplierLimit = 0;
        weatherReleased = false;
        deadDuringClimb.clear();
        clockOverride = -1L;
        aging.reset();
    }

    void beginMergedClimb(UUID owner) {
        begin(owner, TimeAccelerationMode.WORLD_ACCELERATES);
        mergedClimb = true;
    }

    /** The catch-up's session: its phase follows the curve (CatchUpService), not the climb's counter. */
    public void beginCatchUp(UUID owner, TimeAccelerationMode nextMode, boolean everyLevel) {
        begin(owner, nextMode);
        kind = TimeAccelerationKind.CATCH_UP;
        allLevels = everyLevel;
    }

    public void advance(int nextPhase) {
        phase = nextPhase;
        tickCounter++;
    }

    void pause(int serverTick) {
        active = false;
        clockOverride = -1L;
        ownsDayTime = false;
        pausedAtServerTick = serverTick;
    }

    void resume(int serverTick) {
        long elapsed = Integer.toUnsignedLong(serverTick - pausedAtServerTick);
        tickCounter = (int) Math.max(0L, tickCounter - elapsed);
        // Phase 1 starts on the first acceleration tick, not after the first interval.
        phase = tickCounter == 0 ? 0
                : 1 + (tickCounter - 1) / TimeAccelerationService.LEGACY_PHASE_TICKS;
        pausedAtServerTick = 0;
        active = true;
    }

    public boolean ownsDayTime() {
        return ownsDayTime;
    }

    public long dayTime() {
        return dayTime;
    }

    public void ownDayTime(long time) {
        dayTime = time;
        ownsDayTime = true;
    }

    public long startDayTime() {
        return startDayTime;
    }

    public void recordStart(long time) {
        startDayTime = time;
    }

    /** The multiplier of the channels the catch-up's governor holds back: the phase's, or less. */
    public int worldTickMultiplier() {
        int multiplier = multiplier();
        return governedMultiplier > 0 ? Math.min(multiplier, governedMultiplier) : multiplier;
    }

    public int multiplier() {
        return multiplierAtPhase(phase);
    }

    int multiplierAtPhase(int phase) {
        int base = TimeLagRates.lagMultiplier(phase);
        return multiplierLimit == 0 ? base : Math.min(base, multiplierLimit);
    }

    public int multiplierLimit() {
        return multiplierLimit;
    }

    boolean lowerMultiplier(int next) {
        if (next < 1 || next >= multiplier()) {
            return false;
        }
        multiplierLimit = next;
        return true;
    }

    public void govern(int multiplier) {
        governedMultiplier = Math.max(0, multiplier);
    }

    public void recordDeath(UUID player) {
        if (hasSession() && kind == TimeAccelerationKind.CLIMB && !mergedClimb && !ownsSession(player)) {
            deadDuringClimb.add(player);
        }
    }

    public Set<UUID> deadDuringClimb() {
        return Collections.unmodifiableSet(deadDuringClimb);
    }

    public int countTimeStopTick(LivingEntity entity) {
        int ticks = timeStopTicks.getOrDefault(entity, 0) + 1;
        timeStopTicks.put(entity, ticks);
        return ticks;
    }

    public void resetTimeStopTicks(LivingEntity entity) {
        timeStopTicks.put(entity, 0);
    }

    public void clear() {
        ownerUuid = null;
        occurrenceId = null;
        active = false;
        phase = 0;
        tickCounter = 0;
        pausedAtServerTick = 0;
        ownsDayTime = false;
        kind = TimeAccelerationKind.CLIMB;
        mergedClimb = false;
        thinkingActive = false;
        allLevels = false;
        governedMultiplier = 0;
        multiplierLimit = 0;
        weatherReleased = false;
        deadDuringClimb.clear();
        clockOverride = -1L;
        aging.reset();
    }

    /** The session as a whole-world history mark keeps it (AccelerationHistory); an empty tag for none. */
    public CompoundTag saveForHistory() {
        CompoundTag tag = new CompoundTag();
        if (ownerUuid == null) {
            return tag;
        }
        tag.putUUID("Owner", ownerUuid);
        tag.putBoolean("Active", active);
        tag.putInt("Phase", phase);
        tag.putInt("Counter", tickCounter);
        tag.putInt("PausedAt", pausedAtServerTick);
        tag.putInt("Mode", mode.ordinal());
        tag.putInt("Kind", kind.ordinal());
        if (mergedClimb) {
            tag.putBoolean("MergedClimb", true);
        }
        tag.putBoolean("AllLevels", allLevels);
        tag.putBoolean("OwnsDayTime", ownsDayTime);
        tag.putLong("DayTime", dayTime);
        tag.putLong("StartDayTime", startDayTime);
        tag.putInt("Governed", governedMultiplier);
        if (multiplierLimit > 0) {
            tag.putInt("MultiplierLimit", multiplierLimit);
        }
        if (weatherReleased) {
            tag.putBoolean("WeatherReleased", true);
        }
        ListTag dead = new ListTag();
        for (UUID player : deadDuringClimb) {
            dead.add(NbtUtils.createUUID(player));
        }
        tag.put("DeadDuringClimb", dead);
        return tag;
    }

    /** Back to what {@link #saveForHistory} kept: no session for an empty tag. */
    public void loadFromHistory(CompoundTag tag) {
        clear();
        if (!tag.hasUUID("Owner")) {
            return;
        }
        ownerUuid = tag.getUUID("Owner");
        occurrenceId = UUID.randomUUID();
        active = tag.getBoolean("Active");
        phase = tag.getInt("Phase");
        tickCounter = tag.getInt("Counter");
        pausedAtServerTick = tag.getInt("PausedAt");
        mode = TimeAccelerationMode.values()[Math.floorMod(tag.getInt("Mode"), TimeAccelerationMode.values().length)];
        kind = TimeAccelerationKind.values()[Math.floorMod(tag.getInt("Kind"), TimeAccelerationKind.values().length)];
        mergedClimb = kind == TimeAccelerationKind.CLIMB && tag.getBoolean("MergedClimb");
        allLevels = tag.getBoolean("AllLevels");
        ownsDayTime = tag.getBoolean("OwnsDayTime");
        dayTime = tag.getLong("DayTime");
        startDayTime = tag.getLong("StartDayTime");
        governedMultiplier = tag.getInt("Governed");
        multiplierLimit = Math.max(0, tag.getInt("MultiplierLimit"));
        weatherReleased = tag.getBoolean("WeatherReleased");
        for (Tag player : tag.getList("DeadDuringClimb", Tag.TAG_INT_ARRAY)) {
            deadDuringClimb.add(NbtUtils.loadUUID(player));
        }
    }

    public void applyClientSnapshot(
            @Nullable UUID owner,
            boolean nextActive,
            int nextPhase,
            TimeAccelerationMode nextMode,
            TimeAccelerationKind nextKind,
            boolean nextAllLevels,
            int nextMultiplierLimit) {
        ownerUuid = owner;
        active = nextActive;
        phase = nextPhase;
        mode = nextMode;
        kind = nextKind;
        allLevels = nextAllLevels;
        multiplierLimit = nextMultiplierLimit;
        tickCounter = 0;
        applyClimbSnapshot(null);
    }

    public void applyClimbSnapshot(@Nullable ClimbSnapshot snapshot) {
        clientClimb = snapshot;
        mergedClimb = snapshot != null;
        occurrenceId = snapshot != null ? snapshot.session() : null;
    }
}
