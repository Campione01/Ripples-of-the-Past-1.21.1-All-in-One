package rotp.addons.twoh.overwrite.stand;

import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.StandNegation;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwriteRecords.Stored;
import rotp.addons.twoh.overwrite.stand.StandOverwriteRecords.Write;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

public final class StandOverwrites {
    private static final ResourceLocation GER_STAND = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_stand");
    private static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    private static final Map<Moveset, Set<String>> HOTBAR_SKILLS = new WeakHashMap<>();
    private static BooleanSupplier enabled = () -> true;
    private static Consumer<ServerPlayer> sync = author -> {};

    private StandOverwrites() {}

    public enum Operation {
        STAND_ERASE("stand_erase"), STAND_AWAKENING("stand_awakening"), SEAL_ALL("seal_all");

        private final ResourceLocation id;

        Operation(String path) {
            id = TheWorldOverHeavenAddon.id(path);
        }

        public ResourceLocation id() {
            return id;
        }
    }

    public record Target(Key key, LivingEntity user, StandPower power) {}

    /** {@code dimension} and {@code position}: where the user stood at the write. */
    public record Row(UUID id, UUID author, String authorName, Key key, Operation operation,
            ResourceLocation dimension, BlockPos position, Component targetName, long created, long paidSouls, long expires,
            Optional<UUID> realmBinding) {
        Row of(UUID user) {
            return new Row(id, author, authorName, new Key(user, key.standId()), operation, dimension, position, targetName, created,
                    paidSouls, expires, realmBinding);
        }
    }

    public static void configure(BooleanSupplier allowStandOverwrite, Consumer<ServerPlayer> publishRows) {
        enabled = Objects.requireNonNull(allowStandOverwrite);
        sync = Objects.requireNonNull(publishRows);
    }

    public static void registerEvents(IEventBus bus) {
        bus.addListener(StandOverwrites::onTick);
        bus.addListener(EntityLeaveLevelEvent.class, event -> {
            var reason = event.getEntity().getRemovalReason();
            if (reason != null && reason.shouldDestroy()) setGone(event.getEntity(), true);
        });
        bus.addListener(CreatureTurnedEvent.class, event -> turned(event.getFrom(), event.getInto()));
        bus.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, event -> {
            returned(event.getEntity());
            setGone(event.getEntity(), false);
            if (event.loadedFromDisk() && event.getEntity() instanceof LivingEntity user) settle(user);
        });
        bus.addListener(EventPriority.LOWEST, PlayerEvent.PlayerLoggedInEvent.class, event -> settle(event.getEntity()));
    }

    /** The server died, and the user is one from before the erasure, or from after its undo: he has his Stand. */
    private static void settle(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) return;
        var server = level.getServer();
        var data = StandOverwriteRecords.get(server);
        for (Stored stored : data.takeUnsure(user.getUUID())) {
            Row row = stored.row();
            StandPower power = StandSlots.power(user, stored.write().slot());
            if (power != null && standsFor(power, row.key().standId())) {
                data.drop(stored);
                StandUniquenessApi.release(server, user.getUUID(), reservationKey(row));
                notifyAuthor(server, row, null);
            } else if (user instanceof ServerPlayer player) {
                StandUniquenessApi.reserve(player, row.key().standId(), reservationKey(row));
            }
        }
    }

    /** Whether anything is written on a Stand of this user. */
    public static boolean knows(MinecraftServer server, UUID user) {
        return StandOverwriteRecords.get(server).userCount(user) > 0;
    }

    /** Ends the rows of a user who will not come back; there is no Stand left to give anything to. */
    public static void forget(MinecraftServer server, UUID user) {
        var data = StandOverwriteRecords.get(server);
        data.forUser(user).forEach(data::drop);
    }

    /** What he wrote on a creature that died is no longer on his list; a player comes back by himself. */
    private static void setGone(Entity user, boolean gone) {
        if (!(user instanceof LivingEntity) || user instanceof ServerPlayer
                || !(user.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return;
        }
        var data = StandOverwriteRecords.get(level.getServer());
        if (data.setGone(user.getUUID(), gone)) {
            data.forUser(user.getUUID()).forEach(stored -> notifyAuthor(level.getServer(), stored.row(), null));
        }
    }

    /** What is written on a Stand goes with it to the new body, and so does one that is erased. The rest ends with the old body. */
    private static void turned(LivingEntity former, LivingEntity body) {
        if (former instanceof Player || !(former.level() instanceof ServerLevel level)) return;
        var data = StandOverwriteRecords.get(level.getServer());
        Set<ResourceLocation> stands = data.forUser(former.getUUID()).stream().map(Stored::row)
                .filter(row -> row.operation() == Operation.STAND_ERASE).map(row -> row.key().standId())
                .collect(Collectors.toCollection(HashSet::new));
        StandSlots.powers(body).stream().filter(StandPower::hasPower).forEach(power -> stands.add(power.getPowerType().getId()));
        goOnAs(level.getServer(), former.getUUID(), body.getUUID(), row -> stands.contains(row.key().standId()));
    }

    /** A rewind, or the undo of one, has a creature be again what it was before or after it turned. */
    private static void returned(Entity body) {
        if (!(body instanceof LivingEntity) || body instanceof Player || !(body.level() instanceof ServerLevel level)
                || !level.getServer().isSameThread()) return;
        UUID user = StandOverwriteRecords.get(level.getServer()).userAlsoKnownAs(body.getUUID());
        if (user != null) goOnAs(level.getServer(), user, body.getUUID(), row -> true);
    }

    private static void goOnAs(MinecraftServer server, UUID user, UUID now, Predicate<Row> goes) {
        var data = StandOverwriteRecords.get(server);
        if (data.goOnAs(user, now, goes)) data.forUser(now).forEach(stored -> notifyAuthor(server, stored.row(), null));
    }

    @Nullable
    public static Target target(LivingEntity user, ResourceLocation standId) {
        return StandSlots.powers(user).stream().filter(power -> standsFor(power, standId))
                .map(power -> new Target(new Key(user.getUUID(), standId), user, power)).findFirst().orElse(null);
    }

    private static boolean standsFor(StandPower power, ResourceLocation standId) {
        return power.hasPower() && standId.equals(power.getPowerType().getId());
    }

    public static Code check(ServerPlayer author, Target target, Operation operation, double value) {
        return check(author, target, operation, value, TwohCorpseLimits.limitsFor(author, operation.id()));
    }

    static Code check(ServerPlayer author, Target target, Operation operation, double value, Limits limits) {
        if (!enabled.getAsBoolean() || !TwohConfig.enabled()) {
            return Code.DISABLED;
        }
        if (target.user().level() != author.level() || !target.user().isAlive() || target.user().isSpectator()
                || !target.key().userId().equals(target.user().getUUID()) || target.power().getUser() != target.user()
                || target.power() != StandSlots.power(target.user(), StandSlots.slotOf(target.power()))
                || !standsFor(target.power(), target.key().standId())) {
            return Code.TARGET_LOST;
        }
        if (HostileWrites.hasWholeCorpse(author, target.user())) {
            return Code.PROTECTED;
        }
        var gate = limits.gates().get("");
        if (gate != null && !gate.available()) {
            return Code.valueOf(gate.requirement().rejection().name());
        }
        switch (operation) {
            case STAND_ERASE -> {
                if (TheWorldOverHeavenAddon.STAND_ID.equals(target.key().standId()) || value != 0) {
                    return Code.WRONG_TARGET;
                }
            }
            case STAND_AWAKENING -> {
                if (!target.power().usesResolve() || !Double.isFinite(value)
                        || value != Math.rint(value) || value < 0 || value > target.power().getMaxResolveLevel()) {
                    return Code.WRONG_TARGET;
                }
            }
            case SEAL_ALL -> {
                if (value != 0) {
                    return Code.WRONG_TARGET;
                }
                if (!limits.enabled("permanent") && limits.number("max_ticks", 0) <= 0) {
                    return Code.CORPSE_PART_REQUIRED;
                }
            }
        }
        return hasCapacity(author, target, operation) ? Code.OK : Code.LIMIT_REACHED;
    }

    private static boolean hasCapacity(ServerPlayer author, Target target, Operation operation) {
        var data = StandOverwriteRecords.get(author.server);
        var previous = data.current(target.key(), operation);
        if (previous != null && operation == Operation.STAND_ERASE) {
            return false;
        }
        if (previous != null && previous.row().author().equals(author.getUUID())) {
            return true;
        }
        long targetCount = (long) data.userCount(target.user().getUUID()) + OverwriteStates.visibleRecords(target.user()).size();
        if (previous == null && TwohConfig.limitReached(targetCount, OverwriteStates.perTargetLimit(author))) {
            return false;
        }
        return !OverwriteStates.authorLimitReached(author, data.forAuthor(author.getUUID()).size());
    }

    /** How many ticks a seal of all abilities lasts on this Stand, by his parts, his choice and its resistance; 0 until restored. */
    public static long sealTicks(ServerPlayer author, Target target, int chosenSeconds) {
        return sealTicks(author, target, chosenSeconds, TwohCorpseLimits.limitsFor(author, Operation.SEAL_ALL.id()));
    }

    private static long sealTicks(ServerPlayer author, Target target, int chosenSeconds, Limits limits) {
        long ticks = LivingOverwriteHandlers.chosenTicks(
                limits.enabled("permanent") ? 0 : (long) limits.number("max_ticks", 0), chosenSeconds);
        return CorpseMiracles.resists(author, target.user()) ? CorpseMiracles.resistedDuration(ticks) : ticks;
    }

    /**
     * Whether his own write already says this on the Stand for as long as the new one would, so that writing it again would
     * change nothing. {@code ticks} as for {@link #price}; {@code realm}: the session of his Heaven that would end it.
     */
    public static boolean stands(ServerPlayer author, Target target, Operation operation, int level, long ticks,
            @Nullable UUID realm) {
        var stored = StandOverwriteRecords.get(author.server).current(target.key(), operation);
        if (stored == null || ticks != 0) return false;
        Row row = stored.row();
        return row.author().equals(author.getUUID()) && row.expires() == 0 && stored.write().writtenLevel() == level
                && (row.realmBinding().isEmpty() || row.realmBinding().get().equals(realm))
                && !(target.user() instanceof ServerPlayer && target.user() != author && TwohConfig.playerStateAutoEndSeconds() > 0);
    }

    /** {@code ticks} is what {@link #sealTicks} says for a seal of all abilities; nothing else here ends by itself. */
    public static Price price(OverwriteCost cost, double base, ServerPlayer author, Target target, Operation operation,
            int level, long ticks, double realmFactor, double multiplier) {
        int current = target.power().getResolveLevel();
        boolean beneficial = operation == Operation.STAND_AWAKENING && author == target.user();
        double factor = cost.livingFactor(LivingKind.STAND_USER, target.user().getMaxHealth(), beneficial);
        return switch (operation) {
            case STAND_ERASE -> cost.price(base, 1 + 0.25 * current, factor, 1, false, 1, multiplier);
            // The level it has already, written, is held there: that costs what holding a Stand's abilities does.
            case STAND_AWAKENING -> level == current ? cost.price(holdBase(base), 1, factor, 1, false, realmFactor, multiplier)
                    : cost.price(base, Math.abs(level - current), factor, 1, false, realmFactor, multiplier);
            case SEAL_ALL -> cost.price(base, OverwriteCost.timeFactor(ticks, true), factor, 1, false, realmFactor, multiplier);
        };
    }

    private static double holdBase(double fallback) {
        var seal = OverwriteDefinitions.current().operation(Operation.SEAL_ALL.id());
        return seal == null ? fallback : seal.baseCost();
    }

    /** Apply only after the normal runtime has validated the target and checked payment. */
    public static boolean apply(ServerPlayer author, Target target, Operation operation, double value, int chosenSeconds,
            long paid, Optional<UUID> realmBinding) {
        return apply(author, target, operation, value, chosenSeconds, paid, realmBinding,
                TwohCorpseLimits.limitsFor(author, operation.id()));
    }

    static boolean apply(ServerPlayer author, Target target, Operation operation, double value, int chosenSeconds,
            long paid, Optional<UUID> realmBinding, Limits limits) {
        if (paid < 0 || check(author, target, operation, value, limits) != Code.OK) {
            return false;
        }
        var data = StandOverwriteRecords.get(author.server);
        long now = gameTime(author.server);
        if (operation == Operation.STAND_ERASE) {
            realmBinding = Optional.empty();
        } else if (realmBinding.isPresent() && !TwohRealm.isInSession(target.user(), realmBinding.get())) {
            return false;
        }
        boolean resisted = operation == Operation.SEAL_ALL && CorpseMiracles.resists(author, target.user());
        long duration = operation == Operation.SEAL_ALL ? sealTicks(author, target, chosenSeconds, limits) : 0;
        long expires = duration > 0 ? now + duration : 0;
        Row row = new Row(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(), target.key(), operation,
                target.user().level().dimension().location(), target.user().blockPosition(), target.user().getDisplayName(),
                now, paid, expires, realmBinding);
        var previous = data.current(row.key(), operation);
        int current = target.power().getResolveLevel();
        int prior = previous == null ? current : previous.write().previousLevel();
        Optional<Write> covered = coverPermanent(previous, realmBinding);
        int slot = StandSlots.slotOf(target.power());
        if (operation == Operation.STAND_ERASE) {
            boolean erased = erase(author, target, data, row, slot, current);
            if (erased) TwohRewindJournal.recordTouched(author.server, target.user().getUUID());
            return erased;
        }
        if (operation == Operation.STAND_AWAKENING) {
            target.power().setResolveLevel((int) value);
        }
        data.put(new Stored(new Write(row, slot, prior, (int) value, Optional.empty(), Optional.empty()), covered));
        TwohRewindJournal.recordTouched(author.server, target.user().getUUID());
        if (previous != null && covered.isEmpty()) {
            notifyAuthor(author.server, previous.row(), row.author());
        }
        if (resisted) CorpseMiracles.showResistance(author, target.user());
        return true;
    }

    private static Optional<Write> coverPermanent(@Nullable Stored previous, Optional<UUID> binding) {
        if (previous == null || binding.isEmpty()) {
            return Optional.empty();
        }
        return previous.row().realmBinding().isEmpty() ? Optional.of(previous.write()) : previous.coveredPermanent();
    }

    private static boolean erase(ServerPlayer author, Target target, StandOverwriteRecords data,
            Row row, int slot, int resolve) {
        StandPower power = target.power();
        var stand = encodeStand(power.getStandInstance().orElseThrow());
        // A Stand on loan cannot be taken: ask that before anything of its user's ends for it.
        if (stand.isEmpty() || power.temporaryLoanId() != null) {
            return false;
        }
        // While it runs, D4C refuses every loss of the Stand.
        CorpseMiracles.endLoveTrain(target.user());
        var progression = StandProgression.peek(power, row.key().standId());
        var snapshot = new Write(row, slot, resolve, 0, stand, progression);
        StandPower authorPower = StandSlots.basePower(author);
        var actor = authorPower == null ? null : authorPower.getSummonedStandEntity();
        var context = new TransitionContext(Operation.STAND_ERASE.id(), actor == null ? author : actor);
        try {
            var extracted = StandPowerTransitions.extract(power, row.key().standId(), context);
            if (!extracted.applied() || power.getStandInstance().isPresent()) {
                return false;
            }
            var removed = extracted.previous().flatMap(StandOverwrites::encodeStand).orElseThrow();
            snapshot = new Write(row, slot, resolve, 0, Optional.of(removed), progression);
            if (target.user() instanceof ServerPlayer player) {
                StandUniquenessApi.reserve(player, row.key().standId(), reservationKey(row));
            }
        } catch (RuntimeException failure) {
            if (power.getStandInstance().isPresent() || insertSnapshot(power, snapshot)) {
                StandUniquenessApi.release(author.server, row.key().userId(), reservationKey(row));
                LogUtils.getLogger().warn("Rolled back TWOH Stand erasure {}.", row.id(), failure);
                return false;
            }
            // The permitted insertion was refused. Keep the original snapshot available to restore_truth.
            LogUtils.getLogger().error("Could not roll back TWOH Stand erasure {}. Its restore row was retained.",
                    row.id(), failure);
        }
        data.put(new Stored(snapshot, Optional.empty()));
        return true;
    }

    private static Optional<CompoundTag> encodeStand(StandInstance stand) {
        return StandInstance.CODEC.encodeStart(NbtOps.INSTANCE, stand).result()
                .filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast);
    }

    private static String reservationKey(Row row) {
        return TheWorldOverHeavenAddon.MOD_ID + ":" + row.id();
    }

    public static List<Row> authored(ServerPlayer author) {
        return StandOverwriteRecords.get(author.server).forAuthor(author.getUUID()).stream().map(Stored::row)
                .sorted(Comparator.comparing(Row::id)).toList();
    }

    public static List<Row> records(LivingEntity user) {
        return user.level() instanceof ServerLevel level
                ? StandOverwriteRecords.get(level.getServer()).forUser(user.getUUID()).stream().map(Stored::row)
                        .sorted(Comparator.comparing(Row::id)).toList()
                : List.of();
    }

    public static Code canRestore(ServerPlayer author, UUID id) {
        return checkRestore(author, StandOverwriteRecords.get(author.server).find(id));
    }

    private static Code checkRestore(ServerPlayer author, @Nullable Stored stored) {
        if (!TwohConfig.enabled()) {
            return Code.DISABLED;
        }
        if (stored == null) {
            return Code.TARGET_LOST;
        }
        if (!stored.row().author().equals(author.getUUID()) || !TheWorldOverHeavenAddon.isTwoh(author)) {
            return Code.NO_PERMISSION;
        }
        LivingEntity user = loadedUser(author.server, stored.row());
        return user == null || !user.isAlive() ? Code.OFFLINE : checkReturn(user, stored);
    }

    private static Code checkReturn(LivingEntity user, Stored stored) {
        if (stored.row().operation() == Operation.STAND_ERASE) {
            if (StandSlots.powers(user).stream().anyMatch(power -> power.getStandInstance().isPresent())) {
                return Code.LIMIT_REACHED;
            }
            if (StandSlots.power(user, stored.write().slot()) == null) {
                return Code.TARGET_LOST;
            }
        }
        return Code.OK;
    }

    /** Only the record author can restore an erased Stand, after normal runtime authorization. */
    public static boolean restore(ServerPlayer author, UUID id) {
        var data = StandOverwriteRecords.get(author.server);
        var stored = data.find(id);
        if (checkRestore(author, stored) != Code.OK) {
            return false;
        }
        LivingEntity user = loadedUser(author.server, stored.row());
        if (user == null || !restore(data, stored, user)) return false;
        TwohRewindJournal.recordTouched(author.server, user.getUUID());
        return true;
    }

    @Nullable
    public static Row row(MinecraftServer server, UUID id) {
        var stored = StandOverwriteRecords.get(server).find(id);
        return stored == null ? null : stored.row();
    }

    /**
     * By the record alone: no mark and no reach, and its author may be offline. A seal is only a record, so it ends without
     * its Stand user.
     */
    public static Code restoreListed(MinecraftServer server, UUID id) {
        var data = StandOverwriteRecords.get(server);
        var stored = data.find(id);
        if (stored == null) return Code.TARGET_LOST;
        LivingEntity user = loadedUser(server, stored.row());
        if (stored.row().operation() != Operation.SEAL_ALL) {
            if (user == null || !user.isAlive()) return Code.OFFLINE;
            Code status = checkReturn(user, stored);
            if (status != Code.OK) return status;
        }
        if (!restore(data, stored, user)) return Code.NO_PERMISSION;
        TwohRewindJournal.recordTouched(server, stored.row().key().userId());
        return Code.OK;
    }

    public static List<TwohOperatorOverwrites.Row> operatorRows(TwohOperatorOverwrites.Query query) {
        var data = StandOverwriteRecords.get(query.server());
        return data.writes().stream().map(Stored::row)
                .filter(row -> !data.isGone(row.key().userId()) && query.asks(row.author(), loadedUser(query.server(), row)))
                .map(row -> new TwohOperatorOverwrites.Row(row.id(), row.operation().id(), row.targetName(), row.author(), row.created(),
                        Set.of(row.key().userId()))).toList();
    }

    /** An operator's undo, whoever wrote it. */
    public static Outcome revoke(MinecraftServer server, UUID id) {
        if (row(server, id) == null) return Outcome.MISSING;
        return switch (restoreListed(server, id)) {
            case OK -> Outcome.DONE;
            case OFFLINE -> Outcome.AWAY;
            default -> Outcome.REFUSED;
        };
    }

    /** Whoever the rewind left alone keeps his Stand as it is, and an erased one stays kept here and reserved for him. */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        var before = StandOverwriteRecords.get(server);
        return left -> {
            var now = StandOverwriteRecords.get(server);
            if (now == before) return;
            for (Stored marked : now.writes()) {
                Row row = marked.row();
                if (!left.being(row.key().userId())) continue;
                now.drop(marked);
                if (row.operation() == Operation.STAND_ERASE && before.find(row.id()) == null) {
                    StandUniquenessApi.release(server, row.key().userId(), reservationKey(row));
                }
            }
            for (Stored present : before.writes()) {
                Row row = present.row();
                if (!left.being(row.key().userId())) continue;
                now.put(present);
                now.setGone(row.key().userId(), before.isGone(row.key().userId()));
                ServerPlayer user = server.getPlayerList().getPlayer(row.key().userId());
                if (row.operation() == Operation.STAND_ERASE && user != null) {
                    StandUniquenessApi.reserve(user, row.key().standId(), reservationKey(row));
                }
            }
            now.follow(before);
        };
    }

    /** @param user may be null for a seal */
    private static boolean restore(StandOverwriteRecords data, Stored stored, @Nullable LivingEntity user) {
        Row row = stored.row();
        Write write = stored.write();
        switch (row.operation()) {
            case STAND_ERASE -> {
                StandPower power = StandSlots.power(user, write.slot());
                if (power == null || !insertSnapshot(power, write)) {
                    return false;
                }
                StandUniquenessApi.release(((ServerLevel) user.level()).getServer(), user.getUUID(), reservationKey(row));
            }
            case STAND_AWAKENING -> {
                int restored = stored.coveredPermanent().map(Write::writtenLevel).orElse(write.previousLevel());
                Target target = target(user, row.key().standId());
                if (target == null) {
                    var erased = data.current(row.key(), Operation.STAND_ERASE);
                    if (erased == null) {
                        return false;
                    }
                    Write snapshot = erased.write();
                    data.put(new Stored(new Write(snapshot.row(), snapshot.slot(), restored, snapshot.writtenLevel(),
                            snapshot.stand(), snapshot.progression()), Optional.empty()));
                } else if (target.power().getResolveLevel() != restored) {
                    target.power().setResolveLevel(restored);
                }
            }
            case SEAL_ALL -> {}
        }
        data.remove(stored);
        stored.coveredPermanent().ifPresent(previous -> data.put(new Stored(previous, Optional.empty())));
        return true;
    }

    private static boolean insertSnapshot(StandPower power, Write write) {
        Optional<StandInstance> replacement = write.stand()
                .flatMap(tag -> StandInstance.CODEC.parse(NbtOps.INSTANCE, tag).result())
                .filter(StandInstance::standExists);
        if (replacement.isEmpty()) {
            return false;
        }
        var result = StandPowerTransitions.insert(power, replacement.get(), new TransitionContext(RESTORE, null));
        if (!result.applied() || !standsFor(power, write.row().key().standId())) {
            return false;
        }
        write.progression().ifPresent(snapshot -> StandProgression.raiseTo(power, write.row().key().standId(), snapshot));
        if (power.getResolveLevel() != write.previousLevel()) {
            power.setResolveLevel(write.previousLevel());
        }
        return true;
    }

    /** Called for the zeroing user only. Blocking rows stay in force, and so do those he may not undo. */
    public static Map<UUID, Integer> restoreSelfRecords(ServerPlayer user) {
        var restored = new HashMap<>(StandOverwriteMarks.zeroOwnMarks(user));
        var data = StandOverwriteRecords.get(user.server);
        for (var stored : data.forUser(user.getUUID())) {
            var current = stored;
            while (current != null && ZeroingContest.mayTakeBack(user, current.row().author())
                    && reversibleByZeroing(current.row(), user) && restore(data, current, user)) {
                Row row = current.row();
                restored.merge(row.author(), 1, Integer::sum);
                current = data.current(row.key(), row.operation());
            }
        }
        return Map.copyOf(restored);
    }

    private static boolean reversibleByZeroing(Row row, ServerPlayer user) {
        return switch (row.operation()) {
            case STAND_ERASE -> false;
            case STAND_AWAKENING -> true;
            case SEAL_ALL -> !hasRegisteredZeroing(user, row.key().standId());
        };
    }

    private static boolean hasRegisteredZeroing(LivingEntity user, ResourceLocation standId) {
        Target current = target(user, standId);
        if (current != null) {
            return current.power().getMoveset().abilities.keySet().stream()
                    .anyMatch(name -> ZeroingAbilities.isRegistered(standId, name));
        }
        StandType type = StandType.fromId(standId);
        return type != null && type.getBaseMoveset().abilities.keySet().stream()
                .anyMatch(name -> ZeroingAbilities.isRegistered(standId, name));
    }

    /** Uses the exact registered Stand and moveset ability. Erasure is checked even with no current Stand. */
    public static boolean isZeroingSealed(LivingEntity user) {
        if (!enforcing() || !(user.level() instanceof ServerLevel level)) {
            return false;
        }
        var data = StandOverwriteRecords.get(level.getServer());
        if (data.forUser(user.getUUID()).stream().anyMatch(stored -> stored.row().operation() == Operation.STAND_ERASE
                && active(stored.row(), user, level.getServer()) && !HostileWrites.liftsSeal(stored.row().author(), user)
                && hasRegisteredZeroing(user, stored.row().key().standId()))) {
            return true;
        }
        return StandSlots.powers(user).stream().filter(StandPower::hasPower)
                .anyMatch(power -> power.getMoveset().abilities.values().stream()
                        .anyMatch(ability -> isZeroingSealed(power, ability)));
    }

    /** Native admission for the ability on the supplied Stand slot. */
    public static boolean isZeroingSealed(StandPower power, Ability ability) {
        LivingEntity user = power.getUser();
        if (!enforcing() || !(user.level() instanceof ServerLevel level) || !registeredZeroing(ability)) {
            return false;
        }
        var id = ability.getAbilityId();
        if (power.hasPower() && (!power.getPowerType().getId().equals(id.powerTypeId())
                || power.getMoveset().getAbility(id.nameInMoveset()) != ability)) {
            return false;
        }
        var server = level.getServer();
        var erased = StandOverwriteRecords.get(server).current(new Key(user.getUUID(), id.powerTypeId()), Operation.STAND_ERASE);
        return erased != null && active(erased.row(), user, server) && !HostileWrites.liftsSeal(erased.row().author(), user)
                || power.hasPower() && (sealedBy(user, power, ability) || OverwriteStates.records(user).stream()
                        .anyMatch(record -> live(record, server) && existingRefuses(record, ability)
                                && !HostileWrites.liftsSeal(record.author(), user)));
    }

    /** Lets the living self-restore path keep only the records that block the actual registered zeroing. */
    public static boolean isZeroingBlockingRecord(LivingEntity user, StateRecord record) {
        if (!enforcing() || !(user.level() instanceof ServerLevel level) || !live(record, level.getServer())) {
            return false;
        }
        return StandSlots.powers(user).stream().filter(StandPower::hasPower)
                .flatMap(power -> power.getMoveset().abilities.values().stream())
                .anyMatch(ability -> registeredZeroing(ability) && existingRefuses(record, ability));
    }

    private static boolean existingRefuses(StateRecord record, Ability ability) {
        return record.handler() == Handler.WILL_FORBID && record.option().equals("stand")
                || StandNegation.matchesSingleSeal(record, ability)
                || GER_STAND.equals(ability.getAbilityId().powerTypeId())
                && (record.operation().equals(Operation.SEAL_ALL.id()) || record.handler() == Handler.SEAL_ABILITY
                        && record.option().equals(ability.getAbilityId().nameInMoveset()));
    }

    private static boolean registeredZeroing(Ability ability) {
        var id = ability.getAbilityId();
        return id.powerTypeId() != null && ZeroingAbilities.isRegistered(id.powerTypeId(), id.nameInMoveset());
    }

    /** Full-seal-only check for both ordinary and non-interrupting native actions. */
    public static boolean sealedBy(LivingEntity user, StandPower power, Ability ability) {
        if (!enforcing() || power.getUser() != user || !power.hasPower()
                || !(user.level() instanceof ServerLevel level)) {
            return false;
        }
        var id = ability.getAbilityId();
        String name = id.nameInMoveset();
        if (!power.getPowerType().getId().equals(id.powerTypeId())
                || power.getMoveset().getAbility(id.nameInMoveset()) != ability) {
            return false;
        }
        var data = StandOverwriteRecords.get(level.getServer());
        Key key = new Key(user.getUUID(), id.powerTypeId());
        var seal = data.current(key, Operation.SEAL_ALL);
        return seal != null && active(seal.row(), user, level.getServer())
                && !HostileWrites.liftsSeal(seal.row().author(), user) && !isBasicBind(name)
                && (registeredZeroing(ability) || isHotbarSkill(power, ability));
    }

    private static boolean isBasicBind(String name) {
        return name.equals("punch") || name.equals("barrage") || name.equals("heavy_punch") || name.equals("guard");
    }

    static boolean isHotbarSkill(StandPower power, Ability ability) {
        String name = ability.getAbilityId().nameInMoveset();
        StandType type = power.getPowerType();
        // The current moveset can end on a keybind-only scheme. The core's default template merges all schemes.
        return HOTBAR_SKILLS.computeIfAbsent(type.getBaseMoveset(), moveset ->
                type.makeDefaultControlSchemeTemplate().groups.values().stream()
                        .flatMap(group -> group.hotbars.stream()).flatMap(hotbar -> hotbar.slots.stream())
                        .flatMap(slot -> slot.values().stream()).flatMap(methods -> methods.values().stream())
                        .collect(Collectors.toUnmodifiableSet())).contains(name);
    }

    private static boolean enforcing() {
        return TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing();
    }

    private static long gameTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    private static boolean live(StateRecord record, MinecraftServer server) {
        return record.expiresGameTime() == 0 || gameTime(server) < record.expiresGameTime();
    }

    private static boolean active(Row row, @Nullable LivingEntity user, MinecraftServer server) {
        return (row.expires() == 0 || gameTime(server) < row.expires())
                && (row.realmBinding().isEmpty() || user != null && TwohRealm.isInSession(user, row.realmBinding().get()));
    }

    private static void onTick(ServerTickEvent.Post event) {
        refresh(event.getServer());
    }

    static void refresh(MinecraftServer server) {
        var data = StandOverwriteRecords.get(server);
        int autoEnd = TwohConfig.playerStateAutoEndSeconds();
        long now = gameTime(server);
        for (var stored : data.ticking(autoEnd > 0)) {
            Row row = stored.row();
            if (row.operation() == Operation.STAND_ERASE) {
                continue;
            }
            boolean autoEndDue = autoEnd > 0 && !row.author().equals(row.key().userId())
                    && now - row.created() >= 20L * autoEnd;
            if (row.operation() == Operation.SEAL_ALL && row.realmBinding().isEmpty() && !autoEndDue
                    && (row.expires() == 0 || now < row.expires())) {
                continue;
            }
            LivingEntity user = loadedUser(server, row);
            if (user == null && row.realmBinding().isPresent() && TwohRealm.isSessionLive(server, row.realmBinding().get())) {
                continue;
            }
            boolean autoEndPlayer = user instanceof ServerPlayer && autoEndDue;
            if (!active(row, user, server) || autoEndPlayer) {
                if (user != null && restore(data, stored, user)) {
                    notifyAuthor(server, row, null);
                } else if (user == null && row.operation() == Operation.SEAL_ALL) {
                    data.remove(stored);
                    stored.coveredPermanent().ifPresent(previous -> data.put(new Stored(previous, Optional.empty())));
                    notifyAuthor(server, row, null);
                }
            } else if (user != null && enforcing() && row.operation() == Operation.STAND_AWAKENING) {
                Target target = target(user, row.key().standId());
                if (target != null && target.power().getResolveLevel() != stored.write().writtenLevel()) {
                    target.power().setResolveLevel(stored.write().writtenLevel());
                }
            }
        }
    }

    private static void notifyAuthor(MinecraftServer server, Row row, @Nullable UUID except) {
        if (!row.author().equals(except)) {
            ServerPlayer author = server.getPlayerList().getPlayer(row.author());
            if (author != null) {
                sync.accept(author);
            }
        }
    }

    @Nullable
    public static LivingEntity loadedUser(MinecraftServer server, Row row) {
        ServerPlayer player = server.getPlayerList().getPlayer(row.key().userId());
        if (player != null) {
            return player;
        }
        ServerLevel dimension = server.getLevel(ResourceKey.create(Registries.DIMENSION, row.dimension()));
        if (dimension != null && dimension.getEntity(row.key().userId()) instanceof LivingEntity body) {
            return body;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level != dimension && level.getEntity(row.key().userId()) instanceof LivingEntity body) {
                return body;
            }
        }
        return null;
    }
}
