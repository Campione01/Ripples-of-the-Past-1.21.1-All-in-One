package rotp.addons.twoh.overwrite.past;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.google.common.base.Suppliers;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * What one being suffered and did, the last thing at the end. It lies on the being itself, see {@link PastLogs}; only
 * the server thread touches it.
 *
 * <p>The game saves a being often, and mostly nothing has happened to it since. So a line is replaced and never changed,
 * and keeps its saved form as long as it stands here.
 */
public final class PastLog {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NEXT = "next";
    static final String ENTRIES = "entries";
    static final String REWRITES = "rewrites";
    /** The saved form of a line that cannot be saved. */
    private static final byte[] NONE = {};

    private int next = 1;
    private final List<PastEntry> entries = new ArrayList<>();
    private final List<PastRewrite> rewrites = new ArrayList<>();
    /** By the line itself. Neither this map nor what is in it changes any more: a save makes a new one. */
    private Map<Object, byte[]> saved = Map.of();

    PastLog() {}

    static PastLog load(CompoundTag tag, HolderLookup.Provider registries) {
        var log = new PastLog();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var read = new IdentityHashMap<Object, byte[]>();
        log.next = Math.max(1, tag.getInt(NEXT));
        load(tag.getList(ENTRIES, Tag.TAG_BYTE_ARRAY), PastEntry.CODEC, ops, log.entries, read);
        load(tag.getList(REWRITES, Tag.TAG_BYTE_ARRAY), PastRewrite.CODEC, ops, log.rewrites, read);
        log.saved = read;
        return log;
    }

    /** A line of a mod that is gone, or of a broken save, costs that line and not the whole past. */
    private static <T> void load(ListTag lines, Codec<T> codec, DynamicOps<Tag> ops, List<T> into, Map<Object, byte[]> read) {
        for (Tag line : lines) {
            byte[] bytes = ((ByteArrayTag) line).getAsByteArray();
            try (var input = new DataInputStream(new ByteArrayInputStream(bytes))) {
                codec.parse(ops, NbtIo.read(input)).resultOrPartial(error -> LOGGER.warn("A line of a past cannot be read: {}", error))
                        .ifPresent(value -> {
                            into.add(value);
                            read.put(value, bytes);
                        });
            } catch (IOException | RuntimeException broken) {
                LOGGER.warn("A line of a past cannot be read", broken);
            }
        }
    }

    CompoundTag save(HolderLookup.Provider registries) {
        Supplier<DynamicOps<Tag>> ops = Suppliers.memoize(() -> registries.createSerializationContext(NbtOps.INSTANCE));
        var written = new IdentityHashMap<Object, byte[]>();
        var tag = new CompoundTag();
        tag.putInt(NEXT, next);
        tag.put(ENTRIES, save(entries, PastEntry.CODEC, ops, written));
        if (!rewrites.isEmpty()) tag.put(REWRITES, save(rewrites, PastRewrite.CODEC, ops, written));
        saved = written;
        return tag;
    }

    private <T> ListTag save(List<T> lines, Codec<T> codec, Supplier<DynamicOps<Tag>> ops, Map<Object, byte[]> written) {
        var list = new ListTag();
        for (T line : lines) {
            byte[] bytes = saved.get(line);
            if (bytes == null) bytes = bytes(line, codec, ops.get());
            written.put(line, bytes);
            if (bytes != NONE) list.add(new ByteArrayTag(bytes));
        }
        return list;
    }

    private static <T> byte[] bytes(T line, Codec<T> codec, DynamicOps<Tag> ops) {
        Tag tag = codec.encodeStart(ops, line).resultOrPartial(error -> LOGGER.warn("A line of a past cannot be saved: {}", error))
                .orElse(null);
        if (!(tag instanceof CompoundTag compound)) return NONE;
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            NbtIo.write(compound, output);
        } catch (IOException broken) {
            LOGGER.warn("A line of a past cannot be saved", broken);
            return NONE;
        }
        return bytes.toByteArray();
    }

    /**
     * The same past for a body that is kept, without the bodies and craters in it, or bodies would lie in bodies. What was
     * rewritten in it stays when that body comes back, though the ledger let go of it when that life ended.
     */
    PastLog forBody() {
        var log = new PastLog();
        log.next = next;
        for (PastEntry entry : entries) {
            PastDeed light = PastWeight.withoutBodies(entry.deed());
            log.entries.add(light == entry.deed() ? entry : entry.with(light));
        }
        for (PastRewrite rewrite : rewrites) log.rewrites.add(rewrite.settle());
        log.saved = saved;
        return log;
    }

    public boolean isEmpty() {
        return entries.isEmpty() && rewrites.isEmpty();
    }

    /** Oldest first. */
    public List<PastEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** In the order in which they were written. */
    public List<PastRewrite> rewrites() {
        return Collections.unmodifiableList(rewrites);
    }

    @Nullable
    PastEntry entry(int key) {
        return newest(entry -> entry.key() == key);
    }

    @Nullable
    PastEntry newest(Predicate<PastEntry> which) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (which.test(entries.get(i))) return entries.get(i);
        }
        return null;
    }

    /** The one that counts: a later rewrite lies over an earlier one. */
    @Nullable
    PastRewrite rewriteOf(PastSubject subject) {
        for (int i = rewrites.size() - 1; i >= 0; i--) {
            if (rewrites.get(i).subject().equals(subject)) return rewrites.get(i);
        }
        return null;
    }

    /** The rewrite that says whose this being is, or that it is nobody's. */
    @Nullable
    PastRewrite tie() {
        return tie(rewrite -> true);
    }

    @Nullable
    PastRewrite tie(Predicate<PastRewrite> which) {
        if (rewrites.isEmpty()) return null;
        var told = new HashSet<PastSubject>();
        for (PastRewrite rewrite : rewrites.reversed()) {
            // On each line only the last word counts, and that may be about something else.
            if (which.test(rewrite) && told.add(rewrite.subject()) && rewrite.decidesMaster()) return rewrite;
        }
        return null;
    }

    /** Whether the same has happened again since. */
    boolean isOutdone(PastEntry entry) {
        PastEntry last = newest(line -> line.deed().type() == entry.deed().type() && line.undoneBy().isEmpty());
        return last != null && last.key() != entry.key();
    }

    boolean isRewritten(PastEntry entry) {
        for (PastRewrite rewrite : rewrites) {
            if (rewrite.subject().key() == entry.key()) return true;
        }
        return false;
    }

    /**
     * Adds what just happened, to the entry it goes on with or as one of its own.
     *
     * @param room how many ordinary entries this being may have
     * @return the entry that holds it now
     */
    PastEntry add(PastEntry entry, PastRules rules, int room) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            PastEntry earlier = entries.get(i);
            PastEntry joined = PastJoin.join(earlier, entry, rules.join());
            if (joined != null && !isRewritten(earlier)) {
                entries.remove(i);
                entries.add(joined);
                return joined;
            }
        }
        PastEntry added = entry.withKey(next++);
        entries.add(added);
        forgetOld(entry.until() - rules.log().keepTicks());
        while (ordinary() > room) entries.remove(leastMissed(room, rules.log().largestShare()));
        limitWeight(rules.log().weightMaxBytes());
        return added;
    }

    void replace(PastEntry entry) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).key() == entry.key()) {
                entries.set(i, entry);
                return;
            }
        }
    }

    /** Puts a changed entry at the end, where the last thing stands. */
    void renew(PastEntry entry) {
        entries.removeIf(known -> known.key() == entry.key());
        entries.add(entry);
    }

    void remove(PastEntry entry) {
        entries.removeIf(known -> known.key() == entry.key());
    }

    /** Lets go of the ordinary entries that were over before this time. */
    void forgetOld(long gameTime) {
        entries.removeIf(entry -> isOrdinary(entry) && entry.until() < gameTime);
    }

    private boolean isOrdinary(PastEntry entry) {
        return !entry.deed().milestone() && !isRewritten(entry);
    }

    private int ordinary() {
        int count = 0;
        for (PastEntry entry : entries) {
            if (isOrdinary(entry)) count++;
        }
        return count;
    }

    /** The oldest one; but a kind that fills more than its share, such as the blocks of somebody who digs, gives first. */
    private int leastMissed(int room, double largestShare) {
        Map<PastKind, Integer> counts = new EnumMap<>(PastKind.class);
        PastKind most = null;
        int oldest = -1;
        for (int i = 0; i < entries.size(); i++) {
            PastEntry entry = entries.get(i);
            if (!isOrdinary(entry)) continue;
            if (oldest < 0) oldest = i;
            int count = counts.merge(entry.kind(), 1, Integer::sum);
            if (most == null || count > counts.get(most)) most = entry.kind();
        }
        if (most == null || counts.get(most) <= room * largestShare) return oldest;
        for (int i = oldest; i < entries.size(); i++) {
            if (entries.get(i).kind() == most && isOrdinary(entries.get(i))) return i;
        }
        return oldest;
    }

    /** What is over the limit keeps its words and loses its heavy things, the oldest ordinary ones first. */
    private void limitWeight(int mostBytes) {
        int bytes = 0;
        for (PastEntry entry : entries) bytes += PastWeight.of(entry.deed());
        for (boolean milestones : new boolean[] { false, true }) {
            for (int i = 0; i < entries.size() && bytes > mostBytes; i++) {
                PastEntry entry = entries.get(i);
                int size = PastWeight.of(entry.deed());
                if (size == 0 || entry.deed().milestone() != milestones || i == entries.size() - 1) continue;
                entries.set(i, entry.with(PastWeight.without(entry.deed())));
                bytes -= size;
            }
        }
    }

    void write(PastRewrite rewrite) {
        rewrites.add(rewrite);
    }

    /** These entries hang on something that this rewrite took away. */
    void noLongerHolds(Predicate<PastEntry> which, UUID record) {
        entries.replaceAll(entry -> entry.undoneBy().isEmpty() && which.test(entry) ? entry.undoneBy(Optional.of(record)) : entry);
    }

    /** The life that they were written in ends, and their rows in the ledger with it. What they say stays true. */
    void settle() {
        rewrites.replaceAll(PastRewrite::settle);
    }

    /** Puts what becomes of the rewrite of this record in its place. */
    void change(UUID record, UnaryOperator<PastRewrite> how) {
        rewrites.replaceAll(rewrite -> rewrite.record().equals(record) ? how.apply(rewrite) : rewrite);
    }

    /** Lets go of rewrites that were undone or ended while this being was somewhere else. */
    void forgetUndone(MinecraftServer server) {
        for (PastRewrite rewrite : List.copyOf(rewrites)) {
            if (!rewrite.stands(server)) unwrite(rewrite.record());
        }
    }

    /** The rewrite of this record is gone: what it stood on is as it was, and what hung on that holds again. */
    boolean unwrite(UUID record) {
        entries.replaceAll(entry -> entry.undoneBy().filter(record::equals).isPresent() ? entry.undoneBy(Optional.empty()) : entry);
        return rewrites.removeIf(rewrite -> rewrite.record().equals(record));
    }
}
