package rotp.addons.twoh.worldrules;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;

/** Server-thread, world-wide gamerule leases with one rollback record per key. */
final class WorldRuleGamerules {
    static final String DATA_NAME = "rotp_twoh_gamerule_journal";

    private static final Logger LOGGER = LogUtils.getLogger();
    static final SavedData.Factory<Journal> FACTORY = new SavedData.Factory<>(Journal::new, Journal::load);

    private WorldRuleGamerules() {}

    static boolean canApply(MinecraftServer server, String key, String value) {
        Rule rule = findRule(server, key);
        if (rule == null || rule.parse(value) == null) {
            return false;
        }
        Journal journal = existingJournal(server);
        Entry entry = journal == null ? null : journal.entries.get(key);
        return entry == null || entry.retired();
    }

    static void apply(MinecraftServer server, long zoneId, String key, String value) {
        Rule rule = findRule(server, key);
        String replacement = rule == null ? null : rule.parse(value);
        if (replacement == null) {
            throw new IllegalArgumentException("Invalid gamerule setting for " + key);
        }

        Journal journal = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        Entry existing = journal.entries.get(key);
        if (existing != null && !existing.retired()) {
            if (existing.zoneId() != zoneId || !existing.replacement().equals(replacement)) {
                throw new IllegalStateException("Gamerule already owned by a zone: " + key);
            }
            rule.update(server, replacement);
            return;
        }
        if (journal.entries.values().stream().anyMatch(entry -> entry.zoneId() == zoneId && !entry.retired())) {
            throw new IllegalStateException("Zone already owns a gamerule: " + zoneId);
        }

        Entry entry = new Entry(zoneId, key, rule.current().serialize(), replacement, false);
        journal.entries.put(key, entry);
        try {
            journal.write(journalPath(server), server.registryAccess());
        } catch (IOException failure) {
            if (existing == null) {
                journal.entries.remove(key);
            } else {
                journal.entries.put(key, existing);
            }
            throw new UncheckedIOException("Could not journal gamerule " + key, failure);
        }
        try {
            rule.update(server, replacement);
        } catch (RuntimeException failure) {
            journal.retire(entry);
            throw failure;
        }
    }

    /** Takes a missing lease; {@code again} also sets the value of a lease the zone already holds. */
    static boolean ensure(MinecraftServer server, long zoneId, String key, String value, boolean again) {
        boolean missing = canApply(server, key, value);
        if (missing || again && holds(server, zoneId)) {
            try {
                apply(server, zoneId, key, value);
                return missing;
            } catch (RuntimeException failure) {
                LOGGER.error("Could not resume gamerule {} for zone {}", key, zoneId, failure);
            }
        }
        return false;
    }

    static boolean holds(MinecraftServer server, long zoneId) {
        Journal journal = existingJournal(server);
        return journal != null && journal.entries.values().stream()
                .anyMatch(entry -> !entry.retired() && entry.zoneId() == zoneId);
    }

    static boolean leaseMatches(MinecraftServer server, long zoneId, String key, String value) {
        Journal journal = existingJournal(server);
        if (journal == null) return true;
        Entry keyed = journal.entries.get(key);
        if (keyed != null && !keyed.retired()) {
            return keyed.zoneId() == zoneId && keyed.replacement().equals(value);
        }
        return journal.entries.values().stream().noneMatch(entry -> !entry.retired() && entry.zoneId() == zoneId);
    }

    static void remove(MinecraftServer server, long zoneId) {
        Journal journal = existingJournal(server);
        if (journal != null) {
            journal.entries.values().stream().filter(entry -> !entry.retired() && entry.zoneId() == zoneId)
                    .findFirst().ifPresent(entry -> restore(server, journal, entry));
        }
    }

    /** Settles the leases that ended after level.dat was last saved. */
    static void recover(MinecraftServer server) {
        restoreInactive(server, id -> true, true);
    }

    static boolean reconcile(MinecraftServer server, LongPredicate activeZone) {
        return restoreInactive(server, activeZone, false);
    }

    private static boolean restoreInactive(MinecraftServer server, LongPredicate activeZone, boolean recovering) {
        Journal journal = existingJournal(server);
        if (journal == null) {
            return false;
        }
        boolean restored = false;
        for (Entry entry : journal.entries.values()) {
            if (entry.retired() ? recovering : !activeZone.test(entry.zoneId())) {
                try {
                    restore(server, journal, entry);
                    restored = true;
                } catch (RuntimeException failure) {
                    LOGGER.error("Could not restore gamerule {} for zone {}", entry.key(), entry.zoneId(), failure);
                }
            }
        }
        return restored;
    }

    private static void restore(MinecraftServer server, Journal journal, Entry entry) {
        Rule rule = findRule(server, entry.key());
        if (rule == null && !entry.retired()) {
            LOGGER.warn("[rotp_twoh] Cannot restore unregistered gamerule {} for zone {}", entry.key(), entry.zoneId());
        }
        if (rule != null && rule.acceptsOriginal(entry.previous())
                && (!entry.retired() || rule.current().serialize().equals(entry.replacement()))) {
            rule.update(server, entry.previous());
        }
        if (!entry.retired()) {
            journal.retire(entry);
        }
    }

    private static Journal existingJournal(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, DATA_NAME);
    }

    private static Path journalPath(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(DATA_NAME + ".dat");
    }

    private static boolean forbidden(String key) {
        return WorldRuleGameRuleIndex.hardExcluded(key);
    }

    private static Rule findRule(MinecraftServer server, String key) {
        if (key == null || forbidden(key)) {
            return null;
        }
        var registered = WorldRuleCatalog.registered(key);
        if (registered == null) return null;
        var value = registered.value(server.getGameRules());
        return value instanceof GameRules.BooleanValue || value instanceof GameRules.IntegerValue
                ? new Rule(value, registered.type()) : null;
    }

    private record Rule(GameRules.Value<?> current, GameRules.Type<?> type) {
        private String parse(String value) {
            if (value == null) {
                return null;
            }
            if (current instanceof GameRules.BooleanValue) {
                return isBoolean(value) ? value : null;
            }
            GameRules.IntegerValue probe = (GameRules.IntegerValue) type.createRule();
            return probe.tryDeserialize(value) ? probe.serialize() : null;
        }

        private boolean acceptsOriginal(String value) {
            if (current instanceof GameRules.BooleanValue) {
                return isBoolean(value);
            }
            try {
                Integer.parseInt(value);
                return true;
            } catch (NumberFormatException invalid) {
                return false;
            }
        }

        private void update(MinecraftServer server, String value) {
            String before = current.serialize();
            if (before.equals(value)) {
                return;
            }
            try {
                set(server, value);
            } catch (RuntimeException failure) {
                // Native setters store the value before invoking the registered callback.
                try {
                    set(server, before);
                } catch (RuntimeException rollbackFailure) {
                    if (rollbackFailure != failure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                }
                throw failure;
            }
        }

        private void set(MinecraftServer server, String value) {
            if (current instanceof GameRules.BooleanValue toggle) {
                toggle.set(Boolean.parseBoolean(value), server);
            } else if (current instanceof GameRules.IntegerValue number) {
                number.set(Integer.parseInt(value), server);
            }
        }

        private static boolean isBoolean(String value) {
            return "true".equals(value) || "false".equals(value);
        }
    }

    private record Entry(long zoneId, String key, String previous, String replacement, boolean retired) {}

    static final class Journal extends SavedData {
        private final Map<String, Entry> entries = new LinkedHashMap<>();

        private void retire(Entry entry) {
            entries.put(entry.key(), new Entry(entry.zoneId(), entry.key(), entry.previous(), entry.replacement(), true));
            setDirty();
        }

        private void write(Path path, HolderLookup.Provider registries) throws IOException {
            CompoundTag root = new CompoundTag();
            root.put("data", save(new CompoundTag(), registries));
            NbtUtils.addCurrentDataVersion(root);
            Files.createDirectories(path.getParent());
            IOUtilities.writeNbtCompressed(root, path);
            setDirty(false);
        }

        @Override
        public void save(File file, HolderLookup.Provider registries) {
            Path path = file.toPath();
            try {
                // SavedData is flushed before level.dat, so a just-restored value may still exist only in memory.
                if (entries.values().stream().anyMatch(Entry::retired)) {
                    Path levelFile = path.getParent().getParent().resolve(LevelResource.LEVEL_DATA_FILE.getId());
                    if (Files.exists(levelFile)) {
                        CompoundTag persisted = NbtIo.readCompressed(levelFile, NbtAccounter.create(104_857_600L))
                                .getCompound("Data").getCompound("GameRules");
                        if (entries.values().removeIf(entry -> entry.retired()
                                && (entry.previous().equals(entry.replacement())
                                || !entry.replacement().equals(persisted.getString(entry.key()))))) {
                            setDirty();
                        }
                    }
                }
                if (isDirty()) {
                    write(path, registries);
                }
            } catch (IOException failure) {
                LOGGER.error("Could not save the TWOH gamerule journal", failure);
            }
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag rows = new ListTag();
            for (Entry entry : entries.values()) {
                CompoundTag row = new CompoundTag();
                row.putLong("zone", entry.zoneId());
                row.putString("key", entry.key());
                row.putString("previous", entry.previous());
                row.putString("replacement", entry.replacement());
                row.putBoolean("retired", entry.retired());
                rows.add(row);
            }
            tag.put("entries", rows);
            return tag;
        }

        private static Journal load(CompoundTag tag, HolderLookup.Provider registries) {
            Journal journal = new Journal();
            for (Tag element : tag.getList("entries", Tag.TAG_COMPOUND)) {
                CompoundTag row = (CompoundTag) element;
                String key = row.getString("key");
                if (!key.isEmpty() && !forbidden(key) && row.contains("zone", Tag.TAG_LONG)
                        && row.contains("previous", Tag.TAG_STRING) && row.contains("replacement", Tag.TAG_STRING)) {
                    journal.entries.putIfAbsent(key, new Entry(row.getLong("zone"), key, row.getString("previous"),
                            row.getString("replacement"), row.getBoolean("retired")));
                }
            }
            return journal;
        }
    }
}
