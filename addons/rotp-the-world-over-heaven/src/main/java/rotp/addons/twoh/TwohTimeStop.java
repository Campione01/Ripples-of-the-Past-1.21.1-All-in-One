package rotp.addons.twoh;

import java.math.BigDecimal;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.addons.twoh.time.TwohPowerImmunity;
import rotp.addons.twoh.time.TwohTimeImmunity;
import rotp.core.api.timestop.TimeStopAudioContext;
import rotp.core.api.timestop.TimeStopAudioCue;
import rotp.core.api.timestop.TimeStopAudioDecision;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopBehaviorPolicy;
import rotp.core.api.timestop.TimeStopStartupCostDecision;
import rotp.core.api.timestop.TimeStopStartupCostContext;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.api.timestop.TimeStopProgressionPolicy;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.subsystems.timestop.TimeStopCooldowns;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

public final class TwohTimeStop {
    private static final AbilityId TIME_STOP =
            new AbilityId(PowerClass.STAND, TheWorldOverHeavenAddon.STAND_ID, TimeStopLearning.TIME_STOP);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Map<ServerPlayer, PaidOvertime>>> OVERTIME =
            ATTACHMENTS.register("time_stop_overtime",
                    () -> AttachmentType.<Map<ServerPlayer, PaidOvertime>>builder(() -> new IdentityHashMap<>()).build());
    private static Predicate<ServerPlayer> ownRealmSession = owner -> false;
    private static BooleanSupplier absoluteStop = () -> true;
    private static BiConsumer<LivingEntity, LivingEntity> intrusionFx = (intruder, interrupted) -> {};

    private TwohTimeStop() {}

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        TwohOvertimePreferences.register(modBus);
        TwohTimeImmunity.register();
        TwohPowerImmunity.register();
        NeoForge.EVENT_BUS.addListener(TwohTimeStop::onRemoved);
        NeoForge.EVENT_BUS.addListener(TwohTimeStop::onAdded);
        NeoForge.EVENT_BUS.addListener(TwohTimeStop::onIntruded);
        NeoForge.EVENT_BUS.addListener(TwohTimeStop::onLevelTick);
        TimeStopBehaviorPolicies.register(TheWorldOverHeavenAddon.id("time_stop"), TheWorldOverHeavenAddon.STAND_ID,
                new TimeStopBehaviorPolicy() {
                    // the home field's stamina is infinite in the own realm, the startup's too (audit C12)
                    @Override
                    public TimeStopStartupCostDecision startupCost(TimeStopStartupCostContext context) {
                        return rotp.addons.twoh.realm.RealmHomeField.infiniteStamina(context.power().getUser())
                                ? TimeStopStartupCostDecision.override(0.0F) : TimeStopStartupCostDecision.pass();
                    }

                    @Override
                    public TimeStopAudioDecision audio(TimeStopAudioContext context) {
                        return TwohConfig.enabled() && context.cue() == TimeStopAudioCue.START_VOICE
                                ? TimeStopAudioDecision.sound(TheWorldOverHeavenAddon.sound("the_world_shout"))
                                : TimeStopAudioDecision.pass();
                    }

                    @Override
                    public TimeStopProgressionPolicy progression() {
                        return TwohConfig.enabled() ? TwohTimeStop.progression() : null;
                    }

                    @Override
                    public TimeStopOvertimePolicy overtime() {
                        return new ForecastingOvertime() {
                            @Override
                            public boolean eligibleAtStart(LivingEntity owner, TimeStopState.Instance initial) {
                                return owner instanceof ServerPlayer player && canPayOvertime(player, 0)
                                        && state(player.serverLevel()).getCommittedStartingAbility(initial.id())
                                                .filter(TIME_STOP::equals).isPresent();
                            }

                            public boolean canPayForExtension(LivingEntity owner, TimeStopState.Instance segment,
                                    int priorExtensions) {
                                return canAffordExtension(owner, segment, priorExtensions);
                            }

                            @Override
                            public boolean payForExtension(LivingEntity owner, TimeStopState.Instance expiring,
                                    int priorExtensions) {
                                return payForOvertime(owner, expiring, priorExtensions);
                            }
                        };
                    }

                    @Override
                    public boolean absolute() {
                        return TwohConfig.enabled() && absoluteStop.getAsBoolean();
                    }

                    @Override
                    public boolean resistsStandNullification() {
                        return true;
                    }
                });
    }

    static void configure(BooleanSupplier trueTimeStop, BooleanSupplier timeImmunity, BooleanSupplier contactNegation,
            BooleanSupplier standEffectImmunity) {
        absoluteStop = Objects.requireNonNull(trueTimeStop);
        TwohTimeImmunity.setEnabled(timeImmunity);
        TwohPowerImmunity.configure(contactNegation, standEffectImmunity);
    }

    static BiConsumer<LivingEntity, LivingEntity> setIntrusionFx(BiConsumer<LivingEntity, LivingEntity> sender) {
        var previous = intrusionFx;
        intrusionFx = Objects.requireNonNull(sender);
        return previous;
    }

    private static void onIntruded(TimeStopLifecycleEvent.Intruded event) {
        if (event.getLevel().getEntity(event.getIntrudingInstance().userId()) instanceof LivingEntity intruder
                && TwohTimeImmunity.holder(intruder) == intruder
                && event.getLevel().getEntity(event.getInstance().userId()) instanceof LivingEntity interrupted) {
            // The core has already sent the interrupted player's action-bar message.
            intrusionFx.accept(intruder, interrupted);
        }
    }

    static TimeStopProgressionPolicy progression() {
        boolean loaded = TwohConfig.SERVER.isLoaded();
        int human = loaded ? TwohConfig.TIME_STOP_TICKS.get() : TwohConfig.TIME_STOP_TICKS.getDefault();
        int enhanced = loaded ? TwohConfig.TIME_STOP_TICKS_ENHANCED.get() : TwohConfig.TIME_STOP_TICKS_ENHANCED.getDefault();
        human = Math.max(human, TimeStopLearning.MIN_TIME_STOP_TICKS);
        return new TimeStopProgressionPolicy(human, Math.max(human, enhanced), TwohTuning.TIME_STOP_LEARNING, 0,
                TimeStopCooldowns.TIME_STOP_COOLDOWN_PER_TICK);
    }

    public static long overtimeCost(long base, int doublingSeconds, int paidSeconds) {
        return TwohOvertimePricing.rate(base, doublingSeconds, paidSeconds);
    }

    public static Predicate<ServerPlayer> ownRealmSessionCheck() {
        return ownRealmSession;
    }

    /** Installs the realm service's own-session lookup for the current holder's location. */
    public static void setOwnRealmSessionCheck(Predicate<ServerPlayer> check) {
        ownRealmSession = Objects.requireNonNull(check);
    }

    private static boolean canPayOvertime(ServerPlayer owner, int priorExtensions) {
        return isLiveOwner(owner.serverLevel(), owner) && TwohOvertimePreferences.get(owner).autoOvertime()
                && priorExtensions < TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.get();
    }

    /** Whether the owner can pay for the next second of the stop with what the owner has now: what {@link #payForOvertime} will answer. */
    static boolean canAffordExtension(LivingEntity owner, TimeStopState.Instance segment, int priorExtensions) {
        if (!(owner instanceof ServerPlayer player) || !canPayOvertime(player, priorExtensions)) {
            return false;
        }
        var drains = player.serverLevel().getExistingData(OVERTIME).orElseGet(Map::of);
        return TwohSoulEnergy.get(player) >= overtimeQuote(player, segment.id(), priorExtensions, drains).payment().souls();
    }

    static boolean payForOvertime(LivingEntity owner, TimeStopState.Instance expiring, int priorExtensions) {
        if (!(owner instanceof ServerPlayer player) || !canPayOvertime(player, priorExtensions)) {
            return false;
        }
        var drains = player.serverLevel().getData(OVERTIME);
        var quote = overtimeQuote(player, expiring.id(), priorExtensions, drains);
        var payment = quote.payment();
        var overtime = new PaidOvertime(expiring.id(), payment.souls(), priorExtensions + 1, quote.doublingSeconds(),
                quote.realmFactor() < 1.0, payment.carry());
        // The core installs the new segment after this callback returns. Report the whole prepaid second with its debit.
        if (!TwohSoulEnergy.trySpend(player, payment.souls(), overtime.drain(TimeStopOvertimePolicy.EXTENSION_TICKS))) {
            return false;
        }
        drains.put(player, overtime);
        publish(player, overtime, true, TimeStopOvertimePolicy.EXTENSION_TICKS);
        return true;
    }

    /** The price of the next second, for the purchase and for its forecast alike; it reads and writes nothing. */
    private static OvertimeQuote overtimeQuote(ServerPlayer player, int segmentId, int priorExtensions,
            Map<ServerPlayer, PaidOvertime> drains) {
        int doublingSeconds = TwohConfig.TIME_STOP_OVERTIME_DOUBLING_SECONDS.get();
        long rate = overtimeCost(TwohConfig.TIME_STOP_OVERTIME_BASE.get(), doublingSeconds, priorExtensions);
        var previous = drains.get(player);
        BigDecimal carry = previous != null && previous.id == segmentId ? previous.carry : BigDecimal.ZERO;
        double realmFactor = ownRealmSession.test(player) ? TwohConfig.REALM_SOUL_COST_FACTOR.get() : 1.0;
        return new OvertimeQuote(doublingSeconds, realmFactor,
                TwohOvertimePricing.quote(rate, TwohConfig.SOUL_COST_MULTIPLIER.get(), realmFactor, carry));
    }

    /** For GameTests: whether the level keeps a ledger of the paid seconds at all. */
    static boolean hasOvertimeLedger(ServerLevel level) {
        return level.getExistingData(OVERTIME).isPresent();
    }

    /** For GameTests: takes the ledger off the level, and gives back the action that puts it back. */
    static Runnable takeOvertimeLedger(ServerLevel level) {
        var kept = level.getExistingData(OVERTIME);
        level.removeData(OVERTIME);
        return () -> kept.ifPresent(ledger -> level.setData(OVERTIME, ledger));
    }

    private static TimeStopState state(ServerLevel level) {
        return level.getData(ModDataAttachmentTypes.TIME_STOP.get());
    }

    static long runningProcessId(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var overtime = level.getExistingData(OVERTIME).orElseGet(Map::of).get(owner);
        return overtime != null && !overtime.suspended && activeInstance(level, owner, overtime) != null
                ? overtime.id : -1;
    }

    static int processElapsedSeconds(ServerPlayer owner) {
        var overtime = owner.serverLevel().getExistingData(OVERTIME).orElseGet(Map::of).get(owner);
        return overtime == null ? 0 : Math.max(0, overtime.seconds - 1);
    }

    static Drain currentDrain(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var overtime = level.getExistingData(OVERTIME).orElseGet(Map::of).get(owner);
        if (overtime == null || overtime.suspended) {
            return Drain.IDLE;
        }
        var instance = activeInstance(level, owner, overtime);
        return instance != null ? overtime.drain(instance.ticksLeft()) : Drain.IDLE;
    }

    @Nullable
    private static TimeStopState.Instance activeInstance(ServerLevel level, ServerPlayer owner, PaidOvertime overtime) {
        if (!isLiveOwner(level, owner)) {
            return null;
        }
        return state(level).getInstance(overtime.id)
                .filter(instance -> instance.userId() == owner.getId() && instance.isActive() && !instance.ticksManuallySet())
                .orElse(null);
    }

    private static boolean isLiveOwner(ServerLevel level, ServerPlayer owner) {
        return TwohConfig.enabled() && owner.level() == level && owner.isAlive() && level.getEntity(owner.getId()) == owner
                && TheWorldOverHeavenAddon.isTwoh(owner);
    }

    /** Stops an already paid extension before reverting the player's Stand. */
    public static void endOvertime(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var drains = level.getExistingData(OVERTIME).orElseGet(Map::of);
        PaidOvertime overtime = drains.get(owner);
        if (overtime != null) {
            drains.remove(owner);
            if (!overtime.suspended) {
                var timeStops = state(level);
                if (timeStops.getInstance(overtime.id).filter(TimeStopState.Instance::absolute).isPresent()) {
                    timeStops.requestManualResume(owner);
                }
                else {
                    timeStops.removeInstance(overtime.id, TimeStopLifecycleEvent.RemovalReason.INTERRUPTED);
                }
                endHud(owner, overtime);
            }
            else {
                state(level).endSuspension(owner);
            }
        }
    }

    private static void onRemoved(TimeStopLifecycleEvent.Removed event) {
        var drains = event.getLevel().getExistingData(OVERTIME).orElseGet(Map::of);
        var entries = drains.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            ServerPlayer owner = entry.getKey();
            PaidOvertime overtime = entry.getValue();
            if (overtime.id == event.getInstance().id()) {
                boolean wasDraining = !overtime.suspended;
                if (event.getReason() == TimeStopLifecycleEvent.RemovalReason.SUSPENDED) {
                    overtime.suspended = true;
                }
                else {
                    entries.remove();
                }
                if (wasDraining) {
                    endHud(owner, overtime);
                }
            }
        }
    }

    private static void onAdded(TimeStopLifecycleEvent.Added event) {
        if (!(event.getLevel().getEntity(event.getInstance().userId()) instanceof ServerPlayer owner)) {
            return;
        }
        var drains = event.getLevel().getExistingData(OVERTIME).orElseGet(Map::of);
        var overtime = drains.get(owner);
        if (overtime == null || overtime.id != event.getInstance().id()) {
            return;
        }
        if (event.isSwiftReentry() && overtime.suspended && isLiveOwner(event.getLevel(), owner)) {
            overtime.suspended = false;
            TwohSoulEnergy.sync(owner);
            publish(owner, overtime, true, event.getInstance().ticksLeft());
        }
        else {
            drains.remove(owner);
        }
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var entries = level.getExistingData(OVERTIME).orElseGet(Map::of).entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            ServerPlayer owner = entry.getKey();
            PaidOvertime overtime = entry.getValue();
            if (overtime.suspended) {
                if (!isLiveOwner(level, owner) || !state(level).hasSuspendedStop(owner)) {
                    entries.remove();
                }
            }
            else if (activeInstance(level, owner, overtime) == null) {
                // A manual resume can cut the current segment before core fires its Removed event.
                entries.remove();
                endHud(owner, overtime);
            }
        }
    }

    private static void endHud(ServerPlayer owner, PaidOvertime overtime) {
        TwohSoulEnergy.sync(owner);
        publish(owner, overtime, false, 0);
    }

    private static void publish(ServerPlayer owner, PaidOvertime overtime, boolean active, int ticksLeft) {
        int remaining = active ? (int) Math.ceilDiv(overtime.ticksToDoubling(ticksLeft),
                TimeStopOvertimePolicy.EXTENSION_TICKS) : 0;
        TwohPayloads.sendOvertime(owner, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, active,
                overtime.seconds, active ? overtime.cost : 0, overtime.doublingSeconds, remaining,
                active && overtime.realmPrice, TwohSoulEnergy.get(owner), 0));
    }

    record Drain(long perSecond, int ticksToDoubling) {
        private static final Drain IDLE = new Drain(0, -1);
    }

    private record OvertimeQuote(int doublingSeconds, double realmFactor, TwohOvertimePricing.Payment payment) {}

    /**
     * What the core asks of an overtime policy from 6820779d on, as a type of this module: the core this builds against has
     * no such method to override, and a GameTest cannot ask the policy of the Stand a method its type lacks (no reflection).
     */
    interface ForecastingOvertime extends TimeStopOvertimePolicy {
        boolean canPayForExtension(LivingEntity owner, TimeStopState.Instance segment, int priorExtensions);
    }

    private static final class PaidOvertime {
        private final int id;
        private final long cost;
        private final int seconds;
        private final int doublingSeconds;
        private final boolean realmPrice;
        private final BigDecimal carry;
        private boolean suspended;

        private PaidOvertime(int id, long cost, int seconds, int doublingSeconds, boolean realmPrice, BigDecimal carry) {
            this.id = id;
            this.cost = cost;
            this.seconds = seconds;
            this.doublingSeconds = doublingSeconds;
            this.realmPrice = realmPrice;
            this.carry = carry;
        }

        private Drain drain(int ticksLeft) {
            return cost > 0 ? new Drain(cost, (int) Math.min(Integer.MAX_VALUE, ticksToDoubling(ticksLeft))) : Drain.IDLE;
        }

        private long ticksToDoubling(int ticksLeft) {
            long fullSeconds = doublingSeconds - 1L - (seconds - 1) % doublingSeconds;
            return fullSeconds * TimeStopOvertimePolicy.EXTENSION_TICKS + ticksLeft;
        }
    }
}
