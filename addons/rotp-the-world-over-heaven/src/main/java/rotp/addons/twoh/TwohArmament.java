package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.net.TrueHitPayload;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohArmament {
    public static final String HEAVEN_PEERLESS = "heaven_peerless";
    public static final ResourceKey<DamageType> HEAVEN_TRUE = ResourceKey.create(
            Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("heaven_true"));
    private static final int TICKS_PER_SECOND = 20;
    private static final int BARRAGE_HITS_PER_BOLT = 4;
    private static final int HIT_FX_PER_TICK = 4;
    private static final double FX_RANGE_SQUARED = 64 * 64;
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<AbilityType<?>, AbilityType<PeerlessAbility>> PEERLESS =
            ABILITIES.register(HEAVEN_PEERLESS, key -> new AbilityType<>(key, PeerlessAbility::new));
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<State>> STATUS = ATTACHMENTS.register("heaven_armament",
            () -> AttachmentType.builder(State::new).build());
    private static final List<Predicate<ServerPlayer>> REALMS = new CopyOnWriteArrayList<>();
    private static Supplier<Settings> settings = () -> Settings.DEFAULTS;
    private static Consumer<ServerPlayer> activationCue = TwohVoice::heavenPeerless;

    public record ProcTuning(int boltsPerSecond, double tornadoRadius, int tornadoTicks) {}

    public record Settings(int armamentSeconds, int heavenPeerlessCooldownSeconds, int armamentTornadoIntervalTicks,
            int lightningMaxHitsPerTarget, ProcTuning base, ProcTuning rightArm) {
        private static final ProcTuning BASE_PROCS = new ProcTuning(2, 1.5, 30);
        public static final Settings DEFAULTS = new Settings(10, 30, 40, 4, BASE_PROCS, BASE_PROCS);
    }

    private static final class State {
        long lastTick;
        boolean permanent;
        boolean timedCast;
        long castStartGameTime = ArmamentPayload.NO_CAST;
        int remaining;
        int barrageHits;
        final ArrayDeque<Long> bolts = new ArrayDeque<>();
        @Nullable EntityActionInstance barrage;
        long lastBarrageHit;
        long nextTornado;
        @Nullable TwohArmamentTornado tornado;
        long fxTick = Long.MIN_VALUE;
        int fxCount;

        boolean active() {
            return permanent || remaining > 0;
        }

        ArmamentPayload snapshot(ServerPlayer player) {
            return new ArmamentPayload(player.getId(), active(), permanent, remaining, castStartGameTime);
        }
    }

    private TwohArmament() {}

    static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
        ATTACHMENTS.register(modBus);
    }

    public static void registerPermanentWhile(Predicate<ServerPlayer> inOwnHeaven) {
        REALMS.add(Objects.requireNonNull(inOwnHeaven));
    }

    public static void configure(Supplier<Settings> serverSettings) {
        settings = Objects.requireNonNull(serverSettings);
    }

    public static void registerActivationCue(Consumer<ServerPlayer> cue) {
        activationCue = Objects.requireNonNull(cue);
    }

    public static boolean active(LivingEntity user) {
        if (!(user instanceof ServerPlayer player) || !eligible(player)) {
            return false;
        }
        State state = player.getExistingData(STATUS).orElse(null);
        return state != null && state.active();
    }

    static int lightningMaxHitsPerTarget() {
        return settings.get().lightningMaxHitsPerTarget();
    }

    static DamageSource trueSource(ServerLevel level, Entity direct, LivingEntity owner) {
        return TwohTrueDamage.lightning(level, direct, owner);
    }

    static boolean mayHit(LivingEntity owner, LivingEntity target) {
        return owner.level() == target.level()
                && TwohTrueDamage.permitsVictim(target, owner.getUUID(), owner, owner.getScoreboardName());
    }

    static ProcTuning procTuning(LivingEntity user, Settings tuning) {
        int mask = TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT)
                ? CorpsePowerPayload.maskOf(CorpsePower.partIds(user)) : 0;
        return (mask & CorpsePowerPayload.RIGHT_ARM) != 0 ? tuning.rightArm() : tuning.base();
    }

    private static boolean eligible(ServerPlayer user) {
        return TwohConfig.enabled() && user.isAlive() && !user.isSpectator() && TheWorldOverHeavenAddon.isTwoh(user);
    }

    private static boolean hasTimedCast(@Nullable State state) {
        return state != null && state.remaining > 0;
    }

    static boolean activate(ServerPlayer user) {
        if (!eligible(user)) {
            return false;
        }
        long now = user.level().getGameTime();
        State state = advance(user, now, isPermanent(user));
        if (hasTimedCast(state) || StandPower.get(user).isAbilityOnCooldown(HEAVEN_PEERLESS)) {
            return false;
        }
        state = user.getData(STATUS);
        state.lastTick = now;
        state.timedCast = true;
        state.castStartGameTime = state.permanent ? ArmamentPayload.NO_CAST : now;
        state.remaining = settings.get().armamentSeconds() * TICKS_PER_SECOND;
        TwohPayloads.broadcast(user, state.snapshot(user));
        activationCue.accept(user);
        return true;
    }

    private static boolean isPermanent(ServerPlayer user) {
        return REALMS.stream().anyMatch(test -> test.test(user));
    }

    public static ArmamentPayload snapshot(ServerPlayer user) {
        State state = user.getExistingData(STATUS).orElse(null);
        return state == null ? new ArmamentPayload(user.getId(), false, false, 0, ArmamentPayload.NO_CAST) : state.snapshot(user);
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer user) {
            tick(user, user.level().getGameTime(), eligible(user) && isPermanent(user));
        }
    }

    static void tick(ServerPlayer user, long now, boolean permanent) {
        if (!eligible(user)) {
            clear(user);
            return;
        }
        State state = advance(user, now, permanent);
        if (state != null && state.tornado != null && !state.tornado.tick(user, now)) {
            state.tornado = null;
        }
    }

    /** Ends the small tornadoes in the region that this Return to Zero may stop, see {@link ZeroingContest}, and says whose. */
    static Set<UUID> stopTornadoesIn(ServerLevel level, AABB region, LivingEntity requiem) {
        var casters = new HashSet<UUID>();
        for (ServerPlayer user : level.players()) {
            State state = user.getExistingData(STATUS).orElse(null);
            var tornado = state == null ? null : state.tornado;
            if (tornado != null && !tornado.expired(user, level.getGameTime()) && tornado.holds(region)
                    && ZeroingContest.mayStop(requiem, user.getUUID(), () -> ZeroingContest.reaches(requiem, tornado::holds))) {
                state.tornado = null;
                casters.add(user.getUUID());
            }
        }
        return casters;
    }

    @Nullable
    private static State advance(ServerPlayer user, long now, boolean permanent) {
        State state = user.getExistingData(STATUS).orElse(null);
        if (state == null) {
            if (!permanent) {
                return null;
            }
            state = user.getData(STATUS);
            state.lastTick = now;
        }
        boolean wasActive = state.active();
        boolean wasPermanent = state.permanent;
        if (!wasPermanent && now > state.lastTick) {
            state.remaining = (int) Math.max(0, state.remaining - (now - state.lastTick));
        }
        state.lastTick = now;
        state.permanent = permanent;
        if (wasActive && !state.active()) {
            finish(user, state);
        }
        if (wasActive != state.active() || wasPermanent != permanent) {
            TwohPayloads.broadcast(user, state.snapshot(user));
        }
        return state;
    }

    private static void finish(ServerPlayer user, State state) {
        if (state.timedCast && TheWorldOverHeavenAddon.isTwoh(user)) {
            int cooldown = TwohCorpsePower.of(user).cooldownTicks(
                    settings.get().heavenPeerlessCooldownSeconds() * TICKS_PER_SECOND);
            StandPower.get(user).setAbilityCooldown(HEAVEN_PEERLESS, cooldown);
        }
        state.timedCast = false;
        state.castStartGameTime = ArmamentPayload.NO_CAST;
        state.barrage = null;
        state.barrageHits = 0;
        state.bolts.clear();
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer user
                && active(user)) {
            TwohPayloads.send(watcher, snapshot(user));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer user) {
            clear(user);
        }
    }

    private static void clear(ServerPlayer user) {
        State previous = user.getExistingData(STATUS).orElse(null);
        user.removeData(STATUS);
        if (previous != null && previous.active()) {
            finish(user, previous);
            TwohPayloads.broadcast(user, snapshot(user));
        }
    }

    static void landedBarrage(ServerPlayer user, StandEntity stand, EntityActionInstance action, LivingEntity struck,
            int hits) {
        if (!active(user)) {
            return;
        }
        int nativeCadence;
        if (action.ability instanceof TwohAttacks.RushAbility) {
            nativeCadence = TwohTuning.RUSH_HIT_INTERVAL;
        } else {
            int hitsPerSecond = Math.max(1, StandStatFormulas.getBarrageHitsPerSecond(stand.getAttackSpeed()));
            nativeCadence = (TICKS_PER_SECOND + hitsPerSecond - 1) / hitsPerSecond;
        }
        landedBarrage(user, action, struck, user.level().getGameTime(), nativeCadence, hits);
    }

    static void landedBarrage(ServerPlayer user, EntityActionInstance action, LivingEntity struck, long now,
            int nativeCadence, int hits) {
        State state = user.getExistingData(STATUS).orElse(null);
        if (state == null || !state.active()) {
            return;
        }
        Settings tuning = settings.get();
        ProcTuning procs = procTuning(user, tuning);
        if (state.barrage != action || now - state.lastBarrageHit > nativeCadence) {
            state.barrage = action;
            state.nextTornado = now + tuning.armamentTornadoIntervalTicks();
        }
        state.lastBarrageHit = now;
        if (now >= state.nextTornado && (state.tornado == null || state.tornado.expired(user, now))) {
            state.nextTornado = now + tuning.armamentTornadoIntervalTicks();
            state.tornado = new TwohArmamentTornado(user, struck.position(), procs, now);
            state.tornado.tick(user, now);
        }
        int totalHits = state.barrageHits + hits;
        int boltsEarned = totalHits / BARRAGE_HITS_PER_BOLT;
        state.barrageHits = totalHits % BARRAGE_HITS_PER_BOLT;
        if (boltsEarned == 0) {
            return;
        }
        while (!state.bolts.isEmpty() && now - state.bolts.peekFirst() >= TICKS_PER_SECOND) {
            state.bolts.removeFirst();
        }
        int toSpawn = Math.min(boltsEarned, procs.boltsPerSecond() - state.bolts.size());
        for (int i = 0; i < toSpawn; i++) {
            state.bolts.addLast(now);
            TwohAttacks.armamentBolt(user.serverLevel(), user, struck);
        }
    }

    static boolean allowTrueHitFx(ServerPlayer user, long now) {
        State state = user.getData(STATUS);
        if (state.fxTick != now) {
            state.fxTick = now;
            state.fxCount = 0;
        }
        if (state.fxCount >= HIT_FX_PER_TICK) {
            return false;
        }
        state.fxCount++;
        return true;
    }

    static void trueHitFx(ServerPlayer user, LivingEntity target) {
        if (!allowTrueHitFx(user, user.level().getGameTime())) {
            return;
        }
        Vec3 hit = target.getBoundingBox().getCenter();
        var payload = new TrueHitPayload(hit.x, hit.y, hit.z, 1.0F);
        for (ServerPlayer viewer : user.serverLevel().players()) {
            if (viewer.distanceToSqr(hit) <= FX_RANGE_SQUARED) {
                TwohPayloads.send(viewer, payload);
            }
        }
    }

    public static final class PeerlessAbility extends Ability {
        PeerlessAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
            return false;
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> context) {
            LivingEntity user = context.getUser();
            State state = user instanceof ServerPlayer player ? player.getExistingData(STATUS).orElse(null) : null;
            return ConditionCheck.noMessage(user != null && TheWorldOverHeavenAddon.isTwoh(user) && !hasTimedCast(state));
        }

        @Override
        public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
                float clickHoldResolveTime, BufferingState buffering) {
            buffering.isActionSuccess = method == InputMethod.CLICK
                    && (level.isClientSide() || user instanceof ServerPlayer player && activate(player));
            return null;
        }
    }
}
