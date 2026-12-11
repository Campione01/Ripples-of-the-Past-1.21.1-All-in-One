package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.EventHandler;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.zombie.ZombieData;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.timestop.TimeStopState;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.addons.mandom.ability.TimeRewindAbility;
import rotp.addons.mandom.network.RewindEffectPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Module-local, transient rewind history and all-or-restore commit path.
 */
public final class MandomRewindService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SAMPLE_INTERVAL_TICKS = 20;
    private static final int MAX_SAMPLES =
            (int) (MandomRollbackGate.REWIND_TICKS
                    * EntityTimeRates.MAX_RATE)
                    / SAMPLE_INTERVAL_TICKS + 64;
    private static final double OWN_TIME_EPSILON = 1.0E-6D;
    private static final ResourceLocation REWIND_SOURCE =
            MandomAddon.id("time_rewind");
    // A block is put back without the reactions a player's change has: taking away what stood on it would break that
    // into an item, which the rewind also returns to whoever placed it. The neighbours are told once all blocks are back.
    private static final int BLOCK_UPDATE_FLAGS =
            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
                    | Block.UPDATE_SUPPRESS_DROPS;
    private static final int NEIGHBOUR_SHAPE_FLAGS =
            Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS;
    private static volatile boolean restoringBlocks;
    private static final Map<MinecraftServer, ServerHistory> HISTORIES =
            new WeakHashMap<>();
    private static final ThreadLocal<Integer> APPLY_DEPTH =
            ThreadLocal.withInitial(() -> 0);

    private MandomRewindService() {}

    public static void registerWorldEffects() {
        WorldEffects.register(MandomAddon.MOD_ID, MandomRewindService::worldEffects);
    }

    private static List<WorldEffects.Effect> worldEffects(ServerLevel level) {
        LevelHistory history = journal(level);
        if (history == null) {
            return List.of();
        }
        long now = level.getGameTime();
        long targetTick = now - worldRewindTicks(worldTimeRate(level));
        WorldSnapshot worldTarget = history.worldAtOrBefore(targetTick);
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
        LevelHistory history = journal(level);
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

    private static LivingEntity availableWindowOwner(ServerLevel level, UUID uuid, RewindWindow window) {
        return window.id() != null
                && level.getEntity(uuid) instanceof LivingEntity owner
                && owner.isAlive() && MandomAddon.isMandomUser(owner)
                && !StandPower.get(owner).isAbilityOnCooldown(REWIND_SOURCE.getPath())
                        ? owner : null;
    }

    private static boolean cancelWindow(ServerLevel level, LevelHistory journal, LivingEntity owner,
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

    public record BlockPreimage(
            long tick,
            BlockPos position,
            CompoundTag state,
            CompoundTag blockEntity,
            boolean restorable) {
        private BlockPreimage copy() {
            return new BlockPreimage(
                    tick,
                    position.immutable(),
                    state.copy(),
                    blockEntity != null ? blockEntity.copy() : null,
                    restorable);
        }
    }

    public static void tick(MinecraftServer server) {
        ServerHistory serverHistory = history(server);
        if (serverHistory == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            LevelHistory levelHistory;
            if (now % SAMPLE_INTERVAL_TICKS == 0L) {
                // Only a level with a Mandom user keeps a history and a block journal, both opened at a base sample.
                if (!hasMandomUser(level)) {
                    serverHistory.close(level);
                    continue;
                }
                levelHistory = serverHistory.open(level);
            }
            else {
                levelHistory = serverHistory.levels.get(level.dimension());
                if (levelHistory == null) {
                    continue;
                }
            }
            float worldRate = worldTimeRate(level);
            levelHistory.prune(now, worldRate);
            if (now % SAMPLE_INTERVAL_TICKS == 0L) {
                levelHistory.capture(level, now, true, null);
            }
            else if (worldRate > 1.0F
                    && now - levelHistory.lastCapture
                            >= denseInterval(worldRate)) {
                // The world goes back only 6 / m seconds, so it needs samples finer than the 20-tick grid.
                List<LivingEntity> users = mandomUsers(level);
                if (!users.isEmpty()) {
                    levelHistory.capture(level, now, false, users);
                }
            }
        }
    }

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

    private static int denseInterval(float worldRate) {
        return Math.max(1,
                (int) (SAMPLE_INTERVAL_TICKS / worldRate));
    }

    private static List<LivingEntity> mandomUsers(ServerLevel level) {
        List<LivingEntity> users = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living
                    && living.isAlive()
                    && MandomAddon.isMandomUser(living)) {
                users.add(living);
            }
        }
        return users;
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

    public static void entityLeft(Entity entity, Level level) {
        if (!(level instanceof ServerLevel serverLevel)
                || !isTracked(entity)) {
            return;
        }
        RemovalReason reason = entity.getRemovalReason();
        if (reason == null) {
            return;
        }
        LevelHistory history = journal(serverLevel);
        if (history == null) {
            return;
        }
        history.windows.remove(entity.getUUID());
        if (reason.shouldDestroy()) {
            history.markDestroyed(
                    entity.getUUID(), serverLevel.getGameTime());
        }
        else {
            history.forget(entity.getUUID());
        }
    }

    public static BlockPreimage captureBlockPreimage(
            Level level, BlockPos position) {
        if (!(level instanceof ServerLevel serverLevel)
                || journal(serverLevel) == null
                || isApplying()) {
            return null;
        }
        BlockState state = serverLevel.getBlockState(position);
        CompoundTag blockEntityTag = null;
        boolean restorable = true;
        BlockEntity blockEntity =
                serverLevel.getBlockEntity(position);
        if (blockEntity != null) {
            try {
                blockEntityTag =
                        blockEntity.saveWithFullMetadata(
                                serverLevel.registryAccess());
            }
            catch (RuntimeException exception) {
                restorable = false;
            }
        }
        return new BlockPreimage(
                serverLevel.getGameTime(),
                position.immutable(),
                NbtUtils.writeBlockState(state),
                blockEntityTag,
                restorable);
    }

    public static void recordBlockMutation(
            Level level, BlockPreimage preimage) {
        if (preimage == null || isApplying()) {
            return;
        }
        LevelHistory history = journal(level);
        if (history != null) {
            history.recordBlock(preimage.copy());
        }
    }

    public static void recordBlockInteraction(
            ServerLevel level, BlockPos position) {
        recordBlockMutation(
                level, captureBlockPreimage(level, position));
    }

    /** The level's open history while a Mandom user is in it, else null. */
    private static LevelHistory journal(Level level) {
        return ((MandomJournalHolder) level).rotpMandom$journal()
                        instanceof LevelHistory history
                        && !history.closed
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
        LevelHistory history = journal(level);
        return history != null ? history.blockCount() : -1;
    }

    public static boolean isApplying() {
        return APPLY_DEPTH.get() > 0;
    }

    public static Result rewind(
            ServerLevel level,
            LivingEntity user,
            LivingEntity performer) {
        if (user.level() != level) {
            return Result.WRONG_DIMENSION;
        }

        LevelHistory history = journal(level);
        if (history == null) {
            return Result.HISTORY_NOT_READY;
        }
        long now = level.getGameTime();
        // MIH-FRAME: during an acceleration the world goes back 6 / m seconds and its day time stays with it (G3).
        float worldRate = worldTimeRate(level);
        long targetTick = now - worldRewindTicks(worldRate);
        WorldSnapshot worldTarget =
                history.worldAtOrBefore(targetTick);
        EntitySnapshot userTarget =
                history.rewindTarget(user, now, worldTarget);
        if (userTarget == null) {
            return Result.HISTORY_NOT_READY;
        }

        Vec3 origin = user.position();
        double rangeSquared =
                (double) MandomRollbackGate.RANGE_BLOCKS
                        * MandomRollbackGate.RANGE_BLOCKS;
        AABB region = rewindRegion(origin);
        UUID protectedPerformer =
                performer != null ? performer.getUUID() : null;
        StageResult staged = stage(
                level,
                history,
                targetTick,
                now,
                origin,
                rangeSquared,
                protectedPerformer,
                user.getUUID(),
                userTarget,
                ContinuingStops.of(level, targetTick, region));
        if (staged.failure != null) {
            return staged.failure;
        }

        RewindPlan plan = staged.plan;
        boolean committed = commit(level, plan, worldRate <= 1.0F);
        if (!committed) {
            return Result.COMMIT_FAILED;
        }

        history.consume(plan);
        history.windows.remove(user.getUUID());
        repinMoved(level, plan);
        postRewindApplied(level, user, targetTick, region, plan.excludedEntities());
        playSuccessSafely(level, user, origin);
        return Result.SUCCESS;
    }

    /** The region the rewind posts with its event: the box around its sphere of RANGE_BLOCKS. */
    public static AABB rewindRegion(Vec3 origin) {
        double size = 2.0D * MandomRollbackGate.RANGE_BLOCKS;
        return AABB.ofSize(origin, size, size, size);
    }

    // A2-REPIN: an entity the rewind put into or moved inside stopped time stays where it was put.
    private static void repinMoved(
            ServerLevel level, RewindPlan plan) {
        if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            return;
        }
        for (EntityMutation mutation : plan.entities()) {
            if (mutation.operation() == EntityOperation.REMOVE) {
                continue;
            }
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

    private static StageResult stage(
            ServerLevel level,
            LevelHistory history,
            long targetTick,
            long now,
            Vec3 origin,
            double rangeSquared,
            UUID protectedPerformer,
            UUID userId,
            EntitySnapshot userTarget,
            ContinuingStops continuingStops) {
        LinkedHashMap<BlockPos, BlockPreimage> blocks =
                new LinkedHashMap<>();
        for (BlockPreimage preimage :
                history.blockRecords(targetTick, now)) {
            if (preimage.position().distToCenterSqr(
                            origin.x, origin.y, origin.z)
                    <= rangeSquared) {
                blocks.putIfAbsent(
                        preimage.position(), preimage);
            }
        }
        // Block preimages undo changes after the exact world cutoff, between entity samples as well.
        blocks.keySet().removeIf(position -> TimeImmunities.exemptFromRewind(level, position, targetTick));

        for (BlockPreimage preimage : blocks.values()) {
            if (!preimage.restorable()) {
                return StageResult.failure(Result.UNSAFE_HISTORY);
            }
            if (!level.isLoaded(preimage.position())) {
                return StageResult.failure(Result.UNLOADED_TARGET);
            }
            BlockState state = decodeState(level, preimage.state());
            if (!validateBlockEntity(
                    level,
                    preimage.position(),
                    state,
                    preimage.blockEntity())) {
                return StageResult.failure(Result.UNSAFE_HISTORY);
            }
        }

        var registries = level.registryAccess();
        List<EntityMutation> entityMutations = new ArrayList<>();
        Set<UUID> stagedEntities = new HashSet<>();
        Set<UUID> excludedEntities = new HashSet<>();
        for (Entity entity :
                snapshotEntities(level.getAllEntities())) {
            if (!isTracked(entity)
                    || entity.position().distanceToSqr(origin)
                            > rangeSquared) {
                continue;
            }
            EntityTimeline timeline =
                    history.entities.get(entity.getUUID());
            EntitySnapshot target = entity.getUUID().equals(userId)
                    ? userTarget
                    : timeline != null
                            ? timeline.atOrBefore(targetTick)
                            : null;
            if ((entity instanceof ItemEntity drop && MandomStandProof.keepsStack(drop.getItem()))
                    || (target != null && target.keepsDrop(registries))) {
                excludedEntities.add(entity.getUUID());
                continue;
            }
            // Restores can select different samples. A deletion has no snapshot and uses the world cutoff.
            if (TimeImmunities.exemptFromRewind(entity, target != null ? target.tick() : targetTick)) {
                excludedEntities.add(entity.getUUID());
                continue;
            }
            if (continuingStops.holds(entity, target == null)) {
                continue;
            }
            if (target == null) {
                if (!(entity instanceof Player)
                        && !entity.getUUID().equals(
                                protectedPerformer)) {
                    if (entity instanceof LivingEntity living && MandomStandProof.hasProtectedContents(living)) {
                        excludedEntities.add(entity.getUUID());
                        continue;
                    }
                    entityMutations.add(
                            EntityMutation.remove(entity));
                    stagedEntities.add(entity.getUUID());
                }
                continue;
            }
            ResourceLocation liveType =
                    BuiltInRegistries.ENTITY_TYPE
                            .getKey(entity.getType());
            if (liveType == null
                    || !liveType.toString()
                            .equals(target.typeId())) {
                return StageResult.failure(Result.UNSAFE_HISTORY);
            }
            if (!isLoadedTarget(level, target)) {
                return StageResult.failure(Result.UNLOADED_TARGET);
            }
            entityMutations.add(
                    EntityMutation.restore(entity, target));
            stagedEntities.add(entity.getUUID());
        }

        for (EntityTimeline timeline :
                history.entities.values()) {
            EntitySnapshot target =
                    timeline.atOrBefore(targetTick);
            if (target == null
                    || !timeline.destroyedAfter(targetTick)
                    || target.position().distanceToSqr(origin)
                            > rangeSquared
                    || level.getEntity(timeline.uuid) != null
                    || stagedEntities.contains(timeline.uuid)
                    || target.kind() == EntityKind.PLAYER) {
                continue;
            }
            if (target.keepsDrop(registries)
                    || TimeImmunities.exemptFromRewind(level, timeline.uuid, target.tick())) {
                excludedEntities.add(timeline.uuid);
                continue;
            }
            if (!isLoadedTarget(level, target)) {
                return StageResult.failure(Result.UNLOADED_TARGET);
            }
            if (!canRecreate(target)) {
                return StageResult.failure(Result.UNSAFE_HISTORY);
            }
            entityMutations.add(EntityMutation.recreate(target));
            stagedEntities.add(timeline.uuid);
        }

        entityMutations.sort(Comparator.comparing(
                mutation -> mutation.uuid().toString()));
        return StageResult.success(new RewindPlan(
                targetTick,
                history.worldAtOrBefore(targetTick),
                List.copyOf(blocks.values()),
                List.copyOf(entityMutations),
                Set.copyOf(excludedEntities)));
    }

    private static boolean commit(
            ServerLevel level,
            RewindPlan plan,
            boolean restoreDayTime) {
        List<BlockInverse> blockInverses = new ArrayList<>();
        List<EntityInverse> entityInverses = new ArrayList<>();
        List<UUID> created = new ArrayList<>();
        long inverseDayTime = level.getDayTime();

        enterApply();
        try {
            for (BlockPreimage target : plan.blocks()) {
                blockInverses.add(new BlockInverse(
                        target.position(),
                        captureBlockState(level, target.position())));
            }
            for (EntityMutation mutation :
                    plan.entities()) {
                if (mutation.live() != null) {
                    entityInverses.add(new EntityInverse(
                            mutation.uuid(),
                            EntitySnapshot.capture(
                                    mutation.live(), level.getGameTime())));
                }
            }

            List<BlockChange> changed = new ArrayList<>();
            restoringBlocks = true;
            try {
                for (BlockPreimage target : plan.blocks()) {
                    applyBlockState(
                            level,
                            target.position(),
                            target.state(),
                            target.blockEntity(),
                            changed);
                }
                tellNeighbours(level, changed);
            }
            finally {
                restoringBlocks = false;
            }
            for (EntityMutation mutation : plan.entities()) {
                switch (mutation.operation()) {
                    case RESTORE -> applyEntitySnapshot(
                            level, mutation.live(), mutation.target());
                    case REMOVE -> mutation.live().remove(
                            RemovalReason.DISCARDED);
                    case RECREATE -> {
                        EntitySnapshot target = mutation.target();
                        CompoundTag tag = target.tag().copy();
                        if (target.kind() == EntityKind.LIVING) {
                            MandomStandProof.mergeSlots(tag, new CompoundTag(), level.registryAccess());
                        }
                        Entity recreated = recreate(level, target, tag);
                        created.add(recreated.getUUID());
                    }
                }
            }
            restoreRelationships(level, plan.entities());
            if (restoreDayTime) {
                level.setDayTime(plan.world().dayTime());
            }
            syncPlayersAndEntities(level, plan.entities());
            return true;
        }
        catch (RuntimeException exception) {
            LOGGER.error(
                    "Mandom rewind commit failed; applying inverse journal",
                    exception);
            if (!rollback(
                    level,
                    inverseDayTime,
                    blockInverses,
                    entityInverses,
                    created)) {
                LOGGER.error(
                        "Mandom rewind inverse journal was not fully restored");
            }
            return false;
        }
        finally {
            exitApply();
        }
    }

    private static boolean rollback(
            ServerLevel level,
            long dayTime,
            List<BlockInverse> blocks,
            List<EntityInverse> entities,
            List<UUID> created) {
        boolean complete = true;
        List<EntityMutation> relationshipInverses =
                new ArrayList<>();
        for (UUID uuid : created) {
            Entity entity = level.getEntity(uuid);
            if (entity != null) {
                try {
                    entity.remove(RemovalReason.DISCARDED);
                }
                catch (RuntimeException exception) {
                    complete = false;
                    LOGGER.error(
                            "Could not remove recreated entity {} "
                                    + "while rolling back Mandom rewind",
                            uuid,
                            exception);
                }
            }
        }
        for (EntityInverse inverse : entities) {
            Entity entity = level.getEntity(inverse.uuid());
            try {
                if (entity != null) {
                    applyFullSnapshot(
                            level, entity, inverse.snapshot());
                    relationshipInverses.add(
                            EntityMutation.restore(
                                    entity, inverse.snapshot()));
                }
                else if (inverse.snapshot().kind()
                        != EntityKind.PLAYER) {
                    Entity recreated =
                            recreate(level, inverse.snapshot(), inverse.snapshot().tag().copy());
                    relationshipInverses.add(
                            EntityMutation.restore(
                                    recreated, inverse.snapshot()));
                }
            }
            catch (RuntimeException exception) {
                complete = false;
                LOGGER.error(
                        "Could not restore entity {} while rolling back "
                                + "Mandom rewind",
                        inverse.uuid(),
                        exception);
            }
        }
        try {
            restoreRelationships(level, relationshipInverses);
            syncPlayersAndEntities(level, relationshipInverses);
        }
        catch (RuntimeException exception) {
            complete = false;
            LOGGER.error(
                    "Could not restore entity relationships while "
                            + "rolling back Mandom rewind",
                    exception);
        }
        List<BlockChange> changed = new ArrayList<>();
        restoringBlocks = true;
        try {
            for (int index = blocks.size() - 1;
                    index >= 0;
                    index--) {
                BlockInverse inverse = blocks.get(index);
                try {
                    applyBlockState(
                            level,
                            inverse.position(),
                            inverse.snapshot().state(),
                            inverse.snapshot().blockEntity(),
                            changed);
                }
                catch (RuntimeException exception) {
                    complete = false;
                    LOGGER.error(
                            "Could not restore block {} while rolling back "
                                    + "Mandom rewind",
                            inverse.position(),
                            exception);
                }
            }
            try {
                tellNeighbours(level, changed);
            }
            catch (RuntimeException exception) {
                complete = false;
                LOGGER.error(
                        "Could not update the neighbours of restored blocks "
                                + "while rolling back Mandom rewind",
                        exception);
            }
        }
        finally {
            restoringBlocks = false;
        }
        try {
            level.setDayTime(dayTime);
        }
        catch (RuntimeException exception) {
            complete = false;
            LOGGER.error(
                    "Could not restore day time while rolling back "
                            + "Mandom rewind",
                    exception);
        }
        return complete;
    }

    /** A block the rewind changed, with the state it replaced. */
    private record BlockChange(BlockPos position, BlockState replaced) {}

    /**
     * After the blocks are back: what the surroundings of a changed block hear after any block change, in the world as
     * the rewind leaves it. A block that cannot stay beside a restored one goes without dropping itself.
     */
    private static void tellNeighbours(
            ServerLevel level, List<BlockChange> changed) {
        for (BlockChange change : changed) {
            BlockPos position = change.position();
            BlockState state = level.getBlockState(position);
            level.blockUpdated(position, change.replaced().getBlock());
            if (state.hasAnalogOutputSignal()) {
                level.updateNeighbourForOutputSignal(
                        position, state.getBlock());
            }
            change.replaced().updateIndirectNeighbourShapes(
                    level, position, NEIGHBOUR_SHAPE_FLAGS);
            state.updateNeighbourShapes(
                    level, position, NEIGHBOUR_SHAPE_FLAGS);
            state.updateIndirectNeighbourShapes(
                    level, position, NEIGHBOUR_SHAPE_FLAGS);
        }
    }

    /**
     * Whether an entity that is about to join is what a block lets fall when the rewind takes it away. Such a thing
     * must not exist: the rewind returns it to where it was six seconds ago.
     */
    public static boolean isDropOfRestoredBlock(Entity entity) {
        return restoringBlocks
                && (entity instanceof ItemEntity
                        || entity instanceof ExperienceOrb);
    }

    private static void applyBlockState(
            ServerLevel level,
            BlockPos position,
            CompoundTag stateTag,
            CompoundTag blockEntityTag,
            List<BlockChange> changed) {
        BlockState target = decodeState(level, stateTag);
        BlockState current = level.getBlockState(position);
        if (!current.equals(target)) {
            // What the block holds now was put there after the point: it must not drop when the block goes.
            Clearable.tryClear(level.getBlockEntity(position));
            if (!level.setBlock(
                    position, target, BLOCK_UPDATE_FLAGS)) {
                throw new IllegalStateException(
                        "Could not restore block " + position);
            }
            changed.add(new BlockChange(position, current));
        }
        if (blockEntityTag != null) {
            BlockEntity currentBlockEntity =
                    level.getBlockEntity(position);
            BlockEntity decoded = BlockEntity.loadStatic(
                    position,
                    target,
                    blockEntityTag.copy(),
                    level.registryAccess());
            if (currentBlockEntity == null
                    || decoded == null
                    || decoded.getType()
                            != currentBlockEntity.getType()) {
                throw new IllegalStateException(
                        "Could not restore block entity " + position);
            }
            currentBlockEntity.loadWithComponents(
                    blockEntityTag.copy(),
                    level.registryAccess());
            currentBlockEntity.setChanged();
        }
        level.sendBlockUpdated(
                position,
                current,
                target,
                Block.UPDATE_CLIENTS);
    }

    private static void applyEntitySnapshot(
            ServerLevel level,
            Entity entity,
            EntitySnapshot snapshot) {
        Set<Holder<MobEffect>> oldEffects =
                effectTypes(entity);
        CompoundTag merged =
                entity.saveWithoutId(new CompoundTag());
        switch (snapshot.kind()) {
            case LIVING, PLAYER -> {
                CompoundTag historical = snapshot.tag().copy();
                MandomStandProof.mergeSlots(historical, merged, entity.registryAccess());
                copyKeys(historical, merged,
                        "Pos", "Rotation", "FallDistance",
                        "Fire", "Air", "Tags",
                        "Health", "HurtTime", "HurtByTimestamp",
                        "DeathTime", "AbsorptionAmount",
                        "active_effects", "ArmorItems", "HandItems",
                        "ArmorDropChances", "HandDropChances");
                if (snapshot.kind() == EntityKind.PLAYER) {
                    copyKeys(historical, merged,
                            "Inventory", "SelectedItemSlot",
                            "EnderItems", "XpP", "XpLevel",
                            "XpTotal", "foodLevel",
                            "foodTickTimer",
                            "foodSaturationLevel",
                            "foodExhaustionLevel");
                }
                copyAttachments(entity, historical, merged);
            }
            case PROJECTILE -> copyKeys(snapshot.tag(), merged,
                    "Pos", "Motion", "Rotation", "Fire",
                    "Air", "Tags", "NoGravity");
            case ITEM -> copyKeys(snapshot.tag(), merged,
                    "Pos", "Tags", "Item");
        }
        merged.putUUID("UUID", entity.getUUID());
        loadPreservingRuntimeLinks(entity, merged);
        entity.noPhysics = snapshot.noPhysics();
        restorePlayerPower(entity, snapshot);
        restorePlayerMenu(entity, snapshot, true);
        restoreSnapshotEffects(entity, snapshot.tag());
        syncRemovedEffects(level, entity, oldEffects);
        syncEntity(level, entity);
        if (entity instanceof LivingEntity) {
            syncAttachedData(level, entity);
        }
    }

    private static void applyFullSnapshot(
            ServerLevel level,
            Entity entity,
            EntitySnapshot snapshot) {
        Set<Holder<MobEffect>> oldEffects =
                effectTypes(entity);
        CompoundTag tag = snapshot.tag().copy();
        tag.remove("id");
        tag.remove("Passengers");
        tag.putUUID("UUID", entity.getUUID());
        if (entity instanceof LivingEntity) {
            // The load reads every attachment the snapshot names; what the entity got since has to go first.
            removeAttachmentsNotIn(
                    entity,
                    entity.serializeAttachments(entity.registryAccess()),
                    tag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));
        }
        loadPreservingRuntimeLinks(entity, tag);
        entity.noPhysics = snapshot.noPhysics();
        restorePlayerPower(entity, snapshot);
        restorePlayerMenu(entity, snapshot, false);
        restoreSnapshotEffects(entity, snapshot.tag());
        syncRemovedEffects(level, entity, oldEffects);
        syncEntity(level, entity);
        if (entity instanceof LivingEntity) {
            syncAttachedData(level, entity);
        }
    }

    /**
     * The saved data mods attach to a living entity is part of what it was at the sample: a power's state, an inventory
     * of its own. It goes back with the entity, or it would stay six seconds ahead of the items and health beside it.
     * What the entity does right now stays its own: the actions it performs (the rewind is one), the keys it holds,
     * its client's settings.
     */
    private static void copyAttachments(
            Entity entity, CompoundTag sample, CompoundTag merged) {
        CompoundTag now = merged.getCompound(
                AttachmentHolder.ATTACHMENTS_NBT_KEY);
        CompoundTag then = sample.getCompound(
                AttachmentHolder.ATTACHMENTS_NBT_KEY).copy();
        for (var present : List.of(
                ModDataAttachmentTypes.LIVING_ACTION,
                ModDataAttachmentTypes.LIVING_STAND_POWER_ACTION,
                ModDataAttachmentTypes.ENTITY_ABILITY_INPUT,
                ModDataAttachmentTypes.SYNCHED_MOVEMENT_INPUT,
                ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS)) {
            ResourceLocation key = NeoForgeRegistries.ATTACHMENT_TYPES
                    .getKey(present.get());
            if (key != null) {
                copyKeys(now, then, key.toString());
            }
        }
        removeAttachmentsNotIn(entity, now, then);
        if (then.isEmpty()) {
            merged.remove(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        }
        else {
            merged.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, then);
        }
    }

    // Reading attachments only adds and replaces.
    private static void removeAttachmentsNotIn(
            Entity entity, CompoundTag now, CompoundTag kept) {
        if (now == null) {
            return;
        }
        for (String key : List.copyOf(now.getAllKeys())) {
            if (kept.contains(key)) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(key);
            var type = id != null
                    ? NeoForgeRegistries.ATTACHMENT_TYPES.get(id)
                    : null;
            if (type != null) {
                entity.removeData(type);
            }
        }
    }

    /**
     * A client keeps copies of attached data. The core sends them when a player starts tracking an entity and when a
     * player's own are due again; after a rewind changed them, both are due. A player's Stand may be another one now,
     * which the server's count of taken Stands has to know.
     */
    private static void syncAttachedData(
            ServerLevel level, Entity entity) {
        if (entity instanceof ServerPlayer player
                && !(player instanceof FakePlayer)) {
            if (player.connection != null) {
                EventHandler.syncAttachedData(player);
            }
            StandPower power = StandPower.get(player);
            StandUtil.trackTakenStand(
                    player,
                    power != null && power.hasPower()
                            ? power.getPowerType()
                            : null);
        }
        for (ServerPlayer watcher : level.getChunkSource()
                .chunkMap.getPlayersWatching(entity)) {
            EventHooks.onStartEntityTracking(entity, watcher);
        }
    }

    private static void restoreSnapshotEffects(
            Entity entity, CompoundTag snapshot) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        Map<Holder<MobEffect>, MobEffectInstance> effects = new LinkedHashMap<>();
        var tags = snapshot.getList("active_effects", Tag.TAG_COMPOUND);
        for (int index = 0; index < tags.size(); index++) {
            MobEffectInstance effect = MobEffectInstance.load(tags.getCompound(index));
            if (effect != null) {
                effects.put(effect.getEffect(), effect);
            }
        }
        // Current-only effects can veto historical additions, so remove them before restoring the snapshot.
        for (MobEffectInstance current : new ArrayList<>(living.getActiveEffects())) {
            if (!effects.containsKey(current.getEffect())
                    && !isKeptPassiveEffect(living, current)) {
                living.removeEffect(current.getEffect());
                if (living.hasEffect(current.getEffect())) {
                    throw new IllegalStateException("Could not remove effect while rewinding " + entity.getUUID());
                }
            }
        }
        for (MobEffectInstance effect : effects.values()) {
            MobEffectInstance current = living.getEffect(effect.getEffect());
            Tag expected = effect.save();
            if (current != null && sameEffectState(expected, current.save())) {
                continue;
            }
            if (current != null && isKeptPassiveEffect(living, current)) {
                // The donor respects cancelled removal and then uses the normal effect merge.
                MobEffectInstance merged = MobEffectInstance.load((CompoundTag) current.save());
                if (merged == null) {
                    throw new IllegalStateException("Could not copy kept effect while rewinding " + entity.getUUID());
                }
                merged.update(effect);
                expected = merged.save();
                living.addEffect(effect);
            }
            else if (current != null) {
                // Replacement checks applicability without first deleting the original or its modifiers.
                replaceSnapshotEffect(living, current, effect);
            }
            else {
                living.addEffect(effect);
            }
            MobEffectInstance restored = living.getEffect(effect.getEffect());
            if (restored == null || !sameEffectState(expected, restored.save())) {
                throw new IllegalStateException("Could not restore effect while rewinding " + entity.getUUID());
            }
        }
        // Effect callbacks can change health caps and absorption before the snapshot values are applied.
        if (snapshot.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            living.setHealth(snapshot.getFloat("Health"));
        }
        if (snapshot.contains("AbsorptionAmount", Tag.TAG_ANY_NUMERIC)) {
            living.setAbsorptionAmount(snapshot.getFloat("AbsorptionAmount"));
        }
    }

    private static final String EFFECT_CURES_KEY = "neoforge:cures";

    // NeoForge saves an effect's cures from an identity hash set, so a copy can list the same cures in another order.
    static boolean sameEffectState(Tag first, Tag second) {
        return first == null ? second == null
                : second != null && effectStateKey(first).equals(effectStateKey(second));
    }

    private static Tag effectStateKey(Tag tag) {
        if (!(tag instanceof CompoundTag compound)) {
            return tag;
        }
        CompoundTag key = compound.copy();
        if (key.get(EFFECT_CURES_KEY) instanceof ListTag cures
                && cures.getElementType() == Tag.TAG_STRING) {
            List<String> names = new ArrayList<>();
            for (int index = 0; index < cures.size(); index++) {
                names.add(cures.getString(index));
            }
            names.sort(null);
            ListTag sorted = new ListTag();
            for (String name : names) {
                sorted.add(StringTag.valueOf(name));
            }
            key.put(EFFECT_CURES_KEY, sorted);
        }
        if (key.contains("hidden_effect", Tag.TAG_COMPOUND)) {
            key.put("hidden_effect", effectStateKey(key.getCompound("hidden_effect")));
        }
        return key;
    }

    private static void replaceSnapshotEffect(
            LivingEntity entity,
            MobEffectInstance current,
            MobEffectInstance replacement) {
        Tag expected = replacement.save();
        entity.forceAddEffect(replacement, null);
        MobEffectInstance restored = entity.getEffect(replacement.getEffect());
        if (restored != null && sameEffectState(expected, restored.save())) {
            // forceAddEffect checks applicability and updates modifiers but omits normal merge notifications.
            NeoForge.EVENT_BUS.post(new MobEffectEvent.Added(entity, current, replacement, null));
            replacement.onEffectStarted(entity);
        }
    }

    private static boolean isKeptPassiveEffect(
            LivingEntity entity, MobEffectInstance effect) {
        return VampirismData.isKeptPassiveEffect(entity, effect)
                || ZombieData.isKeptPassiveEffect(entity, effect);
    }

    private static void loadPreservingRuntimeLinks(
            Entity entity, CompoundTag tag) {
        StandPower previous = entity instanceof LivingEntity living
                ? StandPower.get(living) : null;
        var summoned = previous != null ? previous.getSummonedStand() : null;
        var type = previous != null ? previous.getPowerType() : null;
        LivingComponentAction action = entity instanceof LivingEntity living
                ? LivingComponentAction.getExistingComponent(living) : null;
        // Loading merges effect instances without running their attribute callbacks.
        CompoundTag loadTag = tag.copy();
        if (entity instanceof LivingEntity) {
            loadTag.remove("active_effects");
        }
        if (action != null) {
            ResourceLocation actionKey = NeoForgeRegistries.ATTACHMENT_TYPES
                    .getKey(ModDataAttachmentTypes.LIVING_ACTION.get());
            if (actionKey != null
                    && loadTag.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND)) {
                // Empty action NBT must not construct a replacement tick listener.
                loadTag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                        .remove(actionKey.toString());
            }
        }
        try {
            entity.load(loadTag);
        }
        finally {
            // The live manifestation is not part of the serialized attachment.
            if (summoned != null && type != null
                    && entity instanceof LivingEntity living) {
                StandPower restored = StandPower.get(living);
                if (restored != null && restored.getPowerType() == type) {
                    restored.setSummonedStand(summoned);
                }
            }
        }
    }

    private static Entity recreate(
            ServerLevel level, EntitySnapshot snapshot, CompoundTag tag) {
        tag.remove("Passengers");
        Entity entity = net.minecraft.world.entity.EntityType
                .loadEntityRecursive(tag, level, current -> current);
        if (entity == null || !level.addFreshEntity(entity)) {
            throw new IllegalStateException(
                    "Could not recreate entity " + snapshot.uuid());
        }
        entity.noPhysics = snapshot.noPhysics();
        restorePlayerPower(entity, snapshot);
        return entity;
    }

    private static void restoreRelationships(
            ServerLevel level,
            List<EntityMutation> mutations) {
        for (EntityMutation mutation : mutations) {
            EntitySnapshot snapshot = mutation.target();
            if (snapshot == null) {
                continue;
            }
            Entity entity = level.getEntity(snapshot.uuid());
            if (entity == null) {
                continue;
            }
            entity.stopRiding();
            if (snapshot.vehicle() != null) {
                Entity vehicle = level.getEntity(snapshot.vehicle());
                if (vehicle != null) {
                    entity.startRiding(vehicle, true);
                }
            }
            if (entity instanceof Mob mob) {
                Entity target = snapshot.mobTarget() != null
                        ? level.getEntity(snapshot.mobTarget())
                        : null;
                mob.setTarget(target instanceof LivingEntity living
                        ? living
                        : null);
            }
            if (entity instanceof Projectile projectile) {
                projectile.setOwner(snapshot.projectileOwner() != null
                        ? level.getEntity(snapshot.projectileOwner())
                        : null);
            }
        }
    }

    private static void syncPlayersAndEntities(
            ServerLevel level,
            List<EntityMutation> mutations) {
        for (EntityMutation mutation : mutations) {
            Entity entity = level.getEntity(mutation.uuid());
            if (entity != null) {
                syncEntity(level, entity);
            }
        }
    }

    private static void syncEntity(
            ServerLevel level, Entity entity) {
        level.getChunkSource().broadcastAndSend(
                entity, new ClientboundTeleportEntityPacket(entity));
        if (entity instanceof LivingEntity living) {
            for (var effect :
                    living.getActiveEffectsMap().values()) {
                level.getChunkSource().broadcastAndSend(
                        entity,
                        new ClientboundUpdateMobEffectPacket(
                                entity.getId(), effect, true));
            }
            List<Pair<EquipmentSlot, ItemStack>> equipment =
                    new ArrayList<>();
            for (EquipmentSlot slot : EnumSet.of(
                    EquipmentSlot.MAINHAND,
                    EquipmentSlot.OFFHAND,
                    EquipmentSlot.FEET,
                    EquipmentSlot.LEGS,
                    EquipmentSlot.CHEST,
                    EquipmentSlot.HEAD)) {
                equipment.add(Pair.of(
                        slot, living.getItemBySlot(slot).copy()));
            }
            level.getChunkSource().broadcastAndSend(
                    entity,
                    new ClientboundSetEquipmentPacket(
                            entity.getId(), equipment));
        }
        if (entity instanceof ServerPlayer player) {
            player.connection.teleport(
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    player.getYRot(),
                    player.getXRot());
            player.inventoryMenu.broadcastFullState();
            player.containerMenu.broadcastFullState();
            player.connection.send(
                    new ClientboundSetCarriedItemPacket(
                            player.getInventory().selected));
            player.connection.send(
                    new ClientboundSetHealthPacket(
                            player.getHealth(),
                            player.getFoodData().getFoodLevel(),
                            player.getFoodData().getSaturationLevel()));
            player.connection.send(
                    new ClientboundSetExperiencePacket(
                            player.experienceProgress,
                            player.totalExperience,
                            player.experienceLevel));
            player.resetSentInfo();
            PlayerPower power = PlayerPower.get(player);
            if (power != null) {
                power.syncToPlayer(player);
            }
        }
    }

    private static Set<Holder<MobEffect>> effectTypes(
            Entity entity) {
        return entity instanceof LivingEntity living
                ? Set.copyOf(
                        living.getActiveEffectsMap().keySet())
                : Set.of();
    }

    private static void syncRemovedEffects(
            ServerLevel level,
            Entity entity,
            Set<Holder<MobEffect>> oldEffects) {
        for (Holder<MobEffect> effect : oldEffects) {
            level.getChunkSource().broadcastAndSend(
                    entity,
                    new ClientboundRemoveMobEffectPacket(
                            entity.getId(), effect));
        }
    }

    private static void restorePlayerPower(
            Entity entity, EntitySnapshot snapshot) {
        if (!(entity instanceof LivingEntity living)
                || snapshot.playerPower() == null) {
            return;
        }
        PlayerPower power = PlayerPower.get(living);
        if (power == null) {
            return;
        }
        CompoundTag current =
                power.serializeNBT(entity.registryAccess());
        String currentType = current.getString("PowerType");
        String targetType =
                snapshot.playerPower().getString("PowerType");
        if (!targetType.isBlank()
                && targetType.equals(currentType)) {
            power.deserializeNBT(
                    entity.registryAccess(),
                    snapshot.playerPower().copy());
        }
    }

    private static void restorePlayerMenu(
            Entity entity, EntitySnapshot snapshot, boolean preserveStandProof) {
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        int slots = Math.min(
                snapshot.craftingGrid().size(), 4);
        for (int index = 0; index < slots; index++) {
            int menuSlot = index + 1;
            if (menuSlot < player.inventoryMenu.slots.size()) {
                var slot = player.inventoryMenu.getSlot(menuSlot);
                ItemStack historical = snapshot.craftingGrid().get(index);
                if (!preserveStandProof || !MandomStandProof.keepsStack(slot.getItem())) {
                    slot.set(restoredMenuStack(historical, preserveStandProof));
                }
            }
        }
        if (!preserveStandProof || !MandomStandProof.keepsStack(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(restoredMenuStack(snapshot.carried(), preserveStandProof));
        }
    }

    private static ItemStack restoredMenuStack(ItemStack historical, boolean preserveStandProof) {
        return preserveStandProof && MandomStandProof.keepsStack(historical)
                ? ItemStack.EMPTY : historical.copy();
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

    private static BlockStateSnapshot captureBlockState(
            ServerLevel level, BlockPos position) {
        BlockState state = level.getBlockState(position);
        BlockEntity blockEntity = level.getBlockEntity(position);
        CompoundTag blockEntityTag = blockEntity != null
                ? blockEntity.saveWithFullMetadata(
                        level.registryAccess())
                : null;
        return new BlockStateSnapshot(
                NbtUtils.writeBlockState(state),
                blockEntityTag);
    }

    private static BlockState decodeState(
            ServerLevel level, CompoundTag stateTag) {
        return NbtUtils.readBlockState(
                level.registryAccess()
                        .lookupOrThrow(
                                net.minecraft.core.registries
                                        .Registries.BLOCK),
                stateTag);
    }

    private static boolean validateBlockEntity(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            CompoundTag blockEntityTag) {
        if (blockEntityTag == null) {
            return true;
        }
        try {
            return BlockEntity.loadStatic(
                    position,
                    state,
                    blockEntityTag.copy(),
                    level.registryAccess()) != null;
        }
        catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean canRecreate(
            EntitySnapshot snapshot) {
        ResourceLocation typeId =
                ResourceLocation.tryParse(snapshot.typeId());
        return typeId != null
                && BuiltInRegistries.ENTITY_TYPE
                        .containsKey(typeId)
                && snapshot.tag().contains("id", Tag.TAG_STRING);
    }

    private static boolean isLoadedTarget(
            ServerLevel level, EntitySnapshot snapshot) {
        BlockPos position = snapshot.blockPosition();
        return level.isLoaded(position)
                && level.getWorldBorder()
                        .isWithinBounds(position);
    }

    private static List<Entity> snapshotEntities(
            Iterable<Entity> entities) {
        List<Entity> snapshot = new ArrayList<>();
        for (Entity entity : entities) {
            snapshot.add(entity);
        }
        return snapshot;
    }

    private static boolean isTracked(Entity entity) {
        return entity instanceof LivingEntity
                        && !(entity instanceof ArmorStand)
                || entity instanceof Projectile
                || entity instanceof ItemEntity;
    }

    private static void copyKeys(
            CompoundTag source,
            CompoundTag target,
            String... keys) {
        for (String key : keys) {
            Tag value = source.get(key);
            if (value != null) {
                target.put(key, value.copy());
            }
            else {
                target.remove(key);
            }
        }
    }

    private static void enterApply() {
        APPLY_DEPTH.set(APPLY_DEPTH.get() + 1);
    }

    private static void exitApply() {
        int depth = APPLY_DEPTH.get() - 1;
        if (depth <= 0) {
            APPLY_DEPTH.remove();
        }
        else {
            APPLY_DEPTH.set(depth);
        }
    }

    // isStopped turns true after the server's last tick and its ServerStoppingEvent, before its levels are saved and
    // closed; isRunning is already false while a requested stop finishes its tick, which keeps its history.
    private static ServerHistory history(
            MinecraftServer server) {
        synchronized (HISTORIES) {
            if (server.isStopped()) {
                HISTORIES.remove(server);
                return null;
            }
            return HISTORIES.computeIfAbsent(
                    server, ignored -> new ServerHistory());
        }
    }

    private enum EntityKind {
        LIVING,
        PLAYER,
        PROJECTILE,
        ITEM
    }

    private enum EntityOperation {
        RESTORE,
        REMOVE,
        RECREATE
    }

    private record WorldSnapshot(
            long tick, long dayTime, boolean base) {}

    // base: a sample of the 20-tick grid; otherwise one of the finer samples taken while the world accelerates.
    private record Sample(
            EntitySnapshot snapshot, boolean base, double ownTime) {}

    /**
     * The time stops a rewind to this point in this region leaves running (rule G1 ends the others): what they hold
     * stays as it is. Asks the core's TimeStopState.endsOnRewind, the rule it applies when the rewind's event is posted.
     */
    private record ContinuingStops(
            TimeStopState state,
            List<TimeStopState.Instance> instances) {
        private static final ContinuingStops NONE =
                new ContinuingStops(null, List.of());

        private static ContinuingStops of(
                ServerLevel level, long point, AABB region) {
            if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
                return NONE;
            }
            TimeStopState state = level.getData(
                    ModDataAttachmentTypes.TIME_STOP.get());
            List<TimeStopState.Instance> continuing =
                    new ArrayList<>();
            for (TimeStopState.Instance instance :
                    state.getInstances()) {
                if (instance.isActive()
                        && !state.endsOnRewind(instance, point, region)) {
                    continuing.add(instance);
                }
            }
            return continuing.isEmpty()
                    ? NONE
                    : new ContinuingStops(
                            state, List.copyOf(continuing));
        }

        // Frozen in a stop that goes on, or inside one with no sample of its own (unsampled because time stopped).
        private boolean holds(Entity entity, boolean unsampled) {
            if (instances.isEmpty()) {
                return false;
            }
            ChunkPos chunk = new ChunkPos(entity.blockPosition());
            for (TimeStopState.Instance instance : instances) {
                if (instance.covers(chunk)) {
                    return unsampled || state.shouldFreeze(entity);
                }
            }
            return false;
        }
    }

    private record BlockStateSnapshot(
            CompoundTag state, CompoundTag blockEntity) {}

    private record BlockInverse(
            BlockPos position, BlockStateSnapshot snapshot) {}

    private record EntityInverse(
            UUID uuid, EntitySnapshot snapshot) {}

    private record EntitySnapshot(
            UUID uuid,
            long tick,
            EntityKind kind,
            String typeId,
            CompoundTag tag,
            Vec3 position,
            boolean noPhysics,
            UUID mobTarget,
            UUID vehicle,
            UUID projectileOwner,
            CompoundTag playerPower,
            List<ItemStack> craftingGrid,
            ItemStack carried) {
        private static EntitySnapshot capture(
                Entity entity, long tick) {
            CompoundTag tag =
                    entity.saveWithoutId(new CompoundTag());
            ResourceLocation typeId =
                    BuiltInRegistries.ENTITY_TYPE
                            .getKey(entity.getType());
            if (typeId == null) {
                throw new IllegalStateException(
                        "Unregistered entity type "
                                + entity.getType());
            }
            tag.putString("id", typeId.toString());
            tag.remove("Passengers");

            EntityKind kind = entity instanceof Player
                    ? EntityKind.PLAYER
                    : entity instanceof LivingEntity
                            ? EntityKind.LIVING
                            : entity instanceof Projectile
                                    ? EntityKind.PROJECTILE
                                    : EntityKind.ITEM;
            UUID mobTarget =
                    entity instanceof Mob mob
                                    && mob.getTarget() != null
                            ? mob.getTarget().getUUID()
                            : null;
            UUID vehicle = entity.getVehicle() != null
                    ? entity.getVehicle().getUUID()
                    : null;
            UUID projectileOwner =
                    entity instanceof Projectile projectile
                                    && projectile.getOwner() != null
                            ? projectile.getOwner().getUUID()
                            : null;
            CompoundTag playerPower = null;
            if (entity instanceof LivingEntity living) {
                PlayerPower power = PlayerPower.get(living);
                if (power != null) {
                    playerPower =
                            power.serializeNBT(
                                    entity.registryAccess());
                }
            }
            List<ItemStack> craftingGrid =
                    new ArrayList<>();
            ItemStack carried = ItemStack.EMPTY;
            if (entity instanceof ServerPlayer player) {
                for (int index = 1; index <= 4; index++) {
                    craftingGrid.add(
                            index < player.inventoryMenu
                                            .slots.size()
                                    ? player.inventoryMenu
                                            .getSlot(index)
                                            .getItem()
                                            .copy()
                                    : ItemStack.EMPTY);
                }
                carried = player.containerMenu
                        .getCarried().copy();
            }
            return new EntitySnapshot(
                    entity.getUUID(),
                    tick,
                    kind,
                    typeId.toString(),
                    tag,
                    entity.position(),
                    entity.noPhysics,
                    mobTarget,
                    vehicle,
                    projectileOwner,
                    playerPower,
                    List.copyOf(craftingGrid),
                    carried);
        }

        private boolean keepsDrop(HolderLookup.Provider registries) {
            return kind == EntityKind.ITEM && MandomStandProof.keepsSavedStack(tag.getCompound("Item"), registries);
        }

        private BlockPos blockPosition() {
            return BlockPos.containing(position);
        }
    }

    private static final class EntityTimeline {
        private final UUID uuid;
        private final Deque<Sample> samples =
                new ArrayDeque<>();
        private long destroyedAt = Long.MIN_VALUE;
        // The entity's own clock, in its own ticks; only a Mandom user's runs at his own rate.
        private double ownClock;
        private long ownClockTick = Long.MIN_VALUE;
        private double ownRate = 1.0D;
        private boolean mandomUser;

        private EntityTimeline(UUID uuid) {
            this.uuid = uuid;
        }

        private void add(
                EntitySnapshot snapshot,
                boolean base,
                double rate,
                boolean user) {
            if (ownClockTick != Long.MIN_VALUE) {
                ownClock += (snapshot.tick() - ownClockTick) * ownRate;
            }
            ownClockTick = snapshot.tick();
            ownRate = rate;
            mandomUser = user;
            samples.addLast(new Sample(snapshot, base, ownClock));
            while (samples.size() > MAX_SAMPLES) {
                samples.removeFirst();
            }
            destroyedAt = Long.MIN_VALUE;
        }

        private double ownNow(long now, double rate) {
            if (ownClockTick == Long.MIN_VALUE) {
                return 0.0D;
            }
            return ownClock + (now - ownClockTick) * rate;
        }

        private EntitySnapshot atOrBefore(long tick) {
            EntitySnapshot selected = null;
            for (Sample sample : samples) {
                if (sample.snapshot().tick() <= tick) {
                    selected = sample.snapshot();
                }
                else {
                    break;
                }
            }
            return selected;
        }

        private EntitySnapshot atOrBeforeOwn(double ownTime) {
            EntitySnapshot selected = null;
            for (Sample sample : samples) {
                if (!sample.base()) {
                    continue;
                }
                if (sample.ownTime() <= ownTime + OWN_TIME_EPSILON) {
                    selected = sample.snapshot();
                }
                else {
                    break;
                }
            }
            return selected;
        }

        private boolean destroyedAfter(long tick) {
            return destroyedAt > tick;
        }

        private void prune(
                long now, long oldestBase, long oldestDense) {
            double oldestOwn = mandomUser
                    ? ownNow(now, ownRate)
                            - MandomRollbackGate.REWIND_TICKS
                            - SAMPLE_INTERVAL_TICKS
                    : Double.POSITIVE_INFINITY;
            samples.removeIf(sample -> sample.base()
                    ? sample.snapshot().tick() < oldestBase
                            && sample.ownTime() < oldestOwn
                    : sample.snapshot().tick() < oldestDense);
        }

        private void consumeThrough(long tick) {
            while (!samples.isEmpty()
                    && samples.peekFirst().snapshot().tick() <= tick) {
                samples.removeFirst();
            }
        }
    }

    private record RewindWindow(UUID id, long firstSnapshotTick) {}

    private static final class LevelHistory {
        private final ResourceKey<Level> dimension;
        private final Map<UUID, RewindWindow> windows = new HashMap<>();
        private final Map<UUID, EntityTimeline> entities =
                new HashMap<>();
        private final Deque<WorldSnapshot> worlds =
                new ArrayDeque<>();
        private final List<BlockPreimage> blocks =
                new ArrayList<>();
        private long lastCapture = Long.MIN_VALUE;
        private volatile boolean closed;

        private LevelHistory(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }

        private void capture(
                ServerLevel level,
                long tick,
                boolean base,
                List<LivingEntity> nearUsers) {
            if (!level.dimension().equals(dimension)) {
                throw new IllegalStateException(
                        "Mandom level history dimension drift");
            }
            worlds.addLast(new WorldSnapshot(
                    tick, level.getDayTime(), base));
            lastCapture = tick;

            TimeStopState timeStop = level.hasData(
                    ModDataAttachmentTypes.TIME_STOP.get())
                    ? level.getData(
                            ModDataAttachmentTypes.TIME_STOP.get())
                    : null;
            double rangeSquared =
                    (double) MandomRollbackGate.RANGE_BLOCKS
                            * MandomRollbackGate.RANGE_BLOCKS;
            Set<UUID> sampledUsers = base ? new HashSet<>() : Set.of();
            for (Entity entity :
                    snapshotEntities(level.getAllEntities())) {
                if (!isTracked(entity)) {
                    continue;
                }
                boolean user = entity instanceof LivingEntity living
                        && MandomAddon.isMandomUser(living);
                if (base && user && entity.isAlive()) {
                    UUID uuid = entity.getUUID();
                    sampledUsers.add(uuid);
                    windows.compute(uuid, (key, previous) -> previous != null && previous.id() != null
                            ? previous : new RewindWindow(UUID.randomUUID(),
                                    previous != null ? previous.firstSnapshotTick() : Long.MIN_VALUE));
                }
                if (timeStop != null && timeStop.isTimeStopped(entity)
                        || nearUsers != null && !isNear(entity, nearUsers, rangeSquared)) {
                    continue;
                }
                double rate = user
                        ? ownTimeRate((LivingEntity) entity)
                        : 1.0D;
                EntitySnapshot snapshot =
                        EntitySnapshot.capture(entity, tick);
                entities.computeIfAbsent(
                                entity.getUUID(),
                                EntityTimeline::new)
                        .add(snapshot, base, rate, user);
            }
            if (base) {
                windows.keySet().retainAll(sampledUsers);
            }
        }

        private static boolean isNear(
                Entity entity,
                List<LivingEntity> users,
                double rangeSquared) {
            for (LivingEntity user : users) {
                if (user.distanceToSqr(entity) <= rangeSquared) {
                    return true;
                }
            }
            return false;
        }

        private synchronized void recordBlock(
                BlockPreimage preimage) {
            if (!closed) {
                blocks.add(preimage);
            }
        }

        private synchronized int blockCount() {
            return blocks.size();
        }

        private synchronized void close() {
            closed = true;
            windows.clear();
            blocks.clear();
            worlds.clear();
            entities.clear();
        }

        private synchronized List<BlockPreimage> blockRecords(
                long targetTick, long now) {
            return blocks.stream()
                    .filter(preimage ->
                            preimage.tick() > targetTick
                                    && preimage.tick() <= now)
                    .sorted(Comparator.comparingLong(
                            BlockPreimage::tick))
                    .toList();
        }

        private void markDestroyed(UUID uuid, long tick) {
            EntityTimeline timeline = entities.get(uuid);
            if (timeline != null) {
                timeline.destroyedAt = tick;
            }
        }

        private void forget(UUID uuid) {
            entities.remove(uuid);
        }

        private WorldSnapshot worldAtOrBefore(long tick) {
            WorldSnapshot selected = null;
            for (WorldSnapshot snapshot : worlds) {
                if (snapshot.tick() <= tick) {
                    selected = snapshot;
                }
                else {
                    break;
                }
            }
            return selected;
        }

        private EntitySnapshot rewindTarget(LivingEntity user, long now, WorldSnapshot worldTarget) {
            EntityTimeline userTimeline = entities.get(user.getUUID());
            if (worldTarget == null || userTimeline == null) {
                return null;
            }
            // The user goes back 6 seconds of his own time.
            EntitySnapshot target = userTimeline.atOrBeforeOwn(
                    userTimeline.ownNow(now, ownTimeRate(user))
                            - MandomRollbackGate.REWIND_TICKS);
            RewindWindow window = windows.get(user.getUUID());
            long firstSnapshotTick = window != null ? window.firstSnapshotTick() : Long.MIN_VALUE;
            // In a shared journal, a cancelled owner must rebuild both parts of their window.
            return target != null && target.tick() >= firstSnapshotTick && worldTarget.tick() >= firstSnapshotTick
                    ? target : null;
        }

        private synchronized void prune(long now, float worldRate) {
            long oldest =
                    now - MandomRollbackGate.REWIND_TICKS
                            - SAMPLE_INTERVAL_TICKS;
            // Keeps a fine sample at or before the world's target 6 / m seconds back.
            long oldestDense = now - worldRewindTicks(worldRate)
                    - 2L * denseInterval(worldRate);
            blocks.removeIf(preimage ->
                    preimage.tick() < oldest);
            worlds.removeIf(world -> world.tick()
                    < (world.base() ? oldest : oldestDense));
            entities.values().forEach(
                    timeline -> timeline.prune(
                            now, oldest, oldestDense));
            entities.values().removeIf(
                    timeline -> timeline.samples.isEmpty());
        }

        private synchronized void consume(RewindPlan plan) {
            blocks.clear();
            while (!worlds.isEmpty()
                    && worlds.peekFirst().tick()
                            <= plan.targetTick()) {
                worlds.removeFirst();
            }
            for (EntityMutation mutation : plan.entities()) {
                EntityTimeline timeline =
                        entities.get(mutation.uuid());
                if (timeline != null) {
                    // The user went back further, to his own sample.
                    timeline.consumeThrough(mutation.target() != null
                            ? Math.min(mutation.target().tick(),
                                    plan.targetTick())
                            : plan.targetTick());
                }
            }
        }
    }

    private static final class ServerHistory {
        private final Map<ResourceKey<Level>, LevelHistory> levels =
                new HashMap<>();

        private LevelHistory open(ServerLevel level) {
            LevelHistory history = levels.get(level.dimension());
            if (history == null) {
                history = new LevelHistory(level.dimension());
                levels.put(level.dimension(), history);
            }
            MandomJournalHolder holder = (MandomJournalHolder) level;
            if (holder.rotpMandom$journal() != history) {
                holder.rotpMandom$setJournal(history);
            }
            return history;
        }

        private void close(ServerLevel level) {
            LevelHistory history = levels.remove(level.dimension());
            if (history != null) {
                history.close();
            }
            MandomJournalHolder holder = (MandomJournalHolder) level;
            if (holder.rotpMandom$journal() != null) {
                holder.rotpMandom$setJournal(null);
            }
        }

        private void closeAll() {
            levels.values().forEach(LevelHistory::close);
            levels.clear();
        }
    }

    private record EntityMutation(
            EntityOperation operation,
            UUID uuid,
            Entity live,
            EntitySnapshot target) {
        private static EntityMutation restore(
                Entity live, EntitySnapshot target) {
            return new EntityMutation(
                    EntityOperation.RESTORE,
                    live.getUUID(),
                    live,
                    target);
        }

        private static EntityMutation remove(Entity live) {
            return new EntityMutation(
                    EntityOperation.REMOVE,
                    live.getUUID(),
                    live,
                    null);
        }

        private static EntityMutation recreate(
                EntitySnapshot target) {
            return new EntityMutation(
                    EntityOperation.RECREATE,
                    target.uuid(),
                    null,
                    target);
        }
    }

    private record RewindPlan(
            long targetTick,
            WorldSnapshot world,
            List<BlockPreimage> blocks,
            List<EntityMutation> entities,
            Set<UUID> excludedEntities) {}

    private record StageResult(
            RewindPlan plan, Result failure) {
        private static StageResult success(RewindPlan plan) {
            return new StageResult(plan, null);
        }

        private static StageResult failure(Result failure) {
            return new StageResult(null, failure);
        }
    }
}
