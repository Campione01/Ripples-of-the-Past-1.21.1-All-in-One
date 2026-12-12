package rotp.addons.twoh.overwrite.stand;

import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.StandNegation;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwriteRecords.Stored;
import rotp.addons.twoh.overwrite.stand.StandOverwriteRecords.Write;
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

    public record Row(UUID id, UUID author, String authorName, Key key, Operation operation,
            ResourceLocation dimension, Component targetName, long created, long paidSouls, long expires,
            Optional<UUID> realmBinding) {}

    public static void configure(BooleanSupplier allowStandOverwrite, Consumer<ServerPlayer> publishRows) {
        enabled = Objects.requireNonNull(allowStandOverwrite);
        sync = Objects.requireNonNull(publishRows);
    }

    public static void registerEvents(IEventBus bus) {
        bus.addListener(StandOverwrites::onTick);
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
        long targetCount = (long) data.userCount(target.user().getUUID()) + OverwriteStates.records(target.user()).size();
        if (previous == null && TwohConfig.limitReached(targetCount, OverwriteStates.perTargetLimit(author))) {
            return false;
        }
        return !OverwriteStates.authorLimitReached(author, data.forAuthor(author.getUUID()).size());
    }

    public static Price price(OverwriteCost cost, double base, ServerPlayer author, Target target, Operation operation,
            int level, double realmFactor, double multiplier) {
        int current = target.power().getResolveLevel();
        boolean beneficial = operation == Operation.STAND_AWAKENING && author == target.user();
        double factor = cost.livingFactor(LivingKind.STAND_USER, target.user().getMaxHealth(), beneficial);
        return switch (operation) {
            case STAND_ERASE -> cost.price(base, 1 + 0.25 * current, factor, 1, false, 1, multiplier);
            case STAND_AWAKENING -> level == current ? Price.FREE
                    : cost.price(base, Math.abs(level - current), factor, 1, false, realmFactor, multiplier);
            case SEAL_ALL -> cost.price(base, 1, factor, 1, false, realmFactor, multiplier);
        };
    }

    /** Apply only after the normal runtime has validated the target and checked payment. */
    public static boolean apply(ServerPlayer author, Target target, Operation operation, double value, long paid,
            Optional<UUID> realmBinding) {
        return apply(author, target, operation, value, paid, realmBinding,
                TwohCorpseLimits.limitsFor(author, operation.id()));
    }

    static boolean apply(ServerPlayer author, Target target, Operation operation, double value, long paid,
            Optional<UUID> realmBinding, Limits limits) {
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
        long duration = operation == Operation.SEAL_ALL && !limits.enabled("permanent")
                ? (long) limits.number("max_ticks", 0) : 0;
        boolean resisted = operation == Operation.SEAL_ALL
                && rotp.addons.twoh.overwrite.CorpseMiracles.resists(author, target.user());
        if (resisted) duration = rotp.addons.twoh.overwrite.CorpseMiracles.resistedDuration(duration);
        long expires = duration > 0 ? now + duration : 0;
        Row row = new Row(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(), target.key(), operation,
                target.user().level().dimension().location(), target.user().getDisplayName(), now, paid,
                expires, realmBinding);
        var previous = data.current(row.key(), operation);
        int current = target.power().getResolveLevel();
        int prior = previous == null ? current : previous.write().previousLevel();
        Optional<Write> covered = coverPermanent(previous, realmBinding);
        int slot = StandSlots.slotOf(target.power());
        if (operation == Operation.STAND_ERASE) {
            return erase(author, target, data, row, slot, current);
        }
        if (operation == Operation.STAND_AWAKENING) {
            target.power().setResolveLevel((int) value);
        }
        data.put(new Stored(new Write(row, slot, prior, (int) value, Optional.empty(), Optional.empty()), covered));
        if (previous != null && covered.isEmpty()) {
            notifyAuthor(author.server, previous.row(), row.author());
        }
        if (resisted) rotp.addons.twoh.overwrite.CorpseMiracles.showResistance(author, target.user());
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
        if (stand.isEmpty()) {
            return false;
        }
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
        Row row = stored.row();
        if (!row.author().equals(author.getUUID()) || !TheWorldOverHeavenAddon.isTwoh(author)) {
            return Code.NO_PERMISSION;
        }
        LivingEntity user = loadedUser(author.server, row);
        if (user == null || !user.isAlive()) {
            return Code.OFFLINE;
        }
        if (row.operation() == Operation.STAND_ERASE) {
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
        return user != null && restore(data, stored, user);
    }

    private static boolean restore(StandOverwriteRecords data, Stored stored, LivingEntity user) {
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

    /** Called for the zeroing user only. Blocking rows stay in force. */
    public static Map<UUID, Integer> restoreSelfRecords(ServerPlayer user) {
        var restored = new HashMap<>(StandOverwriteMarks.zeroOwnMarks(user));
        var data = StandOverwriteRecords.get(user.server);
        for (var stored : data.forUser(user.getUUID())) {
            var current = stored;
            while (current != null && reversibleByZeroing(current.row(), user) && restore(data, current, user)) {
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
                && active(stored.row(), user, level.getServer())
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
        return erased != null && active(erased.row(), user, server)
                || power.hasPower() && (sealedBy(user, power, ability) || OverwriteStates.records(user).stream()
                        .anyMatch(record -> live(record, server) && existingRefuses(record, ability)));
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
        return seal != null && active(seal.row(), user, level.getServer()) && !isBasicBind(name)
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
    private static LivingEntity loadedUser(MinecraftServer server, Row row) {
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
