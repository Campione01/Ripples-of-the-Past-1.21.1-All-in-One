package rotp.addons.twoh;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohOperatorOverwrites.Query;
import rotp.addons.twoh.TwohOperatorOverwrites.Row;
import rotp.addons.twoh.net.ProjectileStasisPayload;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;

public final class TwohProjectileStasis {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<State>> STASIS = ATTACHMENTS.register("projectile_stasis",
            () -> AttachmentType.<State>builder(() -> {
                throw new IllegalStateException("Stasis requires a written state");
            }).serialize(State.CODEC).build());
    private static BiPredicate<Entity, UUID> realmActive = (target, session) -> true;

    private TwohProjectileStasis() {}

    static void register(IEventBus modBus, IEventBus gameBus) {
        ATTACHMENTS.register(modBus);
        TwohProjectileRelease.registerEvents(gameBus);
        gameBus.addListener(EventPriority.LOWEST, TwohProjectileStasis::onJoin);
        gameBus.addListener(TwohProjectileStasis::onLeave);
        gameBus.addListener(TwohProjectileStasis::startTracking);
        gameBus.addListener(EventPriority.HIGHEST, TwohProjectileStasis::onTick);
    }

    public static void setRealmActive(BiPredicate<Entity, UUID> active) {
        realmActive = Objects.requireNonNull(active);
    }

    private record Anchor(Vec3 position, ResourceLocation dimension) {
        private static final Codec<Anchor> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                Vec3.CODEC.fieldOf("position").forGetter(Anchor::position),
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Anchor::dimension)
        ).apply(builder, Anchor::new));

        private static Anchor at(Entity entity) {
            return new Anchor(entity.position(), entity.level().dimension().location());
        }
    }

    public record State(UUID id, UUID author, String authorName, ResourceLocation operation, long soulsPaid, long created,
            Vec3 originalMovement, boolean originalNoGravity, Optional<Anchor> anchor, Optional<UUID> realm) {
        private static final Codec<State> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(State::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(State::author),
                Codec.STRING.fieldOf("author_name").forGetter(State::authorName),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(State::operation),
                Codec.LONG.fieldOf("souls_paid").forGetter(State::soulsPaid),
                Codec.LONG.optionalFieldOf("created", 0L).forGetter(State::created),
                Vec3.CODEC.fieldOf("motion").forGetter(State::originalMovement),
                Codec.BOOL.fieldOf("no_gravity").forGetter(State::originalNoGravity),
                Anchor.CODEC.optionalFieldOf("anchor").forGetter(State::anchor),
                UUIDUtil.CODEC.optionalFieldOf("realm").forGetter(State::realm)
        ).apply(builder, State::new));

        private State withAnchor(@Nullable Anchor next) {
            return new State(id, author, authorName, operation, soulsPaid, created, originalMovement, originalNoGravity,
                    Optional.ofNullable(next), realm);
        }
    }

    static @Nullable State state(Entity entity) {
        return entity.getExistingData(STASIS).orElse(null);
    }

    public static @Nullable State restorable(ServerPlayer player, Entity target) {
        State state = state(target);
        return state != null && state.author().equals(player.getUUID()) ? state : null;
    }

    static boolean held(Entity target, State state) {
        Anchor anchor = state.anchor().orElse(null);
        return anchor != null && anchor.dimension().equals(target.level().dimension().location())
                && anchor.position().equals(target.position())
                && (state.realm().isEmpty() || realmActive.test(target, state.realm().get()))
                && (TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing());
    }

    public static List<AuthoredRecord> authored(ServerPlayer player) {
        return Ledger.get(player.serverLevel()).ofAuthor(player.getUUID()).stream()
                .sorted(java.util.Comparator.comparing(AuthoredRecord::id)).toList();
    }

    static long authoredCount(ServerPlayer player) {
        return Ledger.get(player.serverLevel()).ofAuthor(player.getUUID()).size();
    }

    static boolean freeze(ServerPlayer author, Entity target, ResourceLocation operation, long cost, Optional<UUID> realm) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || state(target) != null) {
            return false;
        }
        State next = new State(UUID.randomUUID(), author.getUUID(), author.getGameProfile().getName(), operation, cost,
                level.getServer().overworld().getGameTime(), target.getDeltaMovement(), target.isNoGravity(),
                Optional.of(Anchor.at(target)), realm);
        target.setData(STASIS, next);
        Ledger.get(level).put(index(target, next));
        TwohRewindJournal.recordTouched(level.getServer(), target.getUUID());
        hold(target, next.anchor().orElseThrow().position());
        sync(target, true);
        return true;
    }

    public static boolean restore(Entity target, UUID id) {
        if (!restore(target, id, true)) return false;
        TwohRewindJournal.recordTouched(target.getServer(), target.getUUID());
        return true;
    }

    static boolean release(Projectile target, UUID id) {
        // The shot publishes the new velocity in RELEASED, without an intervening thaw cue.
        return restore(target, id, false);
    }

    private static boolean restore(Entity target, UUID id, boolean notify) {
        State state = state(target);
        if (!(target.level() instanceof ServerLevel level) || state == null || !state.id().equals(id)) {
            return false;
        }
        if (state.anchor().isPresent()) {
            resume(target, state);
        }
        target.removeData(STASIS);
        Ledger.get(level).remove(target.getUUID());
        if (notify) {
            sync(target, false);
        }
        return true;
    }

    public static boolean restore(MinecraftServer server, UUID id) {
        AuthoredRecord row = row(server, id);
        Entity entity = row == null ? null : OverwriteStates.loadedEntityTarget(server, row);
        return entity != null && restore(entity, id);
    }

    /** The row of a held projectile, loaded or not; null once it is free or gone. */
    static @Nullable AuthoredRecord row(MinecraftServer server, UUID id) {
        return Ledger.get(server.overworld()).entries.values().stream().filter(row -> row.id().equals(id))
                .findFirst().orElse(null);
    }

    public static List<Row> operatorRows(Query query) {
        return Ledger.get(query.server().overworld()).entries.values().stream()
                .filter(row -> query.asks(row.author(), row.dimension(), Vec3.atCenterOf(row.position())))
                .map(row -> new Row(row.id(), row.operation(), row.description(), row.author(), row.created(), Set.of())).toList();
    }

    /** An operator's undo, whoever holds the projectile. */
    public static Outcome revoke(MinecraftServer server, UUID id) {
        if (restore(server, id)) return Outcome.DONE;
        for (AuthoredRecord row : Ledger.get(server.overworld()).entries.values()) {
            if (row.id().equals(id)) return Outcome.AWAY;
        }
        return Outcome.MISSING;
    }

    /** A projectile that is here tells itself whether it is held. */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        Ledger before = Ledger.get(server.overworld());
        return left -> {
            Ledger now = Ledger.get(server.overworld());
            if (now == before) return;
            var targets = new HashSet<>(now.entries.keySet());
            targets.addAll(before.entries.keySet());
            for (UUID target : targets) {
                AuthoredRecord present = before.entries.get(target);
                Entity body = left.body(target);
                State state = body == null ? null : state(body);
                if (state != null) now.put(index(body, state));
                else if (body == null && present != null && left.being(target)) now.put(present);
                else if (body != null || left.being(target)) now.remove(target);
            }
        };
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        Entity target = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        State state = state(target);
        if (state != null) {
            Ledger.get(level).put(index(target, state));
            enforce(target, state);
        }
        else if (TwohProjectileOverwrites.targetKind(target) != null) {
            Ledger.get(level).remove(target.getUUID());
        }
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        Entity target = event.getEntity();
        if (event.getLevel() instanceof ServerLevel level && state(target) != null
                && target.getRemovalReason() != null && target.getRemovalReason().shouldDestroy()) {
            Ledger.get(level).remove(target.getUUID());
        }
    }

    private static void onTick(EntityTickEvent.Pre event) {
        Entity target = event.getEntity();
        if (target.level() instanceof ServerLevel && state(target) instanceof State state && enforce(target, state)) {
            event.setCanceled(true);
        }
    }

    private static boolean enforce(Entity entity, State state) {
        if (state.realm().isPresent() && !realmActive.test(entity, state.realm().get())) {
            restore(entity, state.id(), true);
            return false;
        }
        var anchor = state.anchor().orElse(null);
        if (!TwohConfig.enabled() && !TwohConfig.disabledKeepsEnforcing()) {
            if (anchor != null) {
                resume(entity, state);
                entity.setData(STASIS, state.withAnchor(null));
                sync(entity, false);
            }
            return false;
        }
        if (anchor == null || !anchor.dimension().equals(entity.level().dimension().location())) {
            anchor = Anchor.at(entity);
            entity.setData(STASIS, state.withAnchor(anchor));
            sync(entity, true);
        }
        hold(entity, anchor.position());
        return true;
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof PrimedTnt target
                && state(target) instanceof State state && state.anchor().isPresent()
                && (TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing())) {
            sendTnt(viewer, target, true);
        }
    }

    private static void sync(Entity entity, boolean frozen) {
        if (entity instanceof Projectile projectile) {
            TwohProjectileRelease.stasisChanged(projectile, frozen);
        }
        else if (entity instanceof PrimedTnt tnt && tnt.level() instanceof ServerLevel level) {
            var players = new java.util.LinkedHashSet<ServerPlayer>();
            TwohPayloads.addTrackingPlayers(level, tnt, players);
            players.forEach(viewer -> sendTnt(viewer, tnt, frozen));
        }
    }

    private static void sendTnt(ServerPlayer viewer, PrimedTnt tnt, boolean frozen) {
        if (viewer.connection != null && viewer.connection.getConnection().isConnected()
                && viewer.connection.hasChannel(ProjectileStasisPayload.TYPE)) {
            TwohPayloads.send(viewer, new ProjectileStasisPayload(tnt.level().dimension().location(),
                    tnt.getId(), tnt.getUUID(), frozen));
        }
    }

    private static void hold(Entity target, Vec3 position) {
        if (!target.position().equals(position)) {
            target.setPos(position.x, position.y, position.z);
        }
        target.setNoGravity(true);
        if (!target.getDeltaMovement().equals(Vec3.ZERO)) {
            target.setDeltaMovement(Vec3.ZERO);
            target.hasImpulse = true;
        }
    }

    private static void resume(Entity target, State state) {
        target.setNoGravity(state.originalNoGravity());
        target.setDeltaMovement(state.originalMovement());
        target.hasImpulse = true;
    }

    private static AuthoredRecord index(Entity target, State state) {
        return new AuthoredRecord(state.id(), state.author(), state.operation(), target.getUUID(),
                target.getName(), target.level().dimension().location(), target.blockPosition(), state.created());
    }

    static final class Ledger extends SavedData {
        private static final Codec<List<AuthoredRecord>> CODEC = AuthoredRecord.CODEC.listOf();
        private static final Factory<Ledger> FACTORY = new Factory<>(Ledger::new, Ledger::load);
        private final Map<UUID, AuthoredRecord> entries = new HashMap<>();
        private final Map<UUID, Map<UUID, AuthoredRecord>> byAuthor = new HashMap<>();

        static Ledger get(ServerLevel level) {
            ServerLevel overworld = level.getServer().overworld();
            return (overworld == null ? level : overworld).getDataStorage()
                    .computeIfAbsent(FACTORY, "rotp_twoh_projectile_stasis");
        }

        Collection<AuthoredRecord> ofAuthor(UUID author) {
            return byAuthor.getOrDefault(author, Map.of()).values();
        }

        private void put(AuthoredRecord record) {
            if (index(record)) {
                setDirty();
            }
        }

        private boolean index(AuthoredRecord record) {
            AuthoredRecord previous = entries.put(record.target(), record);
            if (record.equals(previous)) {
                return false;
            }
            if (previous != null && !previous.author().equals(record.author())) {
                removeAuthorIndex(previous);
            }
            byAuthor.computeIfAbsent(record.author(), key -> new HashMap<>()).put(record.target(), record);
            return true;
        }

        private void remove(UUID target) {
            AuthoredRecord old = entries.remove(target);
            if (old != null) {
                removeAuthorIndex(old);
                setDirty();
            }
        }

        private void removeAuthorIndex(AuthoredRecord record) {
            var records = byAuthor.get(record.author());
            records.remove(record.target());
            if (records.isEmpty()) {
                byAuthor.remove(record.author());
            }
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
            Ledger ledger = new Ledger();
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            CODEC.parse(ops, tag.getList("entries", CompoundTag.TAG_COMPOUND)).result()
                    .ifPresent(rows -> rows.forEach(ledger::index));
            return ledger;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            tag.put("entries", CODEC.encodeStart(ops, List.copyOf(entries.values())).getOrThrow());
            return tag;
        }
    }
}
