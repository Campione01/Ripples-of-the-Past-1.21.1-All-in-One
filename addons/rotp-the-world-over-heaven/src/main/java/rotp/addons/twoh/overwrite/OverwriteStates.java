package rotp.addons.twoh.overwrite;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import javax.annotation.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohOperatorOverwrites.Query;
import rotp.addons.twoh.TwohOperatorOverwrites.Row;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.event.RewindAppliedEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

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
    static final Supplier<AttachmentType<List<TwohScaleContributor.Write>>> SCALE_WRITES =
            ATTACHMENTS.register("scale_writes", TwohScaleContributor::attachment);

    private static final String ALSO_COVERED = "also_covered";

    private OverwriteStates() {}

    public static void registerAttachments(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    static void registerEvents(IEventBus gameBus) {
        gameBus.addListener(EventPriority.LOWEST, OverwriteStates::onJoin);
        gameBus.addListener(EventPriority.LOWEST, OverwriteStates::onRewound);
        gameBus.addListener(OverwriteStates::onLeave);
        gameBus.addListener(EventPriority.LOW, OverwriteStates::onTurned);
        gameBus.addListener(OverwriteStates::onPlayerClone);
        gameBus.addListener(OverwriteStates::onRespawn);
        gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> endRealmStates(event.getEntity(), null));
        IndividualTimeOverwrite.register(gameBus);
        ExternalLedger.registerEvents(gameBus);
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
                BASE_CODEC.codec().optionalFieldOf("previous").forGetter(binding -> Optional.ofNullable(binding.previous())),
                BASE_CODEC.codec().listOf().optionalFieldOf(ALSO_COVERED, List.of()).forGetter(binding ->
                        binding.covered().stream().skip(1).toList())
        ).apply(instance, (session, first, others) -> new RealmBinding(session,
                Stream.concat(first.stream(), others.stream()).toList())));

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

        /** This record with only those of its attributes; null when none is left. For a record on attributes. */
        @Nullable
        StateRecord keep(Predicate<ResourceLocation> attributes) {
            var kept = modifiers.stream().filter(modifier -> attributes.test(modifier.attribute())).toList();
            if (kept.size() == modifiers.size()) return this;
            return kept.isEmpty() ? null : withModifiers(kept, realm == null ? null : new RealmBinding(realm.session(),
                    realm.covered().stream().map(covered -> covered.keep(attributes)).filter(Objects::nonNull).toList()));
        }

        /** This record on the creature that the game has made of its target; null when it means nothing for that one. */
        @Nullable
        private StateRecord turned(LivingEntity body) {
            boolean value = AttributeWrites.handles(handler);
            var next = value ? AttributeWrites.modifiers(body, this) : modifiers;
            if (value ? next.isEmpty() : !LivingOverwriteHandlers.standsOn(body, this)) return null;
            var binding = realm == null ? null : new RealmBinding(realm.session(),
                    realm.covered().stream().map(covered -> covered.turned(body)).filter(Objects::nonNull).toList());
            return new StateRecord(id, author, authorName, operation, handler, option, magnitude, body.getUUID(), createdGameTime,
                    soulsPaid, hostile, next, expiresGameTime, effectValue, binding, corpseData);
        }

        private StateRecord withModifiers(List<ModifierSpec> next, @Nullable RealmBinding binding) {
            return new StateRecord(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime,
                    soulsPaid, hostile, next, expiresGameTime, effectValue, binding, corpseData);
        }

        private StateRecord withData(@Nullable RealmBinding binding, @Nullable CompoundTag corpse) {
            return new StateRecord(id, author, authorName, operation, handler, option, magnitude, target, createdGameTime,
                    soulsPaid, hostile, modifiers, expiresGameTime, effectValue, binding, corpse);
        }
    }

    /**
     * A record that ends with this Heaven, and the lasting ones that come back then. They are several only under an entry
     * on several attributes. One that stands on with its other attributes keeps the same id here.
     */
    public record RealmBinding(UUID session, List<StateRecord> covered) {
        public RealmBinding {
            covered = List.copyOf(covered);
        }

        static RealmBinding over(UUID session, @Nullable StateRecord previous) {
            return new RealmBinding(session, previous == null ? List.of() : List.of(previous));
        }

        @Nullable
        public StateRecord previous() {
            return covered.isEmpty() ? null : covered.getFirst();
        }
    }

    /** {@code created} is the overworld's game time at the write. */
    public record AuthoredRecord(UUID id, UUID author, ResourceLocation operation, @Nullable UUID target, Component description,
                                 ResourceLocation dimension, BlockPos position, long created) {
        public static final Codec<AuthoredRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(AuthoredRecord::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(AuthoredRecord::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(AuthoredRecord::operation),
                UUIDUtil.CODEC.fieldOf("target").forGetter(AuthoredRecord::target),
                SavedNames.CODEC.fieldOf("description").forGetter(AuthoredRecord::description),
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(AuthoredRecord::dimension),
                BlockPos.CODEC.fieldOf("position").forGetter(AuthoredRecord::position),
                Codec.LONG.optionalFieldOf("created", 0L).forGetter(AuthoredRecord::created)
        ).apply(instance, AuthoredRecord::new));
    }

    public static List<StateRecord> records(LivingEntity target) {
        return records((Entity) target);
    }

    public static List<StateRecord> records(Entity target) {
        return target.getExistingData(STATES).orElseGet(List::of);
    }

    /** External projections are for display and restore. Never attach or enforce them as living modifiers. */
    public static List<StateRecord> visibleRecords(Entity target) {
        var local = records(target);
        if (!(target.level() instanceof ServerLevel level)) return local;
        var external = Ledger.get(level).external.visible(target.getUUID(), gameTime(level));
        if (external.isEmpty()) return local;
        var combined = new ArrayList<>(local);
        combined.addAll(external);
        return List.copyOf(combined);
    }

    public static @Nullable StateRecord visibleFind(Entity target, UUID id) {
        StateRecord local = find(target, id);
        if (local != null || !(target.level() instanceof ServerLevel level)) return local;
        return Ledger.get(level).external.visible(target.getUUID(), id, gameTime(level));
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
        if (record.target() == null) return null;
        return ExternalLedger.current(server, record.dimension(), record.target());
    }

    /** One state's row in the ledger; null once it has ended. External writes are not here. */
    public static @Nullable AuthoredRecord authoredState(MinecraftServer server, UUID id) {
        return Ledger.get(server).byId.get(id);
    }

    /** Drops the row of a state its loaded target no longer carries. */
    public static void dropEnded(MinecraftServer server, UUID id) {
        Ledger.get(server).remove(id);
    }

    public static int perTargetLimit(ServerPlayer author) {
        int limit = TwohConfig.maxOverwritesPerTarget();
        if (limit == TwohConfig.UNLIMITED) {
            return limit;
        }
        return (int) Math.min(Integer.MAX_VALUE, Math.round(TwohCorpsePower.of(author).scaled(limit, 0.5)));
    }

    /** Living, external and Stand writes share one author quota. */
    public static boolean authorLimitReached(ServerPlayer author) {
        return authorLimitReached(author, StandOverwrites.authored(author).size());
    }

    /** The caller supplies any other record kinds covered by its quota. */
    public static boolean authorLimitReached(ServerPlayer author, long additionalRecords) {
        int limit = TwohConfig.maxOverwritesPerAuthor();
        return limit >= 0 && TwohConfig.limitReached(
                additionalRecords + Ledger.get(author.serverLevel()).authorSize(author.getUUID()), limit);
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
        return hasCapacity(author, target, operation, records.size(), previous);
    }

    /**
     * His own write that already says this on the target for as long as the new one would, so that writing it again would
     * change nothing: an endless one, which a write of his Heaven's session ({@code realm}) only covers until the session
     * ends, or one of that same session.
     */
    @Nullable
    static StateRecord standing(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
            String option, double magnitude, @Nullable UUID realm) {
        StateRecord own = forOperation(records(target), definition.id(), definition.handler(), option);
        return own != null && own.author().equals(author.getUUID()) && own.option().equals(option)
                && own.magnitude() == magnitude && own.expiresGameTime() == 0
                && (own.realm() == null || own.realm().session().equals(realm))
                && !(own.hostile() && target instanceof ServerPlayer && TwohConfig.playerStateAutoEndSeconds() > 0)
                ? own : null;
    }

    /** Whether the target and the author have room for a record on these attributes. */
    static boolean canWriteAttributes(ServerPlayer author, LivingEntity target, ResourceLocation operation,
            List<ResourceLocation> attributes) {
        var records = records(target);
        // One that keeps another attribute stays beside the new one.
        var replaced = records.stream().filter(record -> AttributeWrites.handles(record.handler())
                && !record.modifiers().isEmpty() && record.keep(attribute -> !attributes.contains(attribute)) == null).toList();
        return hasCapacity(author, target, operation, records.size(), replaced.stream()
                .filter(record -> record.author().equals(author.getUUID())).findFirst()
                .orElse(replaced.isEmpty() ? null : replaced.getFirst()));
    }

    private static boolean hasCapacity(ServerPlayer author, Entity target, ResourceLocation operation,
            int recordCount, @Nullable StateRecord previous) {
        if (previous == null) {
            int limit = perTargetLimit(author);
            long standRecords = target instanceof LivingEntity living ? StandOverwrites.records(living).size() : 0;
            if (limit >= 0 && !ExternalLedger.replacesRelief(author, target, operation)
                    && TwohConfig.limitReached(recordCount + standRecords + Ledger.get(author.serverLevel()).external
                    .targetCount(target.getUUID(), gameTime(author.serverLevel())), limit)) return false;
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

    static boolean writeCorpse(ServerPlayer author, LivingEntity target, ResourceLocation operation, String option,
            long soulsPaid, long durationTicks, Function<StateRecord, CompoundTag> apply) {
        return writeEntity(author, target, operation, Handler.CORPSE_INTERVENTION, option, 0, soulsPaid, author != target,
                List.of(), durationTicks, 0, null, apply);
    }

    private static boolean writeEntity(ServerPlayer author, Entity target, ResourceLocation operation, Handler handler,
            String option, double magnitude, long soulsPaid, boolean hostile, List<ModifierSpec> modifiers,
            long durationTicks, double effectValue, @Nullable UUID session,
            @Nullable Function<StateRecord, CompoundTag> corpseChange) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || soulsPaid < 0
                || (handler == Handler.CORPSE_INTERVENTION) != (corpseChange != null)
                || !(target instanceof LivingEntity) && handler != Handler.INDIVIDUAL_TIME) {
            return false;
        }
        if (target instanceof LivingEntity living && AttributeWrites.handles(handler) && !modifiers.isEmpty()) {
            return writeAttributes(author, living, level, operation, handler, option, magnitude, soulsPaid, hostile,
                    modifiers, durationTicks, session);
        }
        List<StateRecord> current = records(target);
        StateRecord previous = forOperation(current, operation, handler, option);
        if (!hasCapacity(author, target, operation, current.size(), previous)) {
            return false;
        }
        StateRecord previousPermanent = previous == null || previous.realm() == null ? previous : previous.realm().previous();
        var binding = session == null ? null : RealmBinding.over(session, previousPermanent);
        long now = gameTime(level);
        StateRecord next = new StateRecord(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(),
                operation, handler, option, magnitude, target.getUUID(), now, soulsPaid, hostile, modifiers,
                durationTicks == 0 ? 0 : now + durationTicks, effectValue, binding, null);
        if (corpseChange != null) {
            CompoundTag custody = corpseChange.apply(next);
            if (custody == null) return false;
            next = next.withData(binding, custody);
        }
        List<StateRecord> updated = new ArrayList<>(current);
        updated.remove(previous);
        updated.add(next);
        if (target instanceof LivingEntity living && handler != Handler.INDIVIDUAL_TIME && corpseChange == null) {
            if (!LivingOverwriteHandlers.prepareLease(living, next, author)) {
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
            if (previous.handler() == Handler.CORPSE_INTERVENTION) {
                if (target instanceof ServerPlayer owner) CorpseInterventions.forget(owner, previous);
            } else if (target instanceof LivingEntity living && previous.handler() != Handler.INDIVIDUAL_TIME) {
                LivingOverwriteHandlers.detach(living, previous);
            }
        }
        ledger.put(at(next, target));
        if (corpseChange != null) ledger.external.replacedSuppression(level.getServer(), next);
        if (handler == Handler.INDIVIDUAL_TIME) {
            IndividualTimeOverwrite.changed(target);
        } else if (target instanceof LivingEntity living && corpseChange == null) {
            LivingOverwriteHandlers.attach(living, next);
            if (handler != Handler.ATTR_SET) LivingOverwriteHandlers.clampHealth(living);
        }
        return true;
    }

    /** One record for the whole write, in place of whatever stands on its attributes. */
    private static boolean writeAttributes(ServerPlayer author, LivingEntity target, ServerLevel level,
            ResourceLocation operation, Handler handler, String option, double magnitude, long soulsPaid, boolean hostile,
            List<ModifierSpec> modifiers, long durationTicks, @Nullable UUID session) {
        uniteAttributes(target);
        var attributes = modifiers.stream().map(ModifierSpec::attribute).toList();
        if (!canWriteAttributes(author, target, operation, attributes)) return false;
        RealmBinding binding = null;
        if (session != null) {
            var covered = new ArrayList<StateRecord>();
            for (var record : records(target)) {
                var part = AttributeWrites.handles(record.handler()) ? record.keep(attributes::contains) : null;
                if (part != null) (part.realm() == null ? List.of(part) : part.realm().covered()).forEach(row -> join(covered, row));
            }
            binding = new RealmBinding(session, covered);
        }
        long now = gameTime(level);
        var next = new StateRecord(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(), operation,
                handler, option, magnitude, target.getUUID(), now, soulsPaid, hostile, modifiers,
                durationTicks == 0 ? 0 : now + durationTicks, 0, binding, null);
        if (!BodyScaleOverwrite.prepareWrite(target, next)) return false;
        replaceAttributes(target, level, attributes, next);
        if (handler != Handler.ATTR_SET) LivingOverwriteHandlers.clampHealth(target);
        return true;
    }

    /** Gives these attributes their natural values back for good, whoever wrote on them and whatever would come back. */
    static boolean endAttributes(LivingEntity target, List<ResourceLocation> attributes) {
        if (!(target.level() instanceof ServerLevel level) || !BodyScaleOverwrite.prepareEnd(target, attributes)) return false;
        replaceAttributes(target, level, attributes, null);
        LivingOverwriteHandlers.clampHealth(target);
        return true;
    }

    private static void replaceAttributes(LivingEntity target, ServerLevel level, List<ResourceLocation> attributes,
            @Nullable StateRecord next) {
        var updated = new ArrayList<StateRecord>();
        var ended = new ArrayList<StateRecord>();
        for (var record : records(target)) {
            var part = AttributeWrites.handles(record.handler()) ? record.keep(attributes::contains) : null;
            var rest = part == null ? record : record.keep(attribute -> !attributes.contains(attribute));
            if (part != null) ended.add(part);
            if (rest != null) updated.add(rest);
        }
        if (next != null) updated.add(next);
        setRecords(target, updated);
        Ledger ledger = Ledger.get(level.getServer());
        for (var part : ended) {
            if (find(target, part.id()) == null) ledger.remove(part.id());
            LivingOverwriteHandlers.detach(target, part);
        }
        if (next != null) {
            ledger.put(at(next, target));
            LivingOverwriteHandlers.attach(target, next);
        }
    }

    /** Adds a record. If a part of the same one stands there already, they become one again. */
    private static void join(List<StateRecord> records, StateRecord added) {
        for (int i = 0; i < records.size(); i++) {
            var standing = records.get(i);
            if (standing.id().equals(added.id())) {
                records.set(i, standing.withModifiers(Stream.concat(standing.modifiers().stream(),
                        added.modifiers().stream()).distinct().toList(), standing.realm()));
                return;
            }
        }
        records.add(added);
    }

    /**
     * Older versions kept a record for each entry on the same attribute. The value they make together becomes one record of
     * the last writer; one that adds nothing goes. Only in a ticking being, whose equipment and effects are on the attribute
     * again.
     */
    static void uniteAttributes(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        for (var attribute : records(target).stream().flatMap(record -> AttributeWrites.attributes(record).stream())
                .distinct().toList()) {
            var together = AttributeWrites.on(records(target), attribute);
            // One that ends by itself shows what is left without it; until then they stay apart.
            if (RegistryAttributes.instance(target, attribute) == null
                    || together.stream().anyMatch(each -> each.realm() != null || each.expiresGameTime() != 0)
                    || together.size() == 1 && !AttributeWrites.addsNothing(together.getFirst(), attribute)) {
                continue;
            }
            double value = AttributeWrites.current(target, attribute);
            var modifiers = ValueOverwrites.modifiers(AttributeWrites.baseline(target, attribute), attribute,
                    RegistryAttributes.instance(target, attribute).getAttribute().value().sanitizeValue(value));
            if (modifiers.isEmpty()) continue;
            var last = together.getLast();
            var one = new StateRecord(UUID.randomUUID(), last.author(), last.authorName(),
                    TheWorldOverHeavenAddon.id("attr_set"), Handler.ATTR_SET, attribute.toString(), value, last.target(),
                    last.createdGameTime(), together.stream().mapToLong(StateRecord::soulsPaid).sum(), last.hostile(), modifiers);
            replaceAttributes(target, level, List.of(attribute), AttributeWrites.addsNothing(one, attribute) ? null : one);
        }
    }

    public static boolean restore(LivingEntity target, UUID id) {
        return restore((Entity) target, id);
    }

    public static boolean restore(Entity target, UUID id) {
        return restore(null, target, id);
    }

    public static boolean restore(@Nullable ServerPlayer writer, Entity target, UUID id) {
        if (!(target.level() instanceof ServerLevel level)) {
            return false;
        }
        List<StateRecord> current = records(target);
        StateRecord old = find(target, id);
        if (old == null) {
            return Ledger.get(level).external.restoreSubject(level.getServer(), writer, target, id);
        }
        boolean corpse = old.handler() == Handler.CORPSE_INTERVENTION;
        if (corpse && (!(target instanceof LivingEntity living) || !CorpseInterventions.revert(writer, living, old))) {
            return false;
        }
        List<StateRecord> updated = new ArrayList<>(current);
        updated.remove(old);
        var returning = old.realm() == null ? List.<StateRecord>of()
                : old.realm().covered().stream().filter(covered -> active(target, covered)).toList();
        returning.forEach(covered -> join(updated, covered));
        // Its other attribute may lie under a Heaven's record: that part is undone with it.
        updated.replaceAll(record -> record.realm() == null || record.realm().covered().stream()
                .noneMatch(covered -> covered.id().equals(id)) ? record : record.withData(new RealmBinding(record.realm().session(),
                record.realm().covered().stream().filter(covered -> !covered.id().equals(id)).toList()), record.corpseData()));
        if (!corpse && target instanceof LivingEntity living && old.handler() != Handler.INDIVIDUAL_TIME
                && !LivingOverwriteHandlers.changeEffects(living, current, updated, null)) {
            return false;
        }
        setRecords(target, updated);
        var ledger = Ledger.get(level.getServer());
        ledger.remove(old.id());
        returning.forEach(covered -> ledger.put(at(covered, target)));
        if (old.handler() == Handler.INDIVIDUAL_TIME) {
            IndividualTimeOverwrite.changed(target);
        } else if (!corpse && target instanceof LivingEntity living) {
            BodyScaleOverwrite.prepareRestore(living, old, returning);
            LivingOverwriteHandlers.detach(living, old);
            returning.forEach(covered -> LivingOverwriteHandlers.attach(living, covered));
            if (old.handler() != Handler.ATTR_SET) LivingOverwriteHandlers.clampHealth(living);
        }
        return true;
    }

    public static boolean restore(MinecraftServer server, UUID id) {
        var ledger = Ledger.get(server);
        AuthoredRecord record = ledger.byId.get(id);
        if (record == null) return ledger.external.restoreAdmin(server, id);
        Entity target = loadedEntityTarget(server, record);
        return target != null && restore(target, id);
    }

    public static List<Row> operatorRows(Query query) {
        MinecraftServer server = query.server();
        var ledger = Ledger.get(server);
        return Stream.concat(ledger.byId.values().stream(), ledger.external.everyone()).filter(row -> {
            Entity target = loadedEntityTarget(server, row);
            return target != null ? query.asks(row.author(), target)
                    : query.asks(row.author(), row.dimension(), Vec3.atCenterOf(row.position()));
        }).map(row -> {
            Entity target = loadedEntityTarget(server, row);
            return new Row(row.id(), row.operation(), target == null ? row.description()
                    : described(find(target, row.id()), target.getDisplayName()), row.author(), row.created(),
                    row.target() == null ? Set.of() : Set.of(row.target()));
        }).toList();
    }

    /** An operator's undo, whoever wrote it. A provider that cannot undo now keeps the request and tries again. */
    public static Outcome revoke(MinecraftServer server, UUID id) {
        if (restore(server, id)) return Outcome.DONE;
        var ledger = Ledger.get(server);
        AuthoredRecord local = ledger.byId.get(id);
        if (local != null) return loadedEntityTarget(server, local) == null ? Outcome.AWAY : Outcome.REFUSED;
        return ledger.external.pending.containsKey(id) ? Outcome.WAITS
                : ledger.external.used(id) ? Outcome.REFUSED : Outcome.MISSING;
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
                binding.getList(ALSO_COVERED, Tag.TAG_COMPOUND).forEach(covered -> permanent.add(covered.copy()));
            } else {
                permanent.add(row.copy());
            }
        }
        return permanent.isEmpty() ? null : permanent;
    }

    /** Before anybody leaves an arena that closes: ends what providers have written for its time. Server thread. */
    public static void endRealm(MinecraftServer server, UUID session) {
        Ledger.get(server).external.endRealm(server, session);
    }

    public static void endRealmStates(LivingEntity target, @Nullable UUID session) {
        endRealmStates((Entity) target, session);
    }

    public static void endRealmStates(Entity target, @Nullable UUID session) {
        if (target.level() instanceof ServerLevel level) {
            Ledger.get(level).external.endRealm(level.getServer(), target.getUUID(), session);
        }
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
        if (entity instanceof LivingEntity living) {
            TwohScaleContributor.sync(living, records);
            Looks.sync(living, records);
        }
        if (entity instanceof ServerPlayer player) ExternalLedger.publishLater(player);
    }

    /** D4C has already changed its native suppression. Move the matching receipt without reverting it again. */
    static void suspend(Ledger ledger, Entity target, StateRecord record) {
        var updated = new ArrayList<>(records(target));
        updated.remove(record);
        setRecords(target, updated);
        ledger.remove(record.id());
    }

    static void resume(Ledger ledger, Entity target, StateRecord record) {
        var updated = new ArrayList<>(records(target));
        updated.add(record);
        setRecords(target, updated);
        ledger.put(at(record, target));
    }

    /** What a new write of the same kind would replace this record by. */
    public static ResourceLocation stateKey(StateRecord record) {
        var attributes = AttributeWrites.attributes(record);
        return !attributes.isEmpty() ? OverwriteAvailability.attributesKey(attributes)
                : OverwriteAvailability.stateKey(record.operation(), record.handler(), record.option());
    }

    @Nullable
    private static StateRecord forOperation(List<StateRecord> records, ResourceLocation operation,
                                            @Nullable Handler handler, String option) {
        var key = OverwriteAvailability.stateKey(operation, handler, option);
        for (StateRecord record : records) {
            if (handler == null ? record.operation().equals(operation) : stateKey(record).equals(key)) {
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

    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        Ledger before = Ledger.get(server);
        return left -> {
            Ledger now = Ledger.get(server);
            if (now != before) now.merge(before, left);
        };
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (level.getServer().isSameThread()) Ledger.get(level).external.joined(level.getServer(), entity);
        if (entity instanceof LivingEntity || !records(entity).isEmpty()) settle(Ledger.get(level), entity);
    }

    /**
     * A rewind of a region gives bodies back what was written on them at its moment, but they stay in their level and do not join
     * it for that. After one of the whole world {@link #beforeRewind} has the rows.
     */
    private static void onRewound(RewindAppliedEvent event) {
        ServerLevel level = event.getLevel();
        if (OverwriteRewind.isOfWholeWorld(level.getServer())) {
            level.players().forEach(ExternalLedger::publishLater);
            return;
        }
        Ledger ledger = Ledger.get(level);
        var written = new ArrayList<Entity>();
        for (Entity entity : level.getAllEntities()) {
            if (!records(entity).isEmpty() || ledger.targetSize(entity.getUUID()) > 0) written.add(entity);
        }
        for (Entity entity : written) {
            if (entity instanceof LivingEntity target && !ledger.matches(target.getUUID(), records(target))) {
                LivingOverwriteHandlers.letGo(target);
            }
            settle(ledger, entity);
        }
    }

    /**
     * King Crimson puts a body back with its records of then and posts no event. Every write and undo keeps the rows the same as
     * the records, so a difference tells of it.
     */
    static void followPutBack(Entity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        Ledger ledger = Ledger.get(level);
        if (ledger.matches(target.getUUID(), records(target))) return;
        if (target instanceof LivingEntity living) LivingOverwriteHandlers.letGo(living);
        settle(ledger, target);
    }

    /** A rewind takes every modifier off a player's new body once it has joined. */
    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !records(player).isEmpty()) {
            attach(Ledger.get(player.serverLevel()), player);
        }
    }

    /** The rows say what is written on this body, and that takes hold of it. */
    private static void settle(Ledger ledger, Entity entity) {
        List<StateRecord> records = records(entity);
        ledger.reconcile(entity.getUUID(), records);
        if (entity instanceof LivingEntity target) {
            attach(ledger, target);
        } else {
            for (StateRecord record : records) ledger.put(at(record, entity));
            IndividualTimeOverwrite.joined(entity);
        }
    }

    /** Whatever is written on this body takes hold of it, and his list has it. */
    private static void attach(Ledger ledger, LivingEntity target) {
        expireRealmStates(target);
        expireTimedStates(target);
        if (target instanceof ServerPlayer player) {
            autoEndPlayerStates(player);
            // he has just come, or a rewind has given him back other records
            ExternalLedger.publishLater(player);
        }
        List<StateRecord> records = joined(records(target));
        if (records.size() != records(target).size()) setRecords(target, records);
        TwohScaleContributor.sync(target, records);
        Looks.sync(target, records);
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

    /**
     * The game has made another creature of this one, as a drowned of a zombie. What is written on it goes on there under the same
     * record, as far as it means something for that one. A new body that is not in its level yet gets it when it joins.
     */
    private static void onTurned(LivingConversionEvent.Post event) {
        LivingEntity former = event.getEntity();
        LivingEntity body = event.getOutcome();
        if (!(former.level() instanceof ServerLevel level) || former instanceof Player || former == body) return;
        Ledger ledger = Ledger.get(level);
        List<StateRecord> written = records(former);
        setRecords(former, List.of());
        written.forEach(record -> ledger.remove(record.id()));
        PositionRestrictions.carry(former, body);
        List<StateRecord> kept = written.stream().map(record -> record.turned(body)).filter(Objects::nonNull).toList();
        if (!kept.isEmpty()) {
            setRecords(body, kept);
            if (body.isAddedToLevel()) attach(ledger, body);
            else attachMaxHealth(body);
        }
        ledger.external.turned(level.getServer(), former, body);
    }

    /** A snapshot without the Heaven's records can hold one record in the two parts that a Heaven's write left. */
    private static List<StateRecord> joined(List<StateRecord> records) {
        var joined = new ArrayList<StateRecord>(records.size());
        for (var record : records) join(joined, record);
        return joined;
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity target = event.getEntity();
        // A rewind takes bodies out to make them again: their writes do not end by that.
        if (level.getServer().isSameThread() && !(target instanceof ServerPlayer)
                && target.getRemovalReason() != null && target.getRemovalReason().shouldDestroy()
                && !DisplacedPlayers.isLeavingForErasure(target) && !WorldHistory.isApplying(level.getServer())) {
            Ledger.get(level).external.destroyed(level.getServer(), target.getUUID());
        }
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

    /** Before a body gets back a health that only its records allow: the rest of them attach when it joins its level. */
    public static void attachMaxHealth(LivingEntity body) {
        if (!(body.level() instanceof ServerLevel)) return;
        for (var record : AttributeWrites.on(records(body), Attributes.MAX_HEALTH.unwrapKey().orElseThrow().location())) {
            LivingOverwriteHandlers.attach(body, record);
        }
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!event.isWasDeath()) {
            attachMaxHealth(player);
            player.setHealth(event.getOriginal().getHealth());
            return;
        }
        List<StateRecord> old = records(event.getOriginal());
        Ledger.get(player.serverLevel()).external.cloned(player);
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
                if (record.handler() == Handler.POSITION) {
                    // It holds the body to a place where the respawned one does not stand, perhaps to what killed it.
                    ledger.remove(record.id());
                } else if (record.realm() == null) {
                    join(kept, record);
                } else {
                    ledger.remove(record.id());
                    for (var covered : record.realm().covered()) {
                        if (!active(player, covered)) continue;
                        join(kept, covered);
                        ledger.put(at(covered, player));
                    }
                }
            }
            setRecords(player, kept);
        }
    }

    private static AuthoredRecord at(StateRecord record, Entity entity) {
        return new AuthoredRecord(record.id(), record.author(), record.operation(), record.target(),
                described(record, entity.getName()), entity.level().dimension().location(), entity.blockPosition(),
                record.createdGameTime());
    }

    private static AuthoredRecord at(AuthoredRecord record, Entity entity) {
        return new AuthoredRecord(record.id(), record.author(), record.operation(), record.target(),
                described(find(entity, record.id()), entity.getName()), entity.level().dimension().location(),
                entity.blockPosition(), record.created());
    }

    /** Several bans stand on one being, so a list says what each forbids; and of a look what it shows. */
    private static Component described(@Nullable StateRecord record, Component target) {
        Component detail = record == null ? null : record.handler() == Handler.WILL_FORBID
                ? Component.translatable("overwrite.rotp_twoh.option." + record.option())
                : Looks.is(record) ? Looks.shown(record).map(Looks::label).orElse(null) : null;
        return detail == null ? target : Component.translatable("gui.rotp_twoh.page.ledger.at", target, detail);
    }

    static final class Ledger extends LedgerData<ExternalLedgerRecord> {
        static final String FILE = "rotp_twoh_authored_overwrites";
        private static final String KEY = "rotp_twoh:authored_overwrites";
        private static final Codec<List<AuthoredRecord>> CODEC = AuthoredRecord.CODEC.listOf();
        static final Factory<Ledger> FACTORY = new Factory<>(Ledger::new, Ledger::load);

        private final Map<UUID, AuthoredRecord> byId = new HashMap<>();
        private final Map<UUID, Map<UUID, AuthoredRecord>> byAuthor = new HashMap<>();
        private final Map<UUID, Map<UUID, AuthoredRecord>> byTarget = new HashMap<>();
        final ExternalLedger external = new ExternalLedger(this);

        static Ledger get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        static Ledger get(ServerLevel level) {
            ServerLevel overworld = level.getServer().overworld();
            return (overworld == null ? level : overworld).getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        Collection<AuthoredRecord> ofAuthor(UUID author) {
            var local = byAuthor.getOrDefault(author, Map.of()).values();
            if (external.authorCount(author) == 0) return local;
            var combined = new ArrayList<>(local);
            combined.addAll(external.authored(author));
            return combined;
        }

        long authorSize(UUID author) {
            return (long) byAuthor.getOrDefault(author, Map.of()).size() + external.authorCount(author);
        }

        int targetSize(UUID target) {
            return byTarget.getOrDefault(target, Map.of()).size();
        }

        boolean hasLocal(UUID id) {
            return byId.containsKey(id);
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

        /** Whether {@link #settle} would change no row here. A copied body's records may have their rows under the first one. */
        boolean matches(UUID target, List<StateRecord> present) {
            var rows = byTarget.get(target);
            // asked of every living being in every tick, and hardly any was ever written on
            if (rows == null && present.isEmpty()) return true;
            return present.stream().allMatch(record -> hasLocal(record.id())) && (rows == null
                    || rows.keySet().stream().allMatch(id -> present.stream().anyMatch(record -> record.id().equals(id))));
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

        /** After a rewind the bodies tell what is written on them. Somebody who is not here keeps his rows if he was left alone. */
        private void merge(Ledger before, Left left) {
            takeOver(before);
            var targets = new HashSet<>(byTarget.keySet());
            targets.addAll(before.byTarget.keySet());
            for (UUID target : targets) {
                var present = List.copyOf(before.byTarget.getOrDefault(target, Map.of()).values());
                var marked = List.copyOf(byTarget.getOrDefault(target, Map.of()).values());
                Entity body = left.body(target);
                if (body != null) {
                    var records = records(body);
                    reconcile(target, records);
                    records.forEach(record -> put(at(record, body)));
                }
                else if (left.being(target)) {
                    marked.forEach(row -> remove(row.id()));
                    present.forEach(this::put);
                }
            }
            external.merge(before.external, left);
            before.external.rows.values().stream().filter(row -> !external.rows.containsKey(row.id())).forEach(external::holdBack);
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
            Ledger ledger = new Ledger();
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            CODEC.parse(ops, tag.getList(KEY, CompoundTag.TAG_COMPOUND)).result()
                    .ifPresent(rows -> rows.forEach(ledger::add));
            ledger.external.load(tag);
            return ledger;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            CODEC.encodeStart(ops, List.copyOf(byId.values())).resultOrPartial(message -> {
                throw new IllegalStateException(message);
            }).ifPresent(value -> tag.put(KEY, value));
            external.save(tag);
            return tag;
        }
    }
}
