package rotp.addons.madeinheaven.state;

import rotp.addons.madeinheaven.flight.FlightChunkSkip;
import rotp.core.api.control.PlayerFlightTransit;

import rotp.core.customobjects.AfterimageEntity;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.network.TimeAccelerationStatePayload;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.PacketDistributor;

// The server keeps its tick rate. The acceleration owns the date (G3) and shortens other users'
// time stops. The climb runs simulation through a separate, bounded time-flow field.
public final class TimeAccelerationService {
    public static final int BUFF_PHASE = 4;
    public static final int LAST_PHASE = TimeLagRates.LAST_PHASE;
    public static final int LEGACY_PHASE_TICKS = 150;
    /** The tick counter at which phase 31, the top rate, begins. */
    public static final int TOP_PHASE_START = LEGACY_PHASE_TICKS * LAST_PHASE;
    // ServerLevel.THUNDER_DELAY, which is private
    private static final IntProvider THUNDER_DELAY =
            UniformInt.of(12000, 180000);

    private TimeAccelerationService() {}

    public static boolean start(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (state.hasSession()
                || !level.getGameRules().getBoolean(
                        GameRules.RULE_DAYLIGHT)
                || !canStart(owner)) {
            return false;
        }
        // A new universe that stopped short of T0 waits for its owner's next
        // acceleration, in any dimension; no climb while a reset is under way.
        UniverseSavedData universe = UniverseSavedData.get(level.getServer());
        if (universe.awaitsCatchUpBy(owner.getUUID())) {
            return CatchUpService.resume(owner);
        }
        if (universe.blocksClimb()
                || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        beginClimb(owner, level, state, TimeAccelerationMode.WORLD_ACCELERATES, true);
        return true;
    }

    /**
     * The fate ledger's start of a climb recorded before a whole-world rewind, at its moment after it, with no
     * conditions (no Stand out, no daylight rule): only a running session, a reset under way, another dimension or the
     * Stand no longer his keep it from starting.
     */
    static boolean startByFate(ServerPlayer owner, TimeAccelerationMode mode) {
        return startByFate(owner, mode, false);
    }

    static boolean startByFate(ServerPlayer owner, TimeAccelerationMode mode, boolean mergedClimb) {
        ServerLevel level = owner.serverLevel();
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        if (state.hasSession() || !stillOwnsStandPower(owner) || level.dimension() != Level.OVERWORLD
                || UniverseSavedData.get(level.getServer()).blocksClimb()) {
            return false;
        }
        beginClimb(owner, level, state, mode, mergedClimb);
        return true;
    }

    private static void beginClimb(
            ServerPlayer owner, ServerLevel level, TimeAccelerationState state, TimeAccelerationMode mode,
            boolean mergedClimb) {
        if (mergedClimb) {
            state.beginMergedClimb(owner.getUUID());
            TimeFlowFields.resetMovementInput(owner);
            ClimbTimeFlow.refresh(level.getServer(), state, true);
        }
        else {
            state.begin(owner.getUUID(), mode);
        }
        state.ownDayTime(level.getDayTime());
        state.recordStart(level.getDayTime());
        playLoopSounds(level, owner);
        syncAll(level.getServer(), state);
        AccelerationHistory.record(owner, "start", state);
    }

    /** A whole-world rewind puts the session back as it was at the mark (AccelerationHistory); an empty tag for none. */
    static void restoreSession(MinecraftServer server, CompoundTag saved) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(server.overworld());
        stopLoopSounds(server);
        ClimbTimeFlow.remove(server, state);
        TimeLagService.endAll(server);
        state.loadFromHistory(saved);
        if (state.active()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(state.ownerUuid());
            if (owner != null) {
                if (state.isMergedClimb()) {
                    TimeFlowFields.resetMovementInput(owner);
                    ClimbTimeFlow.refresh(server, state, true);
                }
                playLoopSounds(owner.serverLevel(), owner);
            }
        }
        syncAll(server, state);
    }

    public static boolean togglePause(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        // A catch-up is stopped, not paused: its next acceleration grows from slow again.
        if (level.dimension() != Level.OVERWORLD || !owner.isAlive() || state.isCatchUp()
                || !stillOwnsStandPower(owner) || !state.ownsSession(owner.getUUID())) {
            return false;
        }
        MinecraftServer server = level.getServer();
        if (state.active()) {
            state.pause(server.getTickCount());
            FlightChunkSkip.INSTANCE.interrupt(owner);
            stopLoopSounds(server);
            ClimbTimeFlow.remove(server, state);
            TimeLagService.endAll(server);
        }
        else {
            state.resume(server.getTickCount());
            state.ownDayTime(level.getDayTime());
            if (state.isMergedClimb()) {
                TimeFlowFields.resetMovementInput(owner);
                ClimbTimeFlow.refresh(server, state, true);
            }
            playLoopSounds(level, owner);
            TimeLagService.reconcileAttributes(server.getPlayerList().getPlayers());
        }
        syncAll(server, state);
        return true;
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        // A catch-up's session belongs to CatchUpService.
        if (!state.hasSession() || state.isCatchUp()) {
            return;
        }
        if (endWithoutOwner(server, level, state)
                || !state.active()) {
            return;
        }
        ServerPlayer owner =
                server.getPlayerList().getPlayer(
                        state.ownerUuid());

        TimeStopState timeStop =
                level.getData(ModDataAttachmentTypes.TIME_STOP);
        shortenTimeStops(level, state, timeStop);
        TimeLagService.reconcileAttributes(
                server.getPlayerList().getPlayers());
        long dayTime = ownedDayTime(level, state);
        // 1.16 onAccelerate: nothing advances while the owner stands in
        // stopped time.
        if (timeStop.isTimeStopped(owner)) {
            setDayTime(level, state, dayTime);
            boolean clockStopped = state.setClockRate(0L);
            if (ClimbTimeFlow.refresh(server, state, false) || clockStopped) {
                syncAll(server, state);
            }
            return;
        }

        // Change the date independently of the world's bounded simulation rate.
        int phase = state.phase();
        int counter = state.tickCounter();
        boolean clockResumed = state.setClockRate(-1L);
        int nextPhase = counter % LEGACY_PHASE_TICKS == 0 && phase <= LAST_PHASE ? phase + 1 : phase;
        long rate = TimeAccelerationRates.dayTicksPerTick(nextPhase);
        long extraDayTime = rate - (state.ownsDayTime() && dayTime > state.dayTime() ? 1L : 0L);
        if (phase > LAST_PHASE
                && counter - TOP_PHASE_START
                        >= MadeInHeavenServerConfig.universe().topPhaseHoldTicks()) {
            setDayTime(level, state, dayTime + extraDayTime);
            UniverseResetService.onClimbEnd(owner, state);
            clear(level, ClearReason.UNIVERSE_RESET);
            return;
        }
        state.advance(nextPhase);
        setDayTime(level, state, dayTime + extraDayTime);
        tickAcceleratedWeather(level, state, phase);
        state.aging.tick(server, state, rate);
        ownerTick(owner, phase);
        boolean thoughtChanged = ClimbTimeFlow.refresh(server, state, true);
        if (clockResumed || nextPhase != phase || thoughtChanged || state.isMergedClimb() && state.tickCounter() % 20 == 0) {
            syncAll(server, state);
        }
    }

    // Ends a session whose owner can hold it no longer. Asked at the two ends of a server tick and not where a Stand
    // is taken away, for a rewind takes one off for a moment and puts it back. A catch-up goes on in any dimension,
    // through a death and five seconds offline (CatchUpService); only the loss of the Stand ends it here.
    private static boolean endWithoutOwner(
            MinecraftServer server, ServerLevel level, TimeAccelerationState state) {
        ServerPlayer owner = server.getPlayerList().getPlayer(state.ownerUuid());
        boolean present = owner != null && owner.isAlive();
        if (state.isCatchUp()) {
            if (!present || stillOwnsStandPower(owner)) {
                return false;
            }
            CatchUpService.onOwnerEnd(server, ClearReason.STAND_LOSS);
            return true;
        }
        if (!present || owner.serverLevel() != level) {
            clear(level, ClearReason.OWNER_INVALID);
            return true;
        }
        if (!stillOwnsStandPower(owner)) {
            clear(level, ClearReason.STAND_LOSS);
            return true;
        }
        return false;
    }

    // The owner's side of a running tick, the climb's and the catch-up's:
    // the stamina his movement costs, his afterimages and the run on liquids.
    static void ownerTick(ServerPlayer owner, int phase) {
        StandPower power = StandPower.get(owner);
        Vec3 transit = PlayerFlightTransit.displacement(owner);
        if (power != null
                && !(transit == null ? owner.getDeltaMovement() : transit).equals(Vec3.ZERO)) {
            power.consumeStamina(owner.getSpeed() * 5.0F);
        }
        showOwnerSpeed(owner, power, phase);
        if (phase >= BUFF_PHASE) {
            for (ServerPlayer player : owner.getServer().getPlayerList().getPlayers()) {
                if (player != owner && TimeLagService.sharesActiveAcceleration(player)
                        && !player.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP).shouldFreeze(player)) {
                    showOwnerSpeed(player, StandPower.get(player), phase);
                }
            }
        }
    }

    // 1.16 onLivingUpdate: a time stopper who spends
    // 2 * max / multiplier ticks in stopped time during the acceleration
    // gets their own time stop resumed, as a time-resume press would.
    static void shortenTimeStops(
            ServerLevel level,
            TimeAccelerationState state,
            TimeStopState timeStop) {
        if (timeStop.getInstances().isEmpty()) {
            return;
        }
        int multiplier = state.multiplier();
        if (multiplier == 1) {
            return;
        }
        for (Entity entity : level.getAllEntities()) {
            // Only entities that actually tick, as with 1.16's update event.
            if (!(entity instanceof LivingEntity living)
                    || !timeStop.isTimeStopped(living)
                    || timeStop.shouldFreeze(living)
                    || !level.isPositionEntityTicking(
                            living.blockPosition())) {
                continue;
            }
            StandPower power = StandPower.get(living);
            if (power == null
                    || !power.hasPower()
                    || !hasUnlockedTimeStop(power)) {
                continue;
            }
            // maxTicks is the user's non-creative maximum, like 1.16's
            // getMaxTimeStopTicks.
            int ticks = state.countTimeStopTick(living);
            int maxTicks = TimeStopLearning.getMaxTrainingPoints(power)
                    + TimeStopLearning.MIN_TIME_STOP_TICKS;
            long limit = 2L * maxTicks / multiplier;
            if (ticks >= limit) {
                timeStop.requestManualResume(living.getId());
                state.resetTimeStopTicks(living);
            }
        }
    }

    private static boolean hasUnlockedTimeStop(StandPower power) {
        for (Ability ability :
                power.getMoveset().abilities.values()) {
            if (ability instanceof TimeStopAbility
                    && ability.isAbilityUnlocked(power)) {
                return true;
            }
        }
        return false;
    }

    // Rule G3 (RS-T3 rows T3-22 to T3-24): while the acceleration runs the
    // day time is its own. A rewind (Return to Zero, Bites the Dust, Mandom)
    // that set it back since the acceleration last set it is undone, at the
    // head of the next server tick (reassertDayTime) or here; vanilla's
    // daylight step and a forward change (a night slept through) go along.
    private static long ownedDayTime(
            ServerLevel level, TimeAccelerationState state) {
        long observed = level.getDayTime();
        if (!state.ownsDayTime() || observed >= state.dayTime()) {
            return observed;
        }
        return state.dayTime()
                + (level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)
                        ? 1L
                        : 0L);
    }

    private static void setDayTime(
            ServerLevel level, TimeAccelerationState state, long dayTime) {
        level.setDayTime(dayTime);
        state.ownDayTime(dayTime);
        broadcastDayTime(level);
    }

    // The catch-up's date is every dimension's: each level reads the
    // Overworld's day time, so every player gets it each tick.
    static void setCatchUpDayTime(
            MinecraftServer server, TimeAccelerationState state, long dayTime) {
        ServerLevel overworld = server.overworld();
        overworld.setDayTime(dayTime);
        state.ownDayTime(dayTime);
        broadcastDayTimeEverywhere(server);
    }

    /** The day time sent to every player in every level, as a reset or a catch-up changes it. */
    public static void broadcastDayTimeEverywhere(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            broadcastDayTime(level);
        }
    }

    /** Server tick head: what set the day time back between two ticks is undone, if the date still is the owner's. */
    public static void reassertDayTime(MinecraftServer server) {
        ServerLevel level = server.overworld();
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (state.hasSession() && endWithoutOwner(server, level, state)) {
            return;
        }
        if (state.active()
                && state.ownsDayTime()
                && level.getDayTime() < state.dayTime()) {
            level.setDayTime(state.dayTime());
            if (state.isCatchUp()) {
                broadcastDayTimeEverywhere(server);
            }
            else {
                broadcastDayTime(level);
            }
        }
    }

    static void tickAcceleratedWeather(ServerLevel level, TimeAccelerationState state, int phase) {
        if (state.acceleratesWeather()) {
            accelerateWeather(level, state.multiplierAtPhase(phase) - 1);
        }
    }

    // Mode B: the weather runs m times faster, as ServerLevel's
    // advanceWeatherCycle would on m - 1 more ticks: its countdowns (while
    // the weather cycle runs; a time stop turns it off), then the rain and
    // thunder levels, sent as vanilla sends them.
    private static void accelerateWeather(ServerLevel level, int extraTicks) {
        if (extraTicks <= 0 || !level.dimensionType().hasSkyLight()) {
            return;
        }
        boolean wasRaining = level.isRaining();
        ServerLevelData data =
                level.getServer().getWorldData().overworldData();
        if (level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)) {
            int clear = data.getClearWeatherTime();
            int thunder = data.getThunderTime();
            int rain = data.getRainTime();
            boolean thundering = data.isThundering();
            boolean raining = data.isRaining();
            RandomSource random = level.getRandom();
            for (int tick = 0; tick < extraTicks; tick++) {
                if (clear > 0) {
                    clear--;
                    thunder = thundering ? 0 : 1;
                    rain = raining ? 0 : 1;
                    thundering = false;
                    raining = false;
                    continue;
                }
                if (thunder > 0) {
                    if (--thunder == 0) {
                        thundering = !thundering;
                    }
                }
                else {
                    thunder = thundering
                            ? ServerLevel.THUNDER_DURATION.sample(random)
                            : THUNDER_DELAY.sample(random);
                }
                if (rain > 0) {
                    if (--rain == 0) {
                        raining = !raining;
                    }
                }
                else {
                    rain = raining
                            ? ServerLevel.RAIN_DURATION.sample(random)
                            : ServerLevel.RAIN_DELAY.sample(random);
                }
            }
            data.setThunderTime(thunder);
            data.setRainTime(rain);
            data.setClearWeatherTime(clear);
            data.setThundering(thundering);
            data.setRaining(raining);
        }
        float step = 0.01F * extraTicks;
        float rainLevel = level.getRainLevel(1.0F);
        // getThunderLevel is the thunder's own level times the rain's
        if (rainLevel > 0.0F) {
            float thunderLevel = level.getThunderLevel(1.0F) / rainLevel;
            float nextThunder = Mth.clamp(thunderLevel
                    + (data.isThundering() ? step : -step), 0.0F, 1.0F);
            if (nextThunder != thunderLevel) {
                level.setThunderLevel(nextThunder);
                sendWeather(level, ClientboundGameEventPacket
                        .THUNDER_LEVEL_CHANGE, nextThunder);
            }
        }
        float nextRain = Mth.clamp(rainLevel
                + (data.isRaining() ? step : -step), 0.0F, 1.0F);
        if (nextRain != rainLevel) {
            level.setRainLevel(nextRain);
            sendWeather(level, ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,
                    nextRain);
        }
        if (wasRaining != level.isRaining()) {
            sendWeather(level, wasRaining
                    ? ClientboundGameEventPacket.STOP_RAINING
                    : ClientboundGameEventPacket.START_RAINING, 0.0F);
            sendWeather(level, ClientboundGameEventPacket.RAIN_LEVEL_CHANGE,
                    level.getRainLevel(1.0F));
            float rainNow = level.getRainLevel(1.0F);
            sendWeather(level, ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,
                    rainNow > 0.0F ? level.getThunderLevel(1.0F) / rainNow
                            : 0.0F);
        }
    }

    private static void sendWeather(
            ServerLevel level,
            ClientboundGameEventPacket.Type type,
            float value) {
        level.getServer().getPlayerList().broadcastAll(
                new ClientboundGameEventPacket(type, value),
                level.dimension());
    }

    // 1.16 shipped with a required time mod that resent the day time every
    // tick; without it clients would see the sky jump once a second.
    private static void broadcastDayTime(ServerLevel level) {
        ClientboundSetTimePacket packet =
                new ClientboundSetTimePacket(
                        level.getGameTime(),
                        level.getDayTime(),
                        level.getGameRules().getBoolean(
                                GameRules.RULE_DAYLIGHT));
        for (ServerPlayer player : level.players()) {
            player.connection.send(packet);
        }
    }

    public static boolean isActiveOwner(
            LivingEntity candidate) {
        if (candidate == null) {
            return false;
        }
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(
                        candidate.level());
        return state.covers(candidate.level())
                && state.isOwner(candidate.getUUID());
    }

    public static boolean isSessionOwner(LivingEntity candidate) {
        if (candidate == null) {
            return false;
        }
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(candidate.level());
        return state.covers(candidate.level())
                && state.ownsSession(candidate.getUUID());
    }

    /** The active climb field of this player, excluding catch-up and paused sessions. */
    public static boolean hasActiveFlightClimb(ServerPlayer player) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(player.level());
        return state.flowField != null && state.isMergedClimb() && isActiveOwner(player) && stillOwnsStandPower(player);
    }

    /** The session's phase where its time runs, 0 elsewhere. */
    public static int phase(Level level) {
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        return state.covers(level) ? state.phase() : 0;
    }

    // How far every other living being falls behind; also the 1.16
    // time-stop cut. 1.16 TimeUtil.getCalculatedPhase for phases 0-25, then
    // 8, 10, 12, 16, 20 for phases 26-30, and 20 again in phase 31.
    public static int calculatedMultiplier(int phase) {
        return TimeLagRates.lagMultiplier(phase);
    }

    public static void clearIfOwner(
            LivingEntity owner, ClearReason reason) {
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return;
        }
        ServerLevel level = server.overworld();
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (!state.ownsSession(owner.getUUID())) {
            return;
        }
        if (state.isCatchUp()) {
            CatchUpService.onOwnerEnd(server, reason);
            return;
        }
        if (reason == ClearReason.MANUAL && owner instanceof ServerPlayer player) {
            AccelerationHistory.record(player, "clear", state);
        }
        clear(level, reason);
    }

    /**
     * Gold Experience Requiem's Disabler returned another user's acceleration to zero (Disabler table MH1): a climb,
     * running or paused, ends as its owner's own clear would end it, its lag with it; a catch-up stops as a manual stop
     * does, so its universe stays incomplete and its owner's next acceleration takes it up again. True when one ended.
     */
    public static boolean nullify(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(overworld);
        if (!state.hasSession()) {
            return false;
        }
        if (state.isCatchUp()) {
            CatchUpService.onOwnerEnd(server, ClearReason.NULLIFIED);
        }
        else {
            clear(overworld, ClearReason.NULLIFIED);
        }
        return true;
    }

    /** A death during the climb: the dead of a reset that may follow. */
    public static void recordDeath(ServerPlayer player) {
        MadeInHeavenAddon.accelerationState(player.serverLevel())
                .recordDeath(player.getUUID());
    }

    public static void clear(
            ServerLevel level, ClearReason reason) {
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (!state.hasSession()) {
            return;
        }
        MinecraftServer server = level.getServer();
        FlightChunkSkip.INSTANCE.interruptOwner(level, state.ownerUuid());
        stopLoopSounds(server);
        ClimbTimeFlow.remove(server, state);
        state.clear();
        TimeLagService.endAll(server);
        syncAll(server, state);
    }

    public static void syncTo(ServerPlayer player) {
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(
                        player.getServer().overworld());
        PacketDistributor.sendToPlayer(
                player,
                TimeAccelerationStatePayload.from(state));
    }

    private static boolean canStart(ServerPlayer owner) {
        StandPower power = StandPower.get(owner);
        StandEntity stand =
                power != null
                        ? power.getSummonedStandEntity()
                        : null;
        return stillOwnsStandPower(owner)
                && stand != null
                && !stand.isArmsOnlyMode()
                && stand.isAlive();
    }

    static boolean stillOwnsStandPower(
            ServerPlayer owner) {
        StandPower power = StandPower.get(owner);
        return power != null
                && power.getPowerType()
                        == MadeInHeavenAddon
                                .MADE_IN_HEAVEN.get();
    }

    // What is left of 1.16 boostOnAcceleration, with the phase from before
    // this tick's advance: the owner keeps his normal pace (the others fall
    // behind him instead), so the +40% per phase and the higher step are
    // gone. The afterimages stay as the sign of his speed, and so does the
    // 1.16 run across water and lava (the manga's last fight is at sea,
    // where Pucci keeps up with the others in the water). Unlike 1.16 it
    // keeps working while the Stand is retracted,
    // because the acceleration itself now outlives a retraction.
    static void showOwnerSpeed(
            LivingEntity owner,
            StandPower power,
            int phase) {
        boolean movingFast = owner.isSprinting()
                || (owner.isSwimming()
                        && owner.isInWater());
        if (!movingFast || phase < BUFF_PHASE) {
            return;
        }
        AfterimageEntity.addAfterimages(owner, 3, 75);
        StandEntity stand = power != null
                ? power.getSummonedStandEntity()
                : null;
        if (stand != null) {
            AfterimageEntity.addAfterimages(stand, 3, 75);
        }
        liquidSurfaceTick(owner);
    }

    private static void liquidSurfaceTick(
            LivingEntity owner) {
        if ((!owner.isInWater() && !owner.isInLava())
                || !owner.isSprinting()
                || owner.isShiftKeyDown()) {
            return;
        }
        StandPower power = StandPower.get(owner);
        if (power == null
                || power.getStamina() <= 0.0F
                || !power.consumeStamina(2.0F, true)) {
            return;
        }
        Vec3 motion = owner.getDeltaMovement();
        owner.setDeltaMovement(
                motion.x,
                Math.max(motion.y, 0.0D),
                motion.z);
        owner.resetFallDistance();
        owner.setOnGround(true);
        owner.hasImpulse = true;
        if (owner.isInLava() && !owner.fireImmune()) {
            owner.hurt(owner.damageSources().lava(), 1.0F);
        }
    }

    static void playLoopSounds(
            ServerLevel level,
            ServerPlayer owner) {
        StandPower power = StandPower.get(owner);
        StandEntity stand = power != null
                ? power.getSummonedStandEntity()
                : null;
        if (stand != null) {
            playAtStart(level, stand, MadeInHeavenAddon.MIH_TIME_ACCELERATION, SoundSource.PLAYERS);
        }
        playAtStart(level, owner, MadeInHeavenAddon.MIH_TIME_ACCELERATION_USER, SoundSource.VOICE);
    }

    // Keep the position event (including Sound Sense) and the original audience at the instant of the press.
    private static void playAtStart(ServerLevel level, LivingEntity speaker, Holder<SoundEvent> sound, SoundSource source) {
        Vec3 at = speaker.position();
        var event = EventHooks.onPlaySoundAtPosition(level, at.x, at.y, at.z, sound, source, 1.0F, 1.0F);
        if (event.isCanceled() || event.getSound() == null) {
            return;
        }
        float volume = event.getNewVolume();
        level.getServer().getPlayerList().broadcast(null, at.x, at.y, at.z, event.getSound().value().getRange(volume),
                level.dimension(), new ClientboundSoundEntityPacket(event.getSound(), event.getSource(), speaker,
                        volume, event.getNewPitch(), level.getRandom().nextLong()));
    }

    private static void stopLoopSounds(
            MinecraftServer server) {
        ClientboundStopSoundPacket standStop =
                new ClientboundStopSoundPacket(
                        MadeInHeavenAddon.id(
                                "mih_time_acceleration"),
                        SoundSource.PLAYERS);
        ClientboundStopSoundPacket userStop =
                new ClientboundStopSoundPacket(
                        MadeInHeavenAddon.id(
                                "mih_time_acceleration_user"),
                        SoundSource.VOICE);
        server.getPlayerList().broadcastAll(standStop);
        server.getPlayerList().broadcastAll(userStop);
    }

    static void syncAll(
            MinecraftServer server,
            TimeAccelerationState state) {
        TimeAccelerationStatePayload payload =
                TimeAccelerationStatePayload.from(state);
        // This snapshot belongs to one server-wide session. Encode one packet for all recipients.
        server.getPlayerList().broadcastAll(new ClientboundCustomPayloadPacket(payload));
    }

    public enum ClearReason {
        MANUAL,
        OWNER_DEATH,
        OWNER_LOGOUT,
        DIMENSION_CHANGE,
        STAND_LOSS,
        OWNER_INVALID,
        SERVER_STOP,
        UNIVERSE_RESET,
        /** Another user's Stand nullification (Gold Experience Requiem's Disabler). */
        NULLIFIED
    }
}
