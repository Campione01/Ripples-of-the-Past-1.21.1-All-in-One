package rotp.addons.twoh.overwrite;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import javax.annotation.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

public final class OverwriteStates {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<List<StateRecord>>> STATES = ATTACHMENTS.register("overwrites",
            () -> AttachmentType.<List<StateRecord>>builder(() -> List.of())
                    .serialize(StateRecord.CODEC.listOf(), records -> !records.isEmpty())
                    .copyHandler((records, holder, registries) -> List.copyOf(records))
                    .build());
    private static final Supplier<AttachmentType<Long>> STAND_RECALL_UNTIL = ATTACHMENTS.register("stand_recall_until",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build());

    private OverwriteStates() {}

    public static void registerAttachments(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    static void registerEvents(IEventBus gameBus) {
        gameBus.addListener(EventPriority.LOWEST, OverwriteStates::onJoin);
        gameBus.addListener(OverwriteStates::onLeave);
        gameBus.addListener(OverwriteStates::onPlayerClone);
        gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> endRealmStates(event.getEntity(), null));
        IndividualTimeOverwrite.register(gameBus);
    }

    public record ModifierSpec(ResourceLocation attribute, String operation, double amount) {
        private static final Codec<ModifierSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("attribute").forGetter(ModifierSpec::attribute),
                Codec.STRING.fieldOf("operation").forGetter(ModifierSpec::operation),
                Codec.DOUBLE.fieldOf("amount").forGetter(ModifierSpec::amount)
        ).apply(instance, ModifierSpec::new));
    }

    public record StateRecord(UUID id, UUID author, String authorName, ResourceLocation operation, Handler handler,
                              String option, double magnitude, UUID target, long createdGameTime, long soulsPaid,
                              boolean hostile, List<ModifierSpec> modifiers, long expiresGameTime, double effectValue,
                              @Nullable RealmBinding realm, @Nullable CompoundTag corpseData) {
        private static final Codec<Handler> HANDLER_CODEC = Codec.STRING.xmap(
                value -> Handler.valueOf(value.toUpperCase(Locale.ROOT)), OverwriteOperationDefinition::key);
        private static final MapCodec<StateRecord> BASE_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(StateRecord::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(StateRecord::author),
                Codec.STRING.fieldOf("author_name").forGetter(StateRecord::authorName),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(StateRecord::operation),
                HANDLER_CODEC.fieldOf("handler").forGetter(StateRecord::handler),
                Codec.STRING.fieldOf("option").forGetter(StateRecord::option),
                Codec.DOUBLE.fieldOf("magnitude").forGetter(StateRecord::magnitude),
                UUIDUtil.CODEC.fieldOf("target").forGetter(StateRecord::target),
                Codec.LONG.fieldOf("created_game_time").forGetter(StateRecord::createdGameTime),
                Codec.LONG.fieldOf("souls_paid").forGetter(StateRecord::soulsPaid),
                Codec.BOOL.fieldOf("hostile").forGetter(StateRecord::hostile),
                ModifierSpec.CODEC.listOf().fieldOf("modifiers").forGetter(StateRecord::modifiers),
                Codec.LONG.optionalFieldOf("expires_game_time", 0L).forGetter(StateRecord::expiresGameTime),
                Codec.DOUBLE.optionalFieldOf("effect_value", 0.0).forGetter(StateRecord::effectValue)
        ).apply(instance, StateRecord::new));

        private static final Codec<RealmBinding> BINDING_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("session").forGetter(RealmBinding::session),
                BASE_CODEC.codec().optionalFieldOf("previous").forGetter(binding -> Optional.ofNullable(binding.previous()))
        ).apply(instance, (session, prior) -> new RealmBinding(session, prior.orElse(null))));

        static final Codec<StateRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BASE_CODEC.forGetter(record -> record),
                BINDING_CODEC.optionalFieldOf("realm_binding").forGetter(record -> Optional.ofNullable(record.realm())),
                CompoundTag.CODEC.optionalFieldOf("corpse_data").forGetter(record -> Optional.ofNullable(record.corpseData()))
        ).apply(instance, (base, realm, corpse) -> base.withData(realm.orElse(null), corpse.orElse(null))));

        public StateRecord {
            modifiers = List.copyOf(modifiers);
        }

        public StateRecord(UUID id, UUID author, String authorName, ResourceLocation operation, Handler handler,
                           String option, double magnitude, UUID target, long createdGameTime, long soulsPaid,
                           boolean hostile, List<ModifierSpec> modifiers, long expiresGameTime, double effectValue,
                           @Nullable RealmBinding realm) {
            this(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime, soulsPaid,
                    hostile, modifiers, expiresGameTime, effectValue, realm, null);
        }

        public StateRecord(UUID id, UUID author, String authorName, ResourceLocation operation, Handler handler,
                           String option, double magnitude, UUID target, long createdGameTime, long soulsPaid,
                           boolean hostile, List<ModifierSpec> modifiers, long expiresGameTime, double effectValue) {
            this(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime, soulsPaid,
                    hostile, modifiers, expiresGameTime, effectValue, null, null);
        }

        public StateRecord(UUID id, UUID author, String authorName, ResourceLocation operation, Handler handler,
                           String option, double magnitude, UUID target, long createdGameTime, long soulsPaid,
                           boolean hostile, List<ModifierSpec> modifiers) {
            this(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime, soulsPaid,
                    hostile, modifiers, 0, 0);
        }

        private StateRecord withData(@Nullable RealmBinding binding, @Nullable CompoundTag corpse) {
            return new StateRecord(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime,
                    soulsPaid, hostile, modifiers, expiresGameTime, effectValue, binding, corpse);
        }
    }

    public record RealmBinding(UUID session, @Nullable StateRecord previous) {}

    public record AuthoredRecord(UUID id, UUID author, ResourceLocation operation, UUID target, Component description,
                                 ResourceLocation dimension, BlockPos position) {
        private static final Codec<AuthoredRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(AuthoredRecord::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(AuthoredRecord::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(AuthoredRecord::operation),
                UUIDUtil.CODEC.fieldOf("target").forGetter(AuthoredRecord::target),
                ComponentSerialization.CODEC.fieldOf("description").forGetter(AuthoredRecord::description),
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(AuthoredRecord::dimension),
                BlockPos.CODEC.fieldOf("position").forGetter(AuthoredRecord::position)
        ).apply(instance, AuthoredRecord::new));
    }

    public static List<StateRecord> records(LivingEntity target) {
        return records((Entity) target);
    }

    public static List<StateRecord> records(Entity target) {
        return target.getExistingData(STATES).orElseGet(List::of);
    }

    @Nullable
    public static StateRecord find(LivingEntity target, UUID id) {
        return find((Entity) target, id);
    }

    @Nullable
    public static StateRecord find(Entity target, UUID id) {
        return records(target).stream().filter(record -> record.id().equals(id)).findFirst().orElse(null);
    }

    public static List<AuthoredRecord> authored(ServerPlayer author) {
        return authored(author.serverLevel().getServer(), author.getUUID());
    }

    public static List<AuthoredRecord> authored(MinecraftServer server, UUID author) {
        return Ledger.get(server).ofAuthor(author).stream().map(row -> {
            Entity target = loadedEntityTarget(server, row);
            return target == null ? row : at(row, target);
        }).sorted(Comparator.comparing(AuthoredRecord::id)).toList();
    }

    static long authoredCount(ServerPlayer author, ResourceLocation operation) {
        return Ledger.get(author.serverLevel()).ofAuthor(author.getUUID()).stream()
                .filter(row -> row.operation().equals(operation)).count();
    }

    static void lockStandRecall(LivingEntity target, long durationTicks) {
        if (target.level() instanceof ServerLevel level && durationTicks > 0) {
            long previous = target.getExistingData(STAND_RECALL_UNTIL).orElse(0L);
            target.setData(STAND_RECALL_UNTIL, Math.max(previous, gameTime(level) + durationTicks));
        }
    }

    static boolean standRecallLocked(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) {
            return false;
        }
        long until = target.getExistingData(STAND_RECALL_UNTIL).orElse(0L);
        if (until == 0 || gameTime(level) < until) {
            return until != 0;
        }
        target.removeData(STAND_RECALL_UNTIL);
        return false;
    }

    @Nullable
    public static LivingEntity loadedTarget(MinecraftServer server, AuthoredRecord record) {
        Entity entity = loadedEntityTarget(server, record);
        return entity instanceof LivingEntity living ? living : null;
    }

    @Nullable
    public static Entity loadedEntityTarget(MinecraftServer server, AuthoredRecord record) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, record.dimension()));
        return level == null ? null : level.getEntity(record.target());
    }

    public static int perTargetLimit(ServerPlayer author) {
        int limit = TwohConfig.maxOverwritesPerTarget();
        if (limit == TwohConfig.UNLIMITED) {
            return limit;
        }
        double scaled = TwohCorpsePower.of(author).scaled(limit, 0.5);
        return (int) Math.min(Integer.MAX_VALUE, Math.floor(scaled));
    }

    public static boolean authorLimitReached(ServerPlayer author) {
        return authorLimitReached(author, 0);
    }

    /** The caller supplies any other record kinds covered by its quota. */
    public static boolean authorLimitReached(ServerPlayer author, long additionalRecords) {
        int limit = TwohConfig.maxOverwritesPerAuthor();
        return limit >= 0 && TwohConfig.limitReached(
                additionalRecords + Ledger.get(author.serverLevel()).ofAuthor(author.getUUID()).size(), limit);
    }

    public static boolean canWrite(ServerPlayer author, LivingEntity target, ResourceLocation operation) {
        return canWrite(author, target, operation, null, "");
    }

    public static boolean canWrite(ServerPlayer author, LivingEntity target, ResourceLocation operation,
                                   @Nullable Handler handler, String option) {
        return canWrite(author, (Entity) target, operation, handler, option);
    }

    public static boolean canWrite(ServerPlayer author, Entity target, ResourceLocation operation,
                                    @Nullable Handler handler, String option) {
        List<StateRecord> records = records(target);
        StateRecord previous = forOperation(records, operation, handler, option);
        return hasCapacity(author, records.size(), previous);
    }

    private static boolean hasCapacity(ServerPlayer author, int recordCount, @Nullable StateRecord previous) {
        if (previous == null && TwohConfig.limitReached(recordCount, perTargetLimit(author))) {
            return false;
        }
        return (previous != null && previous.author().equals(author.getUUID())) || !authorLimitReached(author);
    }

    static boolean write(ServerPlayer author, LivingEntity target, ResourceLocation operation, Handler handler,
                         String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers) {
        return write(author, target, operation, handler, option, magnitude, soulsPaid, hostile, modifiers, 0, 0);
    }

    static boolean write(ServerPlayer author, LivingEntity target, ResourceLocation operation, Handler handler,
                         String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers,
                         long durationTicks, double effectValue) {
        return write(author, target, operation, handler, option, magnitude, soulsPaid, hostile, modifiers,
                durationTicks, effectValue, null);
    }

    static boolean write(ServerPlayer author, LivingEntity target, ResourceLocation operation, Handler handler,
                         String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers,
                         long durationTicks, double effectValue, @Nullable UUID session) {
        return writeEntity(author, target, operation, handler, option, magnitude, soulsPaid, hostile, modifiers,
                durationTicks, effectValue, session);
    }

    static boolean writeEntity(ServerPlayer author, Entity target, ResourceLocation operation, Handler handler,
            String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers,
            long durationTicks, double effectValue, @Nullable UUID session) {
        return writeEntity(author, target, operation, handler, option, magnitude, soulsPaid, hostile, modifiers,
                durationTicks, effectValue, session, null);
    }

    static boolean writeCorpse(ServerPlayer author, ResourceLocation operation, String option, long soulsPaid,
            long durationTicks, Function<UUID, CompoundTag> apply) {
        return writeEntity(author, author, operation, Handler.CORPSE_INTERVENTION, option, 0, soulsPaid, false,
                List.of(), durationTicks, 0, null, apply);
    }

    private static boolean writeEntity(ServerPlayer author, Entity target, ResourceLocation operation, Handler handler,
            String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers,
            long durationTicks, double effectValue, @Nullable UUID session,
            @Nullable Function<UUID, CompoundTag> corpseChange) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || soulsPaid < 0
                || (handler == Handler.CORPSE_INTERVENTION) != (corpseChange != null)
                || !(target instanceof LivingEntity) && handler != Handler.INDIVIDUAL_TIME) {
            return false;
        }
        List<StateRecord> current = records(target);
        StateRecord previous = forOperation(current, operation, handler, option);
        if (!hasCapacity(author, current.size(), previous)) {
            return false;
        }
        StateRecord previousPermanent = previous == null || previous.realm() == null ? previous : previous.realm().previous();
        var binding = session == null ? null : new RealmBinding(session, previousPermanent);
        long now = gameTime(level);
        StateRecord next = new StateRecord(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(),
                operation, handler, option, magnitude, target.getUUID(), now, soulsPaid, hostile, modifiers,
                durationTicks == 0 ? 0 : now + durationTicks, effectValue, binding, null);
        if (corpseChange != null) {
            CompoundTag custody = corpseChange.apply(next.id());
            if (custody == null) return false;
            next = next.withData(binding, custody);
        }
        List<StateRecord> updated = new ArrayList<>(current);
        updated.remove(previous);
        updated.add(next);
        if (target instanceof LivingEntity living && handler != Handler.INDIVIDUAL_TIME && corpseChange == null) {
            if (!BodyScaleOverwrite.prepareWrite(living, next) || !LivingOverwriteHandlers.prepareLease(living, next, author)) {
                return false;
            }
            if (!LivingOverwriteHandlers.changeEffects(living, current, updated, author)) {
                LivingOverwriteHandlers.releaseLease(living, next.id());
                return false;
            }
        }

        Ledger ledger = Ledger.get(level.getServer());
        setRecords(target, updated);
        if (previous != null) {
            ledger.remove(previous.id());
            if (previous.handler() == Handler.CORPSE_INTERVENTION && target instanceof ServerPlayer owner) {
                CorpseInterventions.forget(owner, previous);
            } else if (target instanceof LivingEntity living && previous.handler() != Handler.INDIVIDUAL_TIME) {
                LivingOverwriteHandlers.detach(living, previous);
            }
        }
        ledger.put(at(next, target));
        if (handler == Handler.INDIVIDUAL_TIME) {
            IndividualTimeOverwrite.changed(target);
        } else if (target instanceof LivingEntity living && corpseChange == null) {
            LivingOverwriteHandlers.attach(living, next);
            if (handler != Handler.ATTR_SET) LivingOverwriteHandlers.clampHealth(living);
        }
        return true;
    }

    public static boolean restore(LivingEntity target, UUID id) {
        return restore((Entity) target, id);
    }

    public static boolean restore(Entity target, UUID id) {
        if (!(target.level() instanceof ServerLevel level)) {
            return false;
        }
        List<StateRecord> current = records(target);
        StateRecord old = find(target, id);
        if (old == null) {
            return false;
        }
        boolean corpse = old.handler() == Handler.CORPSE_INTERVENTION;
        if (corpse && (!(target instanceof ServerPlayer owner) || !CorpseInterventions.revert(owner, old))) {
            return false;
        }
        List<StateRecord> updated = new ArrayList<>(current);
        updated.remove(old);
        StateRecord previous = old.realm() == null ? null : old.realm().previous();
        if (previous != null && active(target, previous)) {
            updated.add(previous);
        } else {
            previous = null;
        }
        if (!corpse && target instanceof LivingEntity living && old.handler() != Handler.INDIVIDUAL_TIME
                && !LivingOverwriteHandlers.changeEffects(living, current, updated, null)) {
            return false;
        }
        setRecords(target, updated);
        var ledger = Ledger.get(level.getServer());
        ledger.remove(old.id());
        if (previous != null) {
            ledger.put(at(previous, target));
        }
        if (old.handler() == Handler.INDIVIDUAL_TIME) {
            IndividualTimeOverwrite.changed(target);
        } else if (!corpse && target instanceof LivingEntity living) {
            LivingOverwriteHandlers.detach(living, old);
            if (previous != null) LivingOverwriteHandlers.attach(living, previous);
            if (old.handler() != Handler.ATTR_SET) LivingOverwriteHandlers.clampHealth(living);
        }
        return true;
    }

    public static boolean restore(MinecraftServer server, UUID id) {
        AuthoredRecord record = Ledger.get(server).byId.get(id);
        Entity target = record == null ? null : loadedEntityTarget(server, record);
        return target != null && restore(target, id);
    }

    /** Snapshots of dead entities may contain only the permanent writes under temporary realm states. */
    public static @Nullable Tag permanentSnapshot(Tag stored) {
        if (!(stored instanceof ListTag rows)) return stored;
        ListTag permanent = new ListTag();
        for (Tag row : rows) {
            if (row instanceof CompoundTag record && record.contains("realm_binding", Tag.TAG_COMPOUND)) {
                var binding = record.getCompound("realm_binding");
                if (binding.contains("previous", Tag.TAG_COMPOUND)) {
                    permanent.add(binding.getCompound("previous").copy());
                }
            } else {
                permanent.add(row.copy());
            }
        }
        return permanent.isEmpty() ? null : permanent;
    }

    public static void endRealmStates(LivingEntity target, @Nullable UUID session) {
        endRealmStates((Entity) target, session);
    }

    public static void endRealmStates(Entity target, @Nullable UUID session) {
        for (var record : records(target)) {
            if (record.realm() != null && (session == null || session.equals(record.realm().session()))) {
                restore(target, record.id());
            }
        }
    }

    static void expireRealmStates(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        for (var record : records(target)) {
            if (record.realm() != null && (!TwohRealm.isSessionLive(level.getServer(), record.realm().session())
                    || !TwohRealm.isInSession(target, record.realm().session()))) {
                restore(target, record.id());
            }
        }
    }

    private static void setRecords(Entity entity, List<StateRecord> records) {
        if (records.isEmpty()) {
            entity.removeData(STATES);
        }
        else {
            entity.setData(STATES, List.copyOf(records));
        }
    }

    @Nullable
    private static StateRecord forOperation(List<StateRecord> records, ResourceLocation operation,
                                            @Nullable Handler handler, String option) {
        var key = OverwriteAvailability.stateKey(operation, handler, option);
        for (StateRecord record : records) {
            if (handler == null ? record.operation().equals(operation)
                    : OverwriteAvailability.stateKey(record.operation(), record.handler(), record.option()).equals(key)) {
                return record;
            }
        }
        return null;
    }

    public static boolean active(Entity target, StateRecord record) {
        return record.expiresGameTime() == 0 || target.level() instanceof ServerLevel level
                && gameTime(level) < record.expiresGameTime();
    }

    static void expireTimedStates(LivingEntity target) {
        for (StateRecord record : records(target)) {
            if (!active(target, record)) {
                restore(target, record.id());
            }
        }
    }

    static void autoEndPlayerStates(ServerPlayer player) {
        int seconds = TwohConfig.playerStateAutoEndSeconds();
        if (seconds > 0 && LivingOverwriteHandlers.enforcing()) {
            long now = gameTime(player.serverLevel());
            for (StateRecord record : records(player)) {
                if (record.realm() == null && record.hostile() && now - record.createdGameTime() >= 20L * seconds) {
                    restore(player, record.id());
                }
            }
        }
    }

    static long gameTime(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        return (overworld == null ? level : overworld).getGameTime();
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof LivingEntity target)) {
            var records = records(entity);
            if (records.isEmpty()) return;
            var ledger = Ledger.get(level);
            ledger.reconcile(entity.getUUID(), records);
            for (StateRecord record : records) ledger.put(at(record, entity));
            IndividualTimeOverwrite.joined(entity);
            return;
        }
        List<StateRecord> records = records(target);
        Ledger ledger = Ledger.get(level);
        ledger.reconcile(target.getUUID(), records);
        expireRealmStates(target);
        expireTimedStates(target);
        if (target instanceof ServerPlayer player) {
            autoEndPlayerStates(player);
        }
        records = records(target);
        for (StateRecord record : records) {
            ledger.put(at(record, target));
            LivingOverwriteHandlers.attach(target, record);
        }
        IndividualTimeOverwrite.joined(target);
        rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.reconcile(target);
        LivingOverwriteHandlers.reapplyEffects(target);
        if (records.stream().noneMatch(record -> record.handler() == Handler.ATTR_SET)) {
            LivingOverwriteHandlers.clampHealth(target);
        }
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity target = event.getEntity();
        if (target instanceof LivingEntity living) LivingOverwriteHandlers.releaseLeases(living);
        IndividualTimeOverwrite.left(target, level);
        List<StateRecord> records = records(target);
        if (!records.isEmpty()) {
            Ledger ledger = Ledger.get(level);
            Entity.RemovalReason reason = target.getRemovalReason();
            for (StateRecord record : records) {
                if (!(target instanceof ServerPlayer) && reason != null && reason.shouldDestroy()) {
                    ledger.remove(record.id());
                }
                else {
                    ledger.put(at(record, target));
                }
            }
        }
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        List<StateRecord> old = records(event.getOriginal());
        if (TwohConfig.overwriteEndsOnDeath()) {
            setRecords(player, List.of());
            Ledger ledger = Ledger.get(player.serverLevel());
            for (var record : old) {
                ledger.remove(record.id());
                if (record.handler() == Handler.CORPSE_INTERVENTION) CorpseInterventions.forget(player, record);
            }
        }
        else {
            List<StateRecord> kept = new ArrayList<>(old.size());
            Ledger ledger = Ledger.get(player.serverLevel());
            for (var record : old) {
                if (record.realm() == null) {
                    kept.add(record);
                } else {
                    ledger.remove(record.id());
                    var previous = record.realm().previous();
                    if (previous != null && active(player, previous)) {
                        kept.add(previous);
                        ledger.put(at(previous, player));
                    }
                }
            }
            setRecords(player, kept);
        }
    }

    private static AuthoredRecord at(StateRecord record, Entity entity) {
        return new AuthoredRecord(record.id(), record.author(), record.operation(), record.target(),
                entity.getName(), entity.level().dimension().location(), entity.blockPosition());
    }

    private static AuthoredRecord at(AuthoredRecord record, Entity entity) {
        return new AuthoredRecord(record.id(), record.author(), record.operation(), record.target(),
                entity.getName(), entity.level().dimension().location(), entity.blockPosition());
    }

    static final class Ledger extends SavedData {
        static final String FILE = "rotp_twoh_authored_overwrites";
        private static final String KEY = "rotp_twoh:authored_overwrites";
        private static final Codec<List<AuthoredRecord>> CODEC = AuthoredRecord.CODEC.listOf();
        static final Factory<Ledger> FACTORY = new Factory<>(Ledger::new, Ledger::load);

        private final Map<UUID, AuthoredRecord> byId = new HashMap<>();
        private final Map<UUID, Map<UUID, AuthoredRecord>> byAuthor = new HashMap<>();
        private final Map<UUID, Map<UUID, AuthoredRecord>> byTarget = new HashMap<>();

        static Ledger get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        static Ledger get(ServerLevel level) {
            ServerLevel overworld = level.getServer().overworld();
            return (overworld == null ? level : overworld).getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        Collection<AuthoredRecord> ofAuthor(UUID author) {
            return byAuthor.getOrDefault(author, Map.of()).values();
        }

        void put(AuthoredRecord row) {
            if (!row.equals(byId.get(row.id()))) {
                add(row);
                setDirty();
            }
        }

        private void add(AuthoredRecord row) {
            AuthoredRecord previous = byId.put(row.id(), row);
            if (previous != null) {
                if (!previous.author().equals(row.author())) {
                    removeIndex(byAuthor, previous.author(), row.id());
                }
                if (!previous.target().equals(row.target())) {
                    removeIndex(byTarget, previous.target(), row.id());
                }
            }
            byAuthor.computeIfAbsent(row.author(), key -> new HashMap<>()).put(row.id(), row);
            byTarget.computeIfAbsent(row.target(), key -> new HashMap<>()).put(row.id(), row);
        }

        void remove(UUID id) {
            AuthoredRecord old = byId.remove(id);
            if (old != null) {
                removeIndex(byAuthor, old.author(), id);
                removeIndex(byTarget, old.target(), id);
                setDirty();
            }
        }

        private static void removeIndex(Map<UUID, Map<UUID, AuthoredRecord>> index, UUID key, UUID id) {
            Map<UUID, AuthoredRecord> rows = index.get(key);
            rows.remove(id);
            if (rows.isEmpty()) {
                index.remove(key);
            }
        }

        void reconcile(UUID target, List<StateRecord> present) {
            var indexed = byTarget.get(target);
            if (indexed == null) {
                return;
            }
            var presentIds = HashSet.<UUID>newHashSet(present.size());
            for (StateRecord record : present) {
                presentIds.add(record.id());
            }
            for (UUID id : List.copyOf(indexed.keySet())) {
                if (!presentIds.contains(id)) {
                    remove(id);
                }
            }
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
            Ledger ledger = new Ledger();
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            CODEC.parse(ops, tag.getList(KEY, CompoundTag.TAG_COMPOUND)).result()
                    .ifPresent(rows -> rows.forEach(ledger::add));
            return ledger;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            CODEC.encodeStart(ops, List.copyOf(byId.values())).resultOrPartial(message -> {
                throw new IllegalStateException(message);
            }).ifPresent(value -> tag.put(KEY, value));
            return tag;
        }
    }
}
