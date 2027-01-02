package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.addons.mandom.ability.TimeRewindAbility;
import rotp.addons.mandom.network.RewindEffectPayload;
import rotp.addons.mandom.state.MandomLevelHistory.RewindWindow;
import rotp.addons.mandom.state.MandomLevelHistory.WorldSnapshot;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Mandom's rewind: which levels keep a history ({@link MandomLevelHistory}), what is reported to it, and the rewind itself,
 * which is settled ({@link MandomRewindStage}) before it is carried out ({@link MandomRewindCommit}).
 */
public final class MandomRewindService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int USER_SCAN_INTERVAL = 20;
    static final ResourceLocation REWIND_SOURCE =
            MandomAddon.id("time_rewind");
    private static final Map<MinecraftServer, ServerHistory> HISTORIES =
            new WeakHashMap<>();
    private static final ThreadLocal<Integer> APPLY_DEPTH =
            ThreadLocal.withInitial(() -> 0);

    private MandomRewindService() {}

    public static void registerWorldEffects() {
        WorldEffects.register(MandomAddon.MOD_ID, MandomRewindService::worldEffects);
    }

    private static List<WorldEffects.Effect> worldEffects(ServerLevel level) {
        MandomLevelHistory history = journal(level);
        if (history == null) {
            return List.of();
        }
        long now = level.getGameTime();
        long targetTick = now - worldRewindTicks(worldTimeRate(level));
        WorldSnapshot worldTarget = history.worldAt(targetTick);
        if (worldTarget == null) {
            return List.of();
        }
        List<WorldEffects.Effect> effects = new ArrayList<>();
        history.windows.forEach((uuid, window) -> {
            LivingEntity owner = availableWindowOwner(level, uuid, window);
            if (owner != null && history.rewindTarget(owner, now, worldTarget) != null) {
                effects.add(new WorldEffects.Effect(window.id().toString(), owner,
                        WorldEffects.Type.REWIND_ANCHOR, Component.translatable("action.rotp_mandom.time_rewind"),
                        null, null, by -> cancelWindow(level, history, owner, window), null));
            }
        });
        return effects;
    }

    public static void cancelWindows(StandNullificationEvent event) {
        ServerLevel level = event.getLevel();
        MandomLevelHistory history = journal(level);
        if (history == null) {
            return;
        }
        // Cancelling the last open window also closes and clears the journal.
        for (var entry : Map.copyOf(history.windows).entrySet()) {
            UUID uuid = entry.getKey();
            if (event.isCaster(uuid)) {
                continue;
            }
            RewindWindow window = entry.getValue();
            LivingEntity owner = availableWindowOwner(level, uuid, window);
            if (owner != null && event.isInRange(owner)) {
                cancelWindow(level, history, owner, window);
            }
        }
    }

    @Nullable
    private static LivingEntity availableWindowOwner(ServerLevel level, UUID uuid, RewindWindow window) {
        return window.id() != null
                && level.getEntity(uuid) instanceof LivingEntity owner
                && owner.isAlive() && MandomAddon.isMandomUser(owner)
                && !StandPower.get(owner).isAbilityOnCooldown(REWIND_SOURCE.getPath())
                        ? owner : null;
    }

    private static boolean cancelWindow(ServerLevel level, MandomLevelHistory journal, LivingEntity owner,
            RewindWindow window) {
        StandPower power = StandPower.get(owner);
        ServerHistory serverHistory = history(level.getServer());
        if (serverHistory == null || power == null
                || !(power.getAbility(REWIND_SOURCE.getPath()) instanceof TimeRewindAbility rewind)
                || !journal.windows.replace(owner.getUUID(), window, new RewindWindow(null, level.getGameTime() + 1L))) {
            return false;
        }
        // Other owners still need their samples. Close the native journal when the last window is dropped.
        if (journal.windows.values().stream().noneMatch(other -> other.id() != null)) {
            serverHistory.close(level);
        }
        rewind.setCooldownOnUse(power);
        return true;
    }

    public enum Result {
        SUCCESS(""),
        HISTORY_NOT_READY(
                "message.rotp_mandom.rewind.history_not_ready"),
        WRONG_DIMENSION(
                "message.rotp_mandom.rewind.wrong_dimension"),
        UNLOADED_TARGET(
                "message.rotp_mandom.rewind.unloaded_target"),
        UNSAFE_HISTORY(
                "message.rotp_mandom.rewind.unsafe_history"),
        COMMIT_FAILED(
                "message.rotp_mandom.rewind.commit_failed");

        private final String translationKey;

        Result(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    /** @param tick the one the coming change belongs to; {@code before} is what the block held at the end of the one before */
    public record BlockPreimage(long tick, BlockCopy before) {}

    // ---- the levels' histories

    public static void tick(MinecraftServer server) {
        ServerHistory serverHistory = history(server);
        if (serverHistory == null) {
            return;
        }
        // An entity changing its dimension leaves and joins within one call; one that did not join is gone.
        serverHistory.changingDimension.clear();
        serverHistory.closeMissing(server);
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            MandomLevelHistory current = serverHistory.levels.get(level.dimension());
            // Check players immediately. Only search the whole idle level for mob users once a second.
            if (current == null && now % USER_SCAN_INTERVAL != 0
                    && level.players().stream().noneMatch(player -> player.isAlive() && MandomAddon.isMandomUser(player))) {
                continue;
            }
            if ((current == null || now % USER_SCAN_INTERVAL == 0) && !hasMandomUser(level)) {
                serverHistory.close(level);
                continue;
            }
            MandomLevelHistory active = serverHistory.open(level);
            active.endTick(level, now);
        }
    }

    private static boolean hasMandomUser(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && MandomAddon.isMandomUser(player)) {
                return true;
            }
        }
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living
                    && living.isAlive()
                    && MandomAddon.isMandomUser(living)) {
                return true;
            }
        }
        return false;
    }

    public static void clear(MinecraftServer server) {
        ServerHistory removed;
        synchronized (HISTORIES) {
            removed = HISTORIES.remove(server);
        }
        if (removed != null) {
            removed.closeAll();
        }
    }

    /** The level's open history while a Mandom user is in it, else null. */
    @Nullable
    private static MandomLevelHistory journal(Level level) {
        return ((MandomJournalHolder) level).rotpMandom$journal()
                        instanceof MandomLevelHistory history
                        && !history.closed()
                ? history
                : null;
    }

    static boolean hasHistory(MinecraftServer server) {
        synchronized (HISTORIES) {
            return HISTORIES.containsKey(server);
        }
    }

    /** What tick does for a level with a Mandom user at a base sample; false when the server is stopped. */
    static boolean openJournal(ServerLevel level) {
        ServerHistory serverHistory = history(level.getServer());
        if (serverHistory == null) {
            return false;
        }
        serverHistory.open(level);
        return true;
    }

    static int blockRecordCount(Level level) {
        MandomLevelHistory history = journal(level);
        return history != null ? history.blocks.count() : -1;
    }

    // isStopped turns true after the server's last tick and its ServerStoppingEvent, before its levels are saved and
    // closed; isRunning is already false while a requested stop finishes its tick, which keeps its history.
    @Nullable
    private static ServerHistory history(MinecraftServer server) {
        synchronized (HISTORIES) {
            if (server.isStopped()) {
                HISTORIES.remove(server);
                return null;
            }
            return HISTORIES.computeIfAbsent(
                    server, ignored -> new ServerHistory());
        }
    }

    private static final class ServerHistory {
        private final Map<ResourceKey<Level>, MandomLevelHistory> levels =
                new HashMap<>();
        private final Set<UUID> changingDimension = new HashSet<>();

        private MandomLevelHistory open(ServerLevel level) {
            MandomJournalHolder holder = (MandomJournalHolder) level;
            MandomLevelHistory history = levels.get(level.dimension());
            if (history != null && holder.rotpMandom$journal() != history) {
                // the level was taken down and made again under its name
                history.close();
                history = null;
            }
            if (history == null) {
                history = new MandomLevelHistory(level.dimension());
                levels.put(level.dimension(), history);
                holder.rotpMandom$setJournal(history);
            }
            return history;
        }

        private void close(ServerLevel level) {
            MandomLevelHistory history = levels.remove(level.dimension());
            if (history != null) {
                history.close();
            }
            MandomJournalHolder holder = (MandomJournalHolder) level;
            if (holder.rotpMandom$journal() != null) {
                holder.rotpMandom$setJournal(null);
            }
        }

        /** Some mods take levels down while the server runs. */
        private void closeMissing(MinecraftServer server) {
            levels.entrySet().removeIf(entry -> {
                boolean missing = server.getLevel(entry.getKey()) == null;
                if (missing) {
                    entry.getValue().close();
                }
                return missing;
            });
        }

        private void closeAll() {
            levels.values().forEach(MandomLevelHistory::close);
            levels.clear();
        }
    }

    // ---- time

    /**
     * How many times faster the level's time runs (Made in Heaven's m while it accelerates), at least 1.
     */
    public static float worldTimeRate(Level level) {
        float rate = LevelTimeRates.rate(
                LevelTimeRates.Channel.TIME, level);
        return rate > 1.0F
                ? Math.min(rate, EntityTimeRates.MAX_RATE)
                : 1.0F;
    }

    /** The world's part of the rewind: 6 seconds of the level's own time, so 6 / m real seconds. */
    public static long worldRewindTicks(float worldRate) {
        return Math.max(1L, Math.round(
                MandomRollbackGate.REWIND_TICKS / (double) worldRate));
    }

    /** How fast the entity's own time runs (1/m for a being Made in Heaven holds back in its mode A). */
    public static double ownTimeRate(LivingEntity entity) {
        float rate = EntityTimeRates.rate(
                EntityTimeRates.Channel.BEING, entity);
        if (!(rate > 0.0F) || Float.isInfinite(rate)) {
            return 1.0D;
        }
        return Math.max(1.0D / EntityTimeRates.MAX_RATE,
                Math.min(rate, EntityTimeRates.MAX_RATE));
    }

    // ---- what is reported

    /** Whether something said now reaches a history: on the server thread, with a Mandom user there, and not by a rewind. */
    public static boolean recording(Level level) {
        return level instanceof ServerLevel server && server.getServer().isSameThread()
                && !isApplying() && journal(level) != null;
    }

    /** Something went from one holder to another: an entity, a block entity or a block's position each. */
    public static void link(Level level, Object from, Object to) {
        if (recording(level) && isSide(from) && isSide(to)) {
            MandomLevelHistory history = journal(level);
            history.link(from, to, history.stamp(level.getGameTime()));
        }
    }

    private static boolean isSide(Object holder) {
        return !(holder instanceof Entity entity) || MandomEntitySnapshot.isTracked(entity);
    }

    public static void blockEntityChanged(Level level, BlockPos pos) {
        if (recording(level)) journal(level).blockEntityChanged(pos);
    }

    public static void chunkLoaded(LevelChunk chunk, boolean loaded) {
        Level level = chunk.getLevel();
        if (recording(level)) journal(level).chunkLoaded(chunk, loaded);
    }

    public static void entityChanged(Entity entity) {
        if (recording(entity.level())) journal(entity.level()).entityChanged(entity.getUUID());
    }

    public static void turned(Entity from, Entity into) {
        if (recording(from.level())) {
            MandomLevelHistory history = journal(from.level());
            long tick = history.stamp(from.level().getGameTime());
            history.turns.turned(from.getUUID(), into.getUUID(), tick);
            // what keeps the one body from going back keeps the other: goods that left the reach, or that it came from elsewhere
            history.link(from, into, tick);
        }
    }

    public static void loadedFromDisk(Entity entity, Level level) {
        if (recording(level) && MandomEntitySnapshot.isTracked(entity)) {
            MandomLevelHistory history = journal(level);
            history.entityArrived(entity.getUUID(), history.stamp(level.getGameTime()));
        }
    }

    /**
     * An entity that comes through a portal joins as a new one, after it left its old level. It is not new: like one
     * loaded from disk, it is an endpoint from outside this level's history, which a rewind leaves where it is.
     */
    public static void joined(Entity entity, Level level) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        ServerHistory serverHistory = history(serverLevel.getServer());
        if (serverHistory != null && serverHistory.changingDimension.remove(entity.getUUID())) {
            loadedFromDisk(entity, level);
        }
        else if (recording(level)) {
            journal(level).entityJoined(entity.getUUID());
        }
    }

    public static void entityLeft(Entity entity, Level level) {
        if (!(level instanceof ServerLevel serverLevel)
                || isApplying() || !MandomEntitySnapshot.isTracked(entity)) {
            return;
        }
        // None for one that only goes out of view, into a chunk where entities do not tick.
        RemovalReason reason = entity.getRemovalReason();
        if (reason == RemovalReason.CHANGED_DIMENSION) {
            ServerHistory serverHistory = history(serverLevel.getServer());
            if (serverHistory != null) {
                serverHistory.changingDimension.add(entity.getUUID());
            }
        }
        MandomLevelHistory history = journal(serverLevel);
        if (history != null) {
            history.entityLeft(entity.getUUID(), reason != null && reason.shouldDestroy(),
                    history.stamp(serverLevel.getGameTime()));
        }
    }

    /** What a block that is about to change held; null if no history asks, or nobody can say. */
    @Nullable
    public static BlockPreimage captureBlockPreimage(Level level, BlockPos position) {
        MandomLevelHistory history = level instanceof ServerLevel && !isApplying() ? journal(level) : null;
        if (history == null) {
            return null;
        }
        long tick = history.stamp(level.getGameTime());
        BlockCopy before = history.blocks.before((ServerLevel) level, position, tick);
        return before != null ? new BlockPreimage(tick, before) : null;
    }

    /** The change that the preimage was taken for has happened. */
    public static void recordBlockMutation(Level level, @Nullable BlockPreimage preimage) {
        if (preimage == null || isApplying()) {
            return;
        }
        MandomLevelHistory history = journal(level);
        if (history != null) {
            history.blockChanged(preimage.before(), preimage.tick());
            if (preimage.before().state().hasBlockEntity() && recording(level)) {
                history.blockEntityReplaced(preimage.before(), preimage.tick());
            }
        }
    }

    /** The block may be about to change. */
    public static void recordBlockInteraction(ServerLevel level, BlockPos position) {
        recordBlockMutation(
                level, captureBlockPreimage(level, position));
    }

    public static boolean isApplying() {
        return APPLY_DEPTH.get() > 0;
    }

    /** From here to {@link #exitApply} nothing is recorded: a rewind says itself what it changed. */
    static void enterApply() {
        APPLY_DEPTH.set(APPLY_DEPTH.get() + 1);
    }

    static void exitApply() {
        int depth = APPLY_DEPTH.get() - 1;
        if (depth <= 0) {
            APPLY_DEPTH.remove();
        }
        else {
            APPLY_DEPTH.set(depth);
        }
    }

    // ---- the rewind

    private record Aim(MandomLevelHistory history, long now, long stamp, boolean dayTime, WorldSnapshot world,
            MandomEntitySnapshot target, Vec3 origin, AABB region) {
        MandomRewindStage.Staged stage(ServerLevel level, LivingEntity user, @Nullable LivingEntity performer) {
            return MandomRewindStage.stage(level, history, world, user, target, performer, origin, region);
        }
    }

    /** The action answers once, at the press for a refusal or at this tick's safe point. */
    public static void press(ServerLevel level, LivingEntity user, @Nullable LivingEntity performer,
            BiConsumer<LivingEntity, Result> answer) {
        Result result = prepare(level, user, performer, answer);
        if (result != Result.SUCCESS) answer.accept(user, result);
    }

    public static Result rewind(
            ServerLevel level,
            LivingEntity user,
            LivingEntity performer) {
        return prepare(level, user, performer, null);
    }

    private static Result prepare(ServerLevel level, LivingEntity user, @Nullable LivingEntity performer,
            @Nullable BiConsumer<LivingEntity, Result> answer) {
        if (user.level() != level) {
            return Result.WRONG_DIMENSION;
        }

        MandomLevelHistory history = journal(level);
        if (history == null) {
            return Result.HISTORY_NOT_READY;
        }
        long now = level.getGameTime();
        // MIH-FRAME: during an acceleration the world goes back 6 / m seconds and its day time stays with it (G3).
        float worldRate = worldTimeRate(level);
        long targetTick = now - worldRewindTicks(worldRate);
        WorldSnapshot worldTarget =
                history.worldAt(targetTick);
        MandomEntitySnapshot userTarget =
                history.rewindTarget(user, now, worldTarget);
        if (userTarget == null) {
            return Result.HISTORY_NOT_READY;
        }

        Vec3 origin = user.position();
        AABB region = rewindRegion(origin);
        Aim aim = new Aim(history, now, history.stamp(now), worldRate <= 1.0F, worldTarget, userTarget, origin, region);
        MandomRewindStage.Staged staged = aim.stage(level, user, performer);
        if (staged.plan() == null) {
            return staged.result();
        }
        if (answer == null) return land(level, user, performer, aim, staged.plan());
        UUID id = user.getUUID();
        UUID acting = performer != null ? performer.getUUID() : null;
        if (!WorldHistory.runAtSafePoint(level.getServer(), () -> {
            try {
                LivingEntity live = level.getEntity(id) instanceof LivingEntity here ? here : null;
                LivingEntity actor = acting != null && level.getEntity(acting) instanceof LivingEntity here ? here : null;
                Result result = finishPress(level, live, actor, aim);
                answer.accept(live != null ? live : user, result);
            }
            finally {
                history.answered(level);
            }
        })) {
            return Result.COMMIT_FAILED;
        }
        history.queued();
        RewindStartEvent.post(user, level, region, REWIND_SOURCE, origin);
        return Result.SUCCESS;
    }

    private static Result finishPress(ServerLevel level, @Nullable LivingEntity user, @Nullable LivingEntity performer,
            Aim aim) {
        if (user == null || user.level() != level) return Result.WRONG_DIMENSION;
        MandomLevelHistory history = journal(level);
        if (history != aim.history() || !user.isAlive() || !MandomAddon.isMandomUser(user)
                || history.rewindTarget(user, aim.now(), aim.world()) != aim.target()) {
            return Result.HISTORY_NOT_READY;
        }
        MandomRewindStage.Staged checked = aim.stage(level, user, performer);
        return checked.plan() == null ? checked.result() : land(level, user, performer, aim, checked.plan());
    }

    private static Result land(ServerLevel level, LivingEntity user, @Nullable LivingEntity performer, Aim aim,
            MandomRewindPlan plan) {
        MandomRewindCommit commit = new MandomRewindCommit(level, aim.history(), plan, user, performer);
        if (!commit.run(aim.dayTime(), aim.stamp())) return Result.COMMIT_FAILED;
        aim.history().windows.put(user.getUUID(), new RewindWindow(null, aim.stamp()));
        commit.finish();
        repinMoved(level, plan);
        postRewindApplied(level, user, aim.world().tick(), aim.region(), plan.excluded());
        playSuccessSafely(level, user, aim.origin());
        rotp.addons.mandom.presentation.MandomRewindTrail.sendTrace(level, user, aim.origin());
        return Result.SUCCESS;
    }

    /** The region the rewind posts with its event: the box around its sphere of RANGE_BLOCKS. */
    public static AABB rewindRegion(Vec3 origin) {
        double size = 2.0D * MandomRollbackGate.RANGE_BLOCKS;
        return AABB.ofSize(origin, size, size, size);
    }

    // A2-REPIN: an entity the rewind put into or moved inside stopped time stays where it was put.
    private static void repinMoved(
            ServerLevel level, MandomRewindPlan plan) {
        if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            return;
        }
        for (MandomRewindPlan.Mutation mutation : plan.entities()) {
            Entity entity = level.getEntity(mutation.uuid());
            if (entity == null) {
                continue;
            }
            try {
                TimeStopState.repinOrReleaseOnServer(entity);
            }
            catch (RuntimeException exception) {
                LOGGER.error(
                        "Mandom rewind committed, but re-pinning {} "
                                + "in stopped time failed",
                        mutation.uuid(),
                        exception);
            }
        }
    }

    // Rule G1: the core ends the time stops, and an erasing add-on its erases, begun after the point in the region.
    private static void postRewindApplied(
            ServerLevel level,
            LivingEntity user,
            long point,
            AABB region,
            Set<UUID> excludedEntities) {
        try {
            RewindAppliedEvent.post(
                    user, level, point, region, REWIND_SOURCE, excludedEntities);
        }
        catch (RuntimeException exception) {
            LOGGER.error(
                    "Mandom rewind committed, but its rewind event "
                            + "failed",
                    exception);
        }
    }

    private static void playSuccessSafely(
            ServerLevel level,
            LivingEntity user,
            Vec3 origin) {
        try {
            level.playSound(
                    null,
                    origin.x,
                    origin.y,
                    origin.z,
                    MandomAddon.REWIND_START.get(),
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F);
            level.playSound(
                    null,
                    origin.x,
                    origin.y,
                    origin.z,
                    MandomAddon.REWIND.get(),
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F);
        }
        catch (RuntimeException exception) {
            LOGGER.error(
                    "Mandom rewind committed, but its sounds failed",
                    exception);
        }
        try {
            ItemStack clock = user.getOffhandItem();
            if (clock.is(MandomAddon.RINGO_CLOCK.get())) {
                clock.hurtAndBreak(
                        1, user, EquipmentSlot.OFFHAND);
            }
        }
        catch (RuntimeException exception) {
            LOGGER.error(
                    "Mandom rewind committed, but clock damage failed",
                    exception);
        }
        try {
            int route = visualRoute(user);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    user,
                    new RewindEffectPayload(10, route));
        }
        catch (RuntimeException exception) {
            LOGGER.error(
                    "Mandom rewind committed, but its visual payload "
                            + "failed",
                    exception);
        }
    }

    private static int visualRoute(LivingEntity user) {
        StandPower power = StandPower.get(user);
        String skin = power != null
                ? power.getStandInstance()
                        .flatMap(instance ->
                                instance.getSelectedSkin())
                        .map(ResourceLocation::getPath)
                        .orElse("")
                : "";
        return switch (skin) {
            case "acid" -> RewindEffectPayload.ACID_ROUTE;
            case "gray" -> RewindEffectPayload.GRAY_ROUTE;
            case "purple" -> RewindEffectPayload.PURPLE_ROUTE;
            default -> RewindEffectPayload.DEFAULT_ROUTE;
        };
    }
}
