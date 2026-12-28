package rotp.addons.twoh.blackhole;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOvertimePricing;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.api.BlackHoleEvent;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLog;
import rotp.addons.twoh.overwrite.OverwriteTuning;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFields;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;

public final class BlackHoleRuntime {
    private static final String ABILITY = "black_hole";
    static final String PROTECTED_PLAYER_DROP = "rotp_twoh:black_hole_player_drop";
    private static final int TICKS_PER_SECOND = 20;
    private static final int COLLAPSE_TICKS = 4;
    private static final int DAMAGE_INTERVAL = 10;
    private static final int CONSUME_SOUND_INTERVAL = 5;
    private static final int COOLDOWN = 600;
    private static final int EFFECT_RANGE = 64;
    private static final long PROCESS_ID_BASE = 1L << Integer.SIZE;
    static final ResourceKey<DamageType> CORE = ResourceKey.create(Registries.DAMAGE_TYPE,
            TheWorldOverHeavenAddon.id(ABILITY));
    private static final ResourceKey<DamageType> BURST = ResourceKey.create(Registries.DAMAGE_TYPE,
            TheWorldOverHeavenAddon.id("black_hole_burst"));
    private static final Map<UUID, ActiveHole> ACTIVE = new LinkedHashMap<>();
    private static final Map<ServerLevel, FieldIndex> FIELDS = new IdentityHashMap<>();
    private static final Map<Entity, BlackHoleEntityForces.Flight> STEPS = new IdentityHashMap<>();
    private static final int FIELD_BUDGET = 128;
    private static final int NEAR_BUDGET = 64;
    private static final int DEBRIS_LIMIT = 64;
    private static final int DEBRIS_STEPS_PER_TICK = 128;
    private static MinecraftServer budgetServer;
    private static int budgetTick = Integer.MIN_VALUE;
    private static BlackHoleTerrain.Budget terrainBudget;
    private static int terrainRotation;
    private static int solves;
    private static int closeSolves;
    private static int debrisSteps;
    private static int outsideCandidates;
    private static int previousOutsideCandidates;

    private BlackHoleRuntime() {}

    public record Refusal(String code, long number) {
        private Refusal(String code) {
            this(code, 0);
        }
    }

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(BlackHoleRuntime::onLevelTick);
        bus.addListener(BlackHoleRuntime::onServerTick);
        bus.addListener(EventPriority.LOWEST, EntityTickEvent.Pre.class, BlackHoleRuntime::beforeEntityStep);
        bus.addListener(BlackHoleRuntime::afterEntityStep);
        bus.addListener(EventPriority.HIGHEST, ProjectileImpactEvent.class, BlackHoleRuntime::beforeProjectileImpact);
        bus.addListener(BlackHoleRuntime::onEntityLeave);
        bus.addListener(BlackHoleRuntime::onChunkUnload);
        bus.addListener(BlackHoleRuntime::onLogout);
        bus.addListener(BlackHoleRuntime::onDimensionChange);
        bus.addListener(BlackHoleRuntime::onServerStopping);
        bus.addListener(BlackHoleRuntime::onPlayerDrops);
        bus.addListener(BlackHoleRuntime::onPlayerToss);
        BlackHoleHistoryLifecycle.register(BlackHoleRuntime::activeHoles, BlackHoleRuntime::fizzle);
        HitAnswerExemptions.register(TheWorldOverHeavenAddon.id(ABILITY),
                (target, source) -> source.is(CORE) || source.is(BURST));
        TimeStopEntityMovementAuthorizers.register(TheWorldOverHeavenAddon.id(ABILITY), BlackHoleRuntime::movesInStop);
    }

    /** Only a stop of this Stand, whoever made it, holds an open hole; asked on both sides. */
    private static boolean movesInStop(Entity entity) {
        if (!(entity instanceof BlackHoleEntity) || !TwohConfig.timeImmunity()) {
            return false;
        }
        ChunkPos chunk = entity.chunkPosition();
        return entity.level() instanceof ServerLevel level
                ? level.getData(ModDataAttachmentTypes.TIME_STOP.get()).getInstances().stream()
                        .noneMatch(stop -> stop.isActive() && stop.covers(chunk) && ofThisStand(stop))
                : TimeStopState.getClientDisplayInstance(chunk).stream().noneMatch(BlackHoleRuntime::ofThisStand);
    }

    private static boolean ofThisStand(TimeStopState.Instance stop) {
        return stop.standTypeId().filter(TheWorldOverHeavenAddon.STAND_ID::equals).isPresent();
    }

    /** The hole's steps in one tick: the fast and slow time of others does not reach it. */
    private static float pace(ActiveHole state) {
        var time = TimeFields.sample(state.level, state.hole.blockPosition(), state.hole,
                EntityTimeRates.Channel.ENTITY_TICK);
        return time.source() == null || time.source().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)
                || !TwohConfig.timeImmunity() ? time.effectiveRate() : 1.0F;
    }

    public static @Nullable Refusal preview(ServerPlayer owner, BlackHoleAim.Target target) {
        Refusal refusal = check(owner, target, quote(owner, TwohConfig.value(TwohConfig.BLACK_HOLE_OPEN_SOULS), BigDecimal.ZERO).souls());
        if (refusal != null) {
            return refusal;
        }
        return NeoForge.EVENT_BUS.post(new BlackHoleEvent.Pre(owner, target.centre(), true)).isCanceled()
                ? new Refusal("PROTECTED") : null;
    }

    public static @Nullable Refusal open(ServerPlayer owner, StandEntity stand, BlackHoleAim.Target target, float yaw) {
        int openingRate = TwohConfig.value(TwohConfig.BLACK_HOLE_OPEN_SOULS);
        var payment = quote(owner, openingRate, BigDecimal.ZERO);
        Refusal refusal = check(owner, target, payment.souls());
        if (refusal != null) {
            return refusal;
        }
        ServerLevel level = owner.serverLevel();
        if (!qualified(owner, stand, level)
                || NeoForge.EVENT_BUS.post(new BlackHoleEvent.Pre(owner, target.centre(), false)).isCanceled()) {
            return new Refusal("PROTECTED");
        }
        payment = quote(owner, openingRate, BigDecimal.ZERO);
        refusal = check(owner, target, payment.souls());
        if (refusal != null) {
            return refusal;
        }
        if (!qualified(owner, stand, level)) {
            return new Refusal("PROTECTED");
        }
        BlackHoleEntity hole = BlackHoleEntity.create(level, owner, target.centre(), yaw,
                TwohConfig.value(TwohConfig.BLACK_HOLE_PULL_RADIUS).floatValue(),
                TwohConfig.value(TwohConfig.BLACK_HOLE_CORE_RADIUS).floatValue());
        if (!level.addFreshEntity(hole) || hole.isRemoved()) {
            return new Refusal("PROTECTED");
        }
        ActiveHole state = new ActiveHole(level, owner, stand, hole);
        if (ACTIVE.putIfAbsent(owner.getUUID(), state) != null) {
            hole.discard();
            return new Refusal("ALREADY_OPEN");
        }
        payment = quote(owner, openingRate, BigDecimal.ZERO);
        if (!qualified(owner, stand, level) || !TwohSoulEnergy.trySpend(owner, payment.souls())) {
            ACTIVE.remove(owner.getUUID(), state);
            hole.discard();
            long missing = payment.souls() - TwohSoulEnergy.get(owner);
            return missing > 0 ? new Refusal("NO_SOULS", missing) : new Refusal("PROTECTED");
        }
        state.carry = payment.carry();
        FIELDS.computeIfAbsent(level, ignored -> new FieldIndex()).add(state);
        state.send("OPEN", "", target, List.of());
        state.transport.flush(state);
        OverwriteLog.line("Black hole opened by {} at {} in {}", owner.getGameProfile().getName(), hole.position(),
                level.dimension().location());
        return null;
    }

    public static boolean collapse(ServerPlayer owner) {
        ActiveHole state = find(owner);
        if (state == null) {
            return false;
        }
        if (!state.hole.ending() && !state.gone) {
            beginCollapse(state);
        }
        return true;
    }

    public static long processId(ServerPlayer owner) {
        ActiveHole state = find(owner);
        return state == null ? -1 : PROCESS_ID_BASE + Integer.toUnsignedLong(state.hole.getId());
    }

    public static boolean zero(BlackHoleEntity hole) {
        if (hole.level() instanceof ServerLevel level) {
            for (ActiveHole state : ACTIVE.values()) {
                if (state.level == level && state.hole == hole) {
                    finish(state, EndKind.ZEROED);
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Ends active and collapsing holes in the rewind region, and one whose entity left earlier in this tick, as far as this
     * Return to Zero may, see {@link ZeroingContest}.
     */
    public static Set<UUID> zeroInRegion(ServerLevel level, AABB region, LivingEntity requiem) {
        Set<UUID> authors = new LinkedHashSet<>();
        for (ActiveHole state : List.copyOf(ACTIVE.values())) {
            Vec3 centre = state.hole.position();
            double range = state.range();
            if (state.level == level && region.contains(centre)
                    && ZeroingContest.mayStop(requiem, state.owner.getUUID(),
                            () -> ZeroingContest.reaches(requiem, box -> box.distanceToSqr(centre) <= range * range))
                    && zero(state.hole)) {
                authors.add(state.owner.getUUID());
            }
        }
        return authors;
    }

    private static @Nullable Refusal check(ServerPlayer owner, BlackHoleAim.Target target, long cost) {
        if (!enabled()) {
            return new Refusal("DISABLED");
        }
        if (ACTIVE.containsKey(owner.getUUID())) {
            return new Refusal("ALREADY_OPEN");
        }
        ServerLevel level = owner.serverLevel();
        if (TwohConfig.overwriteBlocked(level)) {
            return new Refusal("DIMENSION_BLOCKED");
        }
        Vec3 centre = target.centre();
        BlockPos pos = BlockPos.containing(centre);
        if (!Double.isFinite(centre.x) || !Double.isFinite(centre.y) || !Double.isFinite(centre.z)
                || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(centre.x, centre.z)) {
            return new Refusal("OUTSIDE_WORLD");
        }
        if (!loaded(level, pos)) {
            return new Refusal("NOT_LOADED");
        }
        long missing = cost - TwohSoulEnergy.get(owner);
        return missing > 0 ? new Refusal("NO_SOULS", missing) : null;
    }

    private static boolean enabled() {
        return TwohConfig.enabled() && TwohConfig.value(TwohConfig.ALLOW_BLACK_HOLE);
    }

    private static boolean qualified(ServerPlayer owner, StandEntity stand, ServerLevel level) {
        return owner.isAlive() && owner.level() == level && TheWorldOverHeavenAddon.isTwoh(owner)
                && stand.isAlive() && stand.level() == level && stand.getUser() == owner
                && StandPower.get(owner).getSummonedStandEntity() == stand;
    }

    public static @Nullable rotp.addons.twoh.net.OverwriteWire.Process pageProcess(ServerPlayer owner) {
        var state = find(owner);
        return state == null || state.hole.ending() ? null : new rotp.addons.twoh.net.OverwriteWire.Process(
                processId(owner), TheWorldOverHeavenAddon.id("black_hole"), state.nextPayment().souls(),
                state.hole.age() / TICKS_PER_SECOND);
    }

    private static TwohOvertimePricing.Payment quote(ServerPlayer owner, int rate, BigDecimal carry) {
        return TwohOvertimePricing.quote(rate, TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER),
                RealmPricing.processFactor(owner), carry);
    }

    static @Nullable ActiveHole find(ServerPlayer owner) {
        ActiveHole state = ACTIVE.get(owner.getUUID());
        return state != null && state.owner == owner ? state : null;
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            FieldIndex field = FIELDS.get(level);
            if (field == null) return;
            for (ActiveHole state : List.copyOf(field.holes)) {
                if (find(state.owner) == state) {
                    tick(state);
                }
            }
        }
    }

    private static void tick(ActiveHole state) {
        BlackHoleEntity hole = state.hole;
        if (state.gone) {
            return;
        }
        if (hole.isRemoved()) {
            state.gone = true;
            return;
        }
        if (!enabled() || !qualified(state.owner, state.stand, state.level)
                || !loaded(state.level, hole.blockPosition())) {
            finish(state, EndKind.FIZZLE);
            return;
        }
        long now = state.level.getGameTime();
        if (now == state.lastTick || state.frozen()) {
            return;
        }
        state.lastTick = now;
        state.fractionalSteps += pace(state);
        int steps = (int) state.fractionalSteps;
        state.fractionalSteps -= steps;
        for (int step = 0; step < steps && find(state.owner) == state; step++) {
            if (hole.ending()) {
                hole.setCollapseLeft(--state.collapseTicks);
                if (state.collapseTicks == 0) {
                    finish(state, EndKind.BURST);
                }
                continue;
            }
            int age = hole.age() + 1;
            hole.setAge(age);
            if (age % TICKS_PER_SECOND == 0) {
                var payment = state.nextPayment();
                if (!TwohSoulEnergy.trySpend(state.owner, payment.souls())) {
                    finish(state, EndKind.FIZZLE, BlackHoleFxPayload.UNPAID);
                    return;
                }
                state.carry = payment.carry();
            }
            if (hole.age() % DAMAGE_INTERVAL == 0) {
                state.pulseTick = now + 1;
            }
            int debrisCount = state.transport.size();
            if (debrisCount > 0) {
                rollBudget(state.level.getServer());
                if (debrisCount <= debrisSteps) {
                    debrisSteps -= debrisCount;
                    state.transport.advance(state);
                } else {
                    state.transport.stopForBudget(state);
                }
            }
            state.pendingTerrain = true;
            if (hole.age() >= TICKS_PER_SECOND * (long) TwohConfig.value(TwohConfig.BLACK_HOLE_MAX_SECONDS)) {
                state.expiring = true;
                break;
            }
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        rollBudget(server);
        STEPS.clear();
        endGoneHoles(server);
        if (ACTIVE.isEmpty()) {
            return;
        }
        List<ActiveHole> ordered = List.copyOf(ACTIVE.values());
        int start = Math.floorMod(terrainRotation++, ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            ActiveHole state = ordered.get((i + start) % ordered.size());
            if (find(state.owner) != state || state.level.getServer() != server) {
                continue;
            }
            if (state.pendingTerrain && state.working() && !state.frozen()) {
                ripTerrain(state);
            }
            state.pendingTerrain = false;
            if (find(state.owner) == state) {
                state.publishSwallowed();
                if (state.expiring && !state.hole.ending()) {
                    beginCollapse(state);
                }
                state.transport.flush(state);
            }
        }
    }

    /** A hole whose entity left and that no zeroing claimed this tick just dissipates. */
    private static void endGoneHoles(MinecraftServer server) {
        for (ActiveHole state : List.copyOf(ACTIVE.values())) {
            if (state.gone && state.level.getServer() == server) {
                finish(state, EndKind.FIZZLE);
            }
        }
    }

    private static void rollBudget(MinecraftServer server) {
        int now = server.getTickCount();
        if (budgetServer == server && now == budgetTick) {
            return;
        }
        previousOutsideCandidates = budgetServer == server ? outsideCandidates : 0;
        outsideCandidates = 0;
        solves = FIELD_BUDGET;
        closeSolves = NEAR_BUDGET;
        debrisSteps = DEBRIS_STEPS_PER_TICK;
        budgetServer = server;
        budgetTick = now;
        terrainBudget = new BlackHoleTerrain.Budget(Integer.toUnsignedLong(now));
    }

    private static void beforeEntityStep(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !BlackHoleEntityForces.supported(entity)) {
            return;
        }
        FieldIndex field = FIELDS.get(level);
        if (field == null || WorldHistory.isApplying(level.getServer())) {
            return;
        }
        List<ActiveHole> holes = field.candidates(entity);
        if (holes.isEmpty()) {
            return;
        }
        rollBudget(level.getServer());
        boolean near = field.near(entity, holes);
        if (near && closeSolves > 0) {
            closeSolves--;
        } else {
            outsideCandidates++;
            int period = Math.max(FIELD_BUDGET, previousOutsideCandidates);
            if (solves <= 0 || Math.floorMod(Integer.rotateLeft(entity.getId() * 0x9E3779B9, 7)
                    + budgetTick * 0x7F4A7C15, period) >= FIELD_BUDGET) {
                return;
            }
            solves--;
        }
        var flight = BlackHoleEntityForces.apply(entity, holes, level.getGameTime(), false);
        if (flight != null) STEPS.put(entity, flight);
    }

    private static void afterEntityStep(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        var step = STEPS.remove(entity);
        if (step != null && entity.isAlive()) {
            BlackHoleEntityForces.afterStep(entity, step);
        }
    }

    private static void beforeProjectileImpact(ProjectileImpactEvent event) {
        var flight = STEPS.get(event.getProjectile());
        if (flight != null && BlackHoleEntityForces.beforeImpact(event.getProjectile(), flight,
                event.getRayTraceResult().getLocation())) {
            event.setCanceled(true);
        }
    }

    private static void beginCollapse(ActiveHole state) {
        state.collapseTicks = COLLAPSE_TICKS;
        state.hole.beginEnding(state.collapseTicks);
        state.lastTick = state.level.getGameTime();
        state.send("COLLAPSE", "", null, List.of());
        state.sound("collapse");
    }

    private static void finish(ActiveHole state, EndKind kind) {
        finish(state, kind, "");
    }

    private static void finish(ActiveHole state, EndKind kind, String code) {
        if (!ACTIVE.remove(state.owner.getUUID(), state)) {
            return;
        }
        FieldIndex field = FIELDS.get(state.level);
        if (field != null) {
            field.remove(state);
            if (field.holes.isEmpty()) {
                FIELDS.remove(state.level);
            }
        }
        state.publishSwallowed();
        if (kind == EndKind.BURST) {
            burst(state);
        }
        else {
            state.sound("dissipate");
        }
        state.transport.end(state, kind.name());
        state.send("END", kind.name(), code, null, List.of());
        StandPower power = StandPower.get(state.owner);
        if (power != null && TheWorldOverHeavenAddon.isTwoh(state.owner)) {
            power.setAbilityCooldown(ABILITY, COOLDOWN);
        }
        OverwriteLog.line("Black hole ended by {} at {} ({}, {} ticks, {} blocks)", state.owner.getGameProfile().getName(),
                state.hole.position(), kind, state.hole.age(), state.terrain.removed());
        if (!state.hole.isRemoved()) {
            state.hole.discard();
        }
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    private static List<ActiveHole> activeHoles() {
        return List.copyOf(ACTIVE.values());
    }

    private static void fizzle(ActiveHole state) {
        finish(state, EndKind.FIZZLE);
    }

    private static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            FieldIndex field = FIELDS.get(level);
            if (field == null) return;
            ChunkPos chunk = event.getChunk().getPos();
            for (ActiveHole state : List.copyOf(field.holes)) {
                if (chunk.equals(state.hole.chunkPosition())) {
                    finish(state, EndKind.FIZZLE);
                }
            }
        }
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof BlackHoleEntity hole) {
            for (ActiveHole state : ACTIVE.values()) {
                if (state.hole == hole) {
                    state.gone = true;
                    return;
                }
            }
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        endForPlayer(event.getEntity());
    }

    private static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        endForPlayer(event.getEntity());
    }

    private static void endForPlayer(Player player) {
        if (player instanceof ServerPlayer owner) {
            ActiveHole state = find(owner);
            if (state != null) {
                finish(state, EndKind.FIZZLE);
            }
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        for (ActiveHole state : List.copyOf(ACTIVE.values())) {
            if (state.level.getServer() == event.getServer()) {
                finish(state, EndKind.FIZZLE);
            }
        }
        STEPS.clear();
        budgetServer = null;
    }

    private static void onPlayerDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            event.getDrops().forEach(BlackHoleRuntime::protectPlayerDrop);
        }
    }

    private static void onPlayerToss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer) {
            protectPlayerDrop(event.getEntity());
        }
    }

    private static void protectPlayerDrop(ItemEntity item) {
        item.getPersistentData().putBoolean(PROTECTED_PLAYER_DROP, true);
    }

    static void applyEffects(ActiveHole state) {
        if (!state.working() || state.frozen()) {
            return;
        }
        double range = state.range();
        for (Entity entity : state.level.getEntities(state.hole, AABB.ofSize(state.hole.position(), 2 * range,
                2 * range, 2 * range))) {
            if (state.working()) {
                BlackHoleEntityForces.apply(entity, List.of(state), state.level.getGameTime(), true);
            }
        }
        ripTerrain(state);
        state.publishSwallowed();
    }

    static double acceleration(double distance, double radius, OverwriteTuning.BlackHole tuning) {
        return distance > radius ? 0 : BlackHolePhysics.acceleration(new Vec3(distance, 0, 0), 1).length();
    }

    static void velocity(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.hasImpulse = true;
        if (entity instanceof ServerPlayer) {
            entity.hurtMarked = true;
        }
    }

    static boolean hurt(LivingEntity victim, DamageSource source, float damage) {
        if (victim instanceof EnderDragon dragon) {
            return dragon.hurt(dragon.head, source, damage);
        }
        return DamageUtil.hurtThroughInvulTicks(victim, source, damage);
    }

    private static void ripTerrain(ActiveHole state) {
        rollBudget(state.level.getServer());
        state.terrain.tick(state.level, state.owner, state.hole, state.tuning, terrainBudget, state::working,
                (pos, original) -> state.ripped(pos, original));
    }

    private static void recordSwallow(List<BlackHoleFxPayload.Swallow> swallowed, Vec3 pos, String kind) {
        if (swallowed.size() < BlackHoleFxPayload.MAX_SWALLOWED_POSITIONS) {
            swallowed.add(new BlackHoleFxPayload.Swallow(pos, kind));
        }
    }

    private static void burst(ActiveHole state) {
        Vec3 centre = state.hole.position();
        double radius = state.tuning.burstRadius();
        DamageSource source = state.source(BURST);
        for (LivingEntity living : state.level.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(centre, 2 * radius, 2 * radius, 2 * radius))) {
            Vec3 outward = living.position().subtract(centre);
            if (outward.lengthSqr() <= radius * radius && !BlackHoleEntityForces.exempt(state, living)
                    && !state.pullVetoes.getOrDefault(living.getUUID(), false)
                    && hurt(living, source, (float) state.tuning.burstDamage()) && living.isAlive()) {
                Vec3 direction = outward.lengthSqr() > 0 ? outward.normalize() : new Vec3(0, 1, 0);
                living.resetFallDistance();
                velocity(living, direction.scale(state.tuning.burstSpeed()));
            }
        }
    }

    private static final class FieldIndex {
        private final List<ActiveHole> holes = new ArrayList<>();
        private final Map<Long, List<ActiveHole>> columns = new HashMap<>();

        void add(ActiveHole state) {
            holes.add(state);
            Vec3 centre = state.hole.position();
            double range = state.range();
            for (int x = section(centre.x - range); x <= section(centre.x + range); x++) {
                for (int z = section(centre.z - range); z <= section(centre.z + range); z++) {
                    columns.computeIfAbsent(ChunkPos.asLong(x, z), ignored -> new ArrayList<>()).add(state);
                }
            }
        }

        void remove(ActiveHole state) {
            holes.remove(state);
            columns.values().removeIf(column -> {
                column.remove(state);
                return column.isEmpty();
            });
        }

        List<ActiveHole> candidates(Entity entity) {
            Vec3 centre = entity.getBoundingBox().getCenter();
            if (!BlackHolePhysics.finite(centre)) {
                return List.of();
            }
            int x = section(centre.x);
            int z = section(centre.z);
            Vec3 motion = entity.getDeltaMovement();
            if (!BlackHoleEntityForces.canCrossHorizon(entity) || !BlackHolePhysics.finite(motion)
                    || motion.lengthSqr() < 1) {
                List<ActiveHole> column = columns.get(ChunkPos.asLong(x, z));
                return column == null ? List.of() : List.copyOf(column);
            }
            Vec3 end = centre.add(BlackHolePhysics.clampLength(motion, 64));
            var unique = new LinkedHashSet<ActiveHole>();
            for (int i = Math.min(x, section(end.x)); i <= Math.max(x, section(end.x)); i++) {
                for (int j = Math.min(z, section(end.z)); j <= Math.max(z, section(end.z)); j++) {
                    var column = columns.get(ChunkPos.asLong(i, j));
                    if (column != null) unique.addAll(column);
                }
            }
            return List.copyOf(unique);
        }

        boolean near(Entity entity, List<ActiveHole> candidates) {
            Vec3 centre = entity.getBoundingBox().getCenter();
            for (ActiveHole state : candidates) {
                double distance = centre.distanceToSqr(state.hole.position());
                double outer = Math.max(state.hole.coreRadius(), state.captureRadius()) + 1;
                if (distance <= outer * outer || BlackHoleEntityForces.canCrossHorizon(entity)
                        && BlackHolePhysics.firstHorizon(centre, entity.getDeltaMovement(),
                                state.hole.position(), outer) <= 1.0) {
                    return true;
                }
            }
            return false;
        }

        private static int section(double coordinate) {
            return SectionPos.blockToSectionCoord(net.minecraft.util.Mth.floor(coordinate));
        }
    }

    private enum EndKind { BURST, FIZZLE, ZEROED }

    static final class ActiveHole {
        final ServerLevel level;
        final ServerPlayer owner;
        private final StandEntity stand;
        final BlackHoleEntity hole;
        final OverwriteTuning.BlackHole tuning = OverwriteDefinitions.current().tuning().blackHole();
        final Map<UUID, Boolean> pullVetoes = new HashMap<>();
        final BlackHoleTerrain terrain;
        final BlackHoleDebrisTransport transport = new BlackHoleDebrisTransport();
        private final List<BlackHoleFxPayload.Swallow> pendingSwallow = new ArrayList<>();
        private BigDecimal carry = BigDecimal.ZERO;
        private long lastTick;
        long pulseTick = Long.MIN_VALUE;
        private double fractionalSteps;
        private int collapseTicks;
        private boolean pendingTerrain;
        private boolean expiring;
        // The entity left the level. A rewind removes a hole born after its mark and only then posts the zeroing,
        // so the ending waits for the end of the tick for a zeroing to claim it.
        private boolean gone;
        private int lastConsumeSound = -CONSUME_SOUND_INTERVAL;

        private ActiveHole(ServerLevel level, ServerPlayer owner, StandEntity stand, BlackHoleEntity hole) {
            this.level = level;
            this.owner = owner;
            this.stand = stand;
            this.hole = hole;
            lastTick = level.getGameTime();
            terrain = new BlackHoleTerrain(hole, Integer.toUnsignedLong(level.getServer().getTickCount()));
        }

        boolean working() {
            return find(owner) == this && !hole.ending() && !hole.isRemoved()
                    && owner.level() == level && owner.isAlive() && stand.isAlive();
        }

        boolean frozen() {
            return TimeStopState.shouldFreezeOnServer(hole);
        }

        double captureRadius() {
            return Math.min(64.0, tuning.swallowRadius());
        }

        double range() {
            return Math.max(hole.pullRadius(), Math.max(hole.coreRadius(), captureRadius()));
        }

        void swallowed(Entity entity, Vec3 pos, String kind) {
            TwohRewindJournal.recordEntity(level, entity, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), owner.getUUID());
            recordSwallow(pendingSwallow, pos, kind);
        }

        private void ripped(BlockPos pos, BlockState original) {
            if (working()) {
                recordSwallow(pendingSwallow, Vec3.atCenterOf(pos), "block");
                boolean underCap = ACTIVE.values().stream().mapToInt(state -> state.transport.size()).sum() < DEBRIS_LIMIT;
                transport.spawn(this, pos, original, underCap);
            }
        }

        private void publishSwallowed() {
            if (pendingSwallow.isEmpty()) {
                return;
            }
            var batch = List.copyOf(pendingSwallow);
            pendingSwallow.clear();
            send("SWALLOW", "", null, batch);
            if (hole.age() - lastConsumeSound >= CONSUME_SOUND_INTERVAL) {
                sound("consume");
                lastConsumeSound = hole.age();
            }
        }

        DamageSource source(ResourceKey<DamageType> type) {
            return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                    hole, owner);
        }

        private void send(String phase, String kind, @Nullable BlackHoleAim.Target target, List<BlackHoleFxPayload.Swallow> swallowed) {
            send(phase, kind, "", target, swallowed);
        }

        private void send(String phase, String kind, String code, @Nullable BlackHoleAim.Target target,
                List<BlackHoleFxPayload.Swallow> swallowed) {
            var payload = new BlackHoleFxPayload(phase, owner.getId(), stand.getId(), hole.getId(), 0, 0, swallowed,
                    kind, target == null ? null : target.centre(), target != null && target.clamped(),
                    target == null ? 0 : target.aimedDistance(), code, 0);
            Vec3 centre = hole.position();
            if (owner.level() == level) {
                PacketDistributor.sendToPlayer(owner, payload);
            }
            PacketDistributor.sendToPlayersNear(level, owner, centre.x, centre.y, centre.z, EFFECT_RANGE, payload);
        }

        private TwohOvertimePricing.Payment nextPayment() {
            return quote(owner, TwohConfig.value(TwohConfig.BLACK_HOLE_SOULS_PER_SECOND), carry);
        }

        private void sound(String cue) {
            var sound = BuiltInRegistries.SOUND_EVENT.get(TheWorldOverHeavenAddon.id("twoh.black_hole_" + cue));
            if (sound != null) {
                Vec3 pos = hole.position();
                level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, 1, 1);
            }
        }
    }
}
