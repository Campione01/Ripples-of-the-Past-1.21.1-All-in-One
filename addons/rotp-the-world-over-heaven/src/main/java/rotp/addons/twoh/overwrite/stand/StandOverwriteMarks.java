package rotp.addons.twoh.overwrite.stand;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import javax.annotation.Nullable;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOvertimePreferences;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Live marks on owned Stands. A manifestation is a contact source, never the row identity. */
public final class StandOverwriteMarks {
    private static final Map<UUID, AuthorMarks> ACTIVE = new HashMap<>();
    private static final Map<UUID, Map<TargetRef, Set<UUID>>> AUTHORS_BY_TARGET = new HashMap<>();
    private static BooleanSupplier enabled = () -> true;
    private static Consumer<ServerPlayer> sync = author -> {};
    private static long contactOrder;
    private static long revision;

    private StandOverwriteMarks() {}

    public record Key(UUID userId, ResourceLocation standId) {
        static final Codec<Key> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("user").forGetter(Key::userId),
                ResourceLocation.CODEC.fieldOf("stand").forGetter(Key::standId)
        ).apply(instance, Key::new));
    }

    public record Mark(Key key, long contactGameTime, long contactOrder, long duration) {
        public long expiresAt() {
            return duration == Long.MAX_VALUE ? Long.MAX_VALUE : contactGameTime + duration;
        }
    }

    private record TargetRef(ResourceKey<Level> dimension, Key key) {}

    private static final class AuthorMarks {
        private final ResourceKey<Level> dimension;
        private final LinkedHashMap<Key, Mark> rows = new LinkedHashMap<>();
        private long version;

        private AuthorMarks(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }

        private ResourceKey<Level> dimension() {
            return dimension;
        }

        private LinkedHashMap<Key, Mark> rows() {
            return rows;
        }

        private void changed() {
            version = ++revision;
        }
    }

    public static void configure(BooleanSupplier allowStandOverwrite, Consumer<ServerPlayer> publishMarks) {
        enabled = Objects.requireNonNull(allowStandOverwrite);
        sync = Objects.requireNonNull(publishMarks);
    }

    public static void registerEvents(IEventBus bus) {
        bus.addListener(StandOverwriteMarks::onLogout);
        bus.addListener(StandOverwriteMarks::onDimensionChange);
        bus.addListener(StandOverwriteMarks::onLeave);
        bus.addListener(EventPriority.LOWEST, StandOverwriteMarks::onDeath);
        bus.addListener(StandOverwriteMarks::onTick);
        bus.addListener((ServerStoppedEvent event) -> {
            ACTIVE.clear();
            AUTHORS_BY_TARGET.clear();
            contactOrder = 0;
            revision = 0;
        });
    }

    /** Shared with living marks so two contacts in one tick still evict in contact order. */
    public static long nextContactOrder() {
        return ++contactOrder;
    }

    /** Call from the living mark service after it accepts a landed hit. */
    public static boolean record(ServerPlayer author, StandEntity manifestation, DamageSource source) {
        if (!eligible(author) || !(source.getDirectEntity() instanceof StandEntity attacker)
                || source.getEntity() != attacker || attacker.getUser() != author
                || !TheWorldOverHeavenAddon.STAND_ID.equals(attacker.getStandType())
                || !source.is(ModDamageTypes.STAND_ATTACK) || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_EXPLOSION)) {
            return false;
        }
        return contact(author, manifestation);
    }

    /** Records direct contact from the non-damaging overwrite fist. */
    public static boolean contact(ServerPlayer author, StandEntity manifestation) {
        LivingEntity user = manifestation.getUser();
        if (!eligible(author) || user == null || !OverwriteMarks.canContact(author, user)) {
            return false;
        }
        Key key = new Key(user.getUUID(), manifestation.getStandType());
        var target = StandOverwrites.target(user, key.standId());
        if (target == null || target.power().getSummonedStandEntity() != manifestation) {
            return false;
        }
        UUID authorId = author.getUUID();
        AuthorMarks marks = forAuthor(author);
        if (marks == null) {
            removeAuthor(authorId);
            marks = new AuthorMarks(author.level().dimension());
            ACTIVE.put(authorId, marks);
        }
        long now = author.server.overworld().getGameTime();
        Mark prior = marks.rows().get(key);
        boolean added = prior == null;
        if (added || !marks.rows().lastEntry().getKey().equals(key)) {
            marks.changed();
        }
        if (added) {
            AUTHORS_BY_TARGET.computeIfAbsent(key.userId(), ignored -> new HashMap<>())
                    .computeIfAbsent(new TargetRef(marks.dimension(), key), ignored -> new HashSet<>()).add(authorId);
        }
        long duration = OverwriteMarks.durationTicks(author);
        if (prior != null && now < prior.expiresAt()) duration = Math.max(duration, prior.duration());
        Mark current = new Mark(key, now, nextContactOrder(), duration);
        marks.rows().putLast(key, current);
        OverwriteMarks.trimForStandContact(author, added);
        if ((added || prior.expiresAt() != current.expiresAt()) && marks.rows().containsKey(key)) {
            sync.accept(author);
        }
        return true;
    }

    public static void extendForParts(ServerPlayer author) {
        AuthorMarks marks = forAuthor(author);
        if (marks == null) return;
        long now = author.server.overworld().getGameTime();
        long duration = OverwriteMarks.durationTicks(author);
        boolean changed = false;
        for (var entry : marks.rows().entrySet()) {
            Mark mark = entry.getValue();
            if (now >= mark.expiresAt()) continue;
            if (resolveTarget(author.serverLevel(), mark.key()) == null) continue;
            if (duration > mark.duration()) {
                entry.setValue(new Mark(mark.key(), mark.contactGameTime(), mark.contactOrder(), duration));
                changed = true;
            }
        }
        if (changed) {
            marks.changed();
            sync.accept(author);
        }
    }

    /** Raw live rows ordered from the least recent touch. */
    public static List<Mark> marks(ServerPlayer author) {
        AuthorMarks marks = forAuthor(author);
        return marks == null || !eligible(author) ? List.of() : marks.rows().values().stream()
                .filter(mark -> author.server.overworld().getGameTime() < mark.expiresAt()
                        && resolveTarget(author.serverLevel(), mark.key()) != null)
                .toList();
    }

    @Nullable
    public static StandOverwrites.Target resolve(ServerPlayer author, Key key) {
        AuthorMarks marks = forAuthor(author);
        Mark mark = marks == null ? null : marks.rows().get(key);
        return mark != null && eligible(author) && author.server.overworld().getGameTime() < mark.expiresAt()
                ? resolveTarget(author.serverLevel(), key) : null;
    }

    public static long version(ServerPlayer author) {
        AuthorMarks marks = forAuthor(author);
        return marks == null || !eligible(author) ? 0 : marks.version;
    }

    public static boolean isVisible(ServerPlayer author, Key key) {
        return resolve(author, key) != null;
    }

    /** Both sides call this after publishing a contact into their local maps; true when a Stand row was dropped. */
    public static boolean trimToCapacity(ServerPlayer author, LongSupplier oldestLivingOrder,
            Runnable forgetOldestLiving, IntSupplier livingCount) {
        AuthorMarks marks = forAuthor(author);
        if (marks == null) {
            return false;
        }
        int capacity = OverwriteMarks.capacity(author);
        if (capacity == TwohConfig.UNLIMITED) {
            return false;
        }
        boolean removedStand = false;
        while (!marks.rows().isEmpty() && (long) marks.rows().size() + livingCount.getAsInt() > capacity) {
            Mark oldestStand = marks.rows().firstEntry().getValue();
            if (oldestLivingOrder.getAsLong() < oldestStand.contactOrder()) {
                int before = livingCount.getAsInt();
                forgetOldestLiving.run();
                if (livingCount.getAsInt() >= before) {
                    break;
                }
            } else {
                Key oldest = marks.rows().pollFirstEntry().getKey();
                unlink(author.getUUID(), marks.dimension(), oldest);
                removedStand = true;
            }
        }
        if (removedStand) {
            publishRemoval(author.getUUID(), marks, author);
        }
        return removedStand;
    }

    public static boolean forget(ServerPlayer author, Key key) {
        AuthorMarks marks = forAuthor(author);
        if (marks == null || marks.rows().remove(key) == null) {
            return false;
        }
        unlink(author.getUUID(), marks.dimension(), key);
        publishRemoval(author.getUUID(), marks, author);
        return true;
    }

    public static void clear(ServerPlayer author) {
        if (removeAuthor(author.getUUID())) {
            sync.accept(author);
        }
    }

    /** Counts only Stand rows. The living mark service removes its own rows. */
    public static Map<UUID, Integer> zeroMarks(ZeroingEvent event) {
        UUID zeroer = event.getUser().getUUID();
        return removeInLevel(event.getLevel(), (author, key) -> {
            if (!ZeroingContest.mayStop(event.getUser(), author, () -> key.userId().equals(zeroer))) {
                return false;
            }
            if (key.userId().equals(zeroer)) {
                return true;
            }
            var target = resolveTarget(event.getLevel(), key);
            if (target == null) {
                return false;
            }
            var summoned = target.power().getSummonedStandEntity();
            var body = summoned != null && summoned.isAlive() ? summoned : target.user();
            return body.getBoundingBox().intersects(event.getRegion());
        });
    }

    static Map<UUID, Integer> zeroOwnMarks(ServerPlayer user) {
        return removeInLevel(user.serverLevel(), (author, key) -> key.userId().equals(user.getUUID())
                && ZeroingContest.mayStop(user, author, () -> true));
    }

    private static Map<UUID, Integer> removeInLevel(ServerLevel level, BiPredicate<UUID, Key> filter) {
        Map<UUID, Integer> removed = new HashMap<>();
        for (var entry : List.copyOf(ACTIVE.entrySet())) {
            AuthorMarks marks = entry.getValue();
            if (!marks.dimension().equals(level.dimension())) {
                continue;
            }
            UUID authorId = entry.getKey();
            int before = marks.rows().size();
            marks.rows().keySet().removeIf(key -> {
                if (!filter.test(authorId, key)) return false;
                unlink(authorId, marks.dimension(), key);
                return true;
            });
            int count = before - marks.rows().size();
            if (count > 0) {
                removed.put(authorId, count);
                publishRemoval(authorId, marks, loadedAuthor(level, authorId));
            }
        }
        return Map.copyOf(removed);
    }

    private static boolean eligible(ServerPlayer author) {
        return enabled.getAsBoolean() && TwohConfig.enabled() && author.isAlive() && !author.isSpectator()
                && TheWorldOverHeavenAddon.isTwoh(author) && TwohOvertimePreferences.get(author).marksEnabled();
    }

    @Nullable
    private static AuthorMarks forAuthor(ServerPlayer author) {
        AuthorMarks marks = ACTIVE.get(author.getUUID());
        return marks != null && marks.dimension().equals(author.level().dimension()) ? marks : null;
    }

    @Nullable
    private static StandOverwrites.Target resolveTarget(ServerLevel level, Key key) {
        return level.getEntity(key.userId()) instanceof LivingEntity user && user.isAlive() && !user.isSpectator()
                ? StandOverwrites.target(user, key.standId()) : null;
    }

    @Nullable
    private static ServerPlayer loadedAuthor(ServerLevel level, UUID id) {
        return level.getEntity(id) instanceof ServerPlayer player ? player : null;
    }

    private static void removeTarget(ServerLevel level, UUID target) {
        var tracked = AUTHORS_BY_TARGET.get(target);
        if (tracked != null) {
            removeReferences(level.getServer(), tracked.keySet().stream()
                    .filter(ref -> ref.dimension().equals(level.dimension())).toList());
        }
    }

    private static void removeReferences(MinecraftServer server, List<TargetRef> references) {
        if (references.isEmpty()) {
            return;
        }
        Map<UUID, AuthorMarks> changed = new HashMap<>();
        for (TargetRef ref : references) {
            var tracked = AUTHORS_BY_TARGET.get(ref.key().userId());
            Set<UUID> authors = tracked.remove(ref);
            if (tracked.isEmpty()) {
                AUTHORS_BY_TARGET.remove(ref.key().userId());
            }
            for (UUID authorId : authors) {
                AuthorMarks marks = ACTIVE.get(authorId);
                marks.rows().remove(ref.key());
                changed.put(authorId, marks);
            }
        }
        changed.forEach((authorId, marks) -> {
            ServerLevel level = server.getLevel(marks.dimension());
            publishRemoval(authorId, marks, level == null ? null : loadedAuthor(level, authorId));
        });
    }

    private static void unlink(UUID authorId, ResourceKey<Level> dimension, Key key) {
        var tracked = AUTHORS_BY_TARGET.get(key.userId());
        var ref = new TargetRef(dimension, key);
        Set<UUID> authors = tracked.get(ref);
        authors.remove(authorId);
        if (authors.isEmpty()) {
            tracked.remove(ref);
            if (tracked.isEmpty()) {
                AUTHORS_BY_TARGET.remove(key.userId());
            }
        }
    }

    private static boolean removeAuthor(UUID authorId) {
        AuthorMarks marks = ACTIVE.remove(authorId);
        if (marks == null) {
            return false;
        }
        marks.rows().keySet().forEach(key -> unlink(authorId, marks.dimension(), key));
        return true;
    }

    private static void publishRemoval(UUID authorId, AuthorMarks marks, @Nullable ServerPlayer author) {
        marks.changed();
        if (marks.rows().isEmpty()) {
            ACTIVE.remove(authorId, marks);
        }
        if (author != null) {
            sync.accept(author);
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeAuthor(player.getUUID());
            removeTarget(player.serverLevel(), player.getUUID());
        }
    }

    private static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clear(player);
            ServerLevel oldLevel = player.server.getLevel(event.getFrom());
            if (oldLevel != null) {
                removeTarget(oldLevel, player.getUUID());
            }
        }
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity body
                && !(body instanceof StandEntity)) {
            removeTarget(level, body.getUUID());
            if (body instanceof ServerPlayer) {
                removeAuthor(body.getUUID());
            }
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && !(event.getEntity() instanceof StandEntity)) {
            var tracked = AUTHORS_BY_TARGET.get(event.getEntity().getUUID());
            if (tracked != null) removeReferences(level.getServer(), List.copyOf(tracked.keySet()));
            if (event.getEntity() instanceof ServerPlayer player) {
                clear(player);
            }
        }
    }

    private static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (var entry : List.copyOf(ACTIVE.entrySet())) {
            UUID authorId = entry.getKey();
            AuthorMarks marks = entry.getValue();
            ServerLevel level = server.getLevel(marks.dimension());
            ServerPlayer author = level == null ? null : loadedAuthor(level, authorId);
            if (author == null || !eligible(author)) {
                if (author == null) {
                    removeAuthor(authorId);
                } else {
                    clear(author);
                }
            } else {
                long now = server.overworld().getGameTime();
                List<Key> expired = null;
                for (Mark mark : marks.rows().values()) {
                    if (now >= mark.expiresAt()) {
                        if (expired == null) expired = new ArrayList<>();
                        expired.add(mark.key());
                    }
                }
                if (expired != null) expired.forEach(key -> forget(author, key));
            }
        }
        // Native power replacement can invalidate a recalled Stand without an entity leave event.
        // Resolve each distinct target once, independent of how many authors have marked it.
        List<TargetRef> invalid = new ArrayList<>();
        for (var tracked : AUTHORS_BY_TARGET.values()) {
            for (TargetRef ref : tracked.keySet()) {
                ServerLevel level = server.getLevel(ref.dimension());
                if (level == null || resolveTarget(level, ref.key()) == null) {
                    invalid.add(ref);
                }
            }
        }
        removeReferences(server, invalid);
        if (TwohConfig.maxEntityMarks() != TwohConfig.UNLIMITED) {
            for (var entry : List.copyOf(ACTIVE.entrySet())) {
                ServerLevel level = server.getLevel(entry.getValue().dimension());
                ServerPlayer author = level == null ? null : loadedAuthor(level, entry.getKey());
                if (author != null) {
                    OverwriteMarks.trimForStand(author);
                }
            }
        }
    }
}
