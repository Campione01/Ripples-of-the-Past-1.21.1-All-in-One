package rotp.addons.twoh.overwrite;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.OverwriteStates.Ledger;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.RestoreContext.Reason;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Separate indexes keep attachment reconciliation from pruning a world write or one member of a group. */
class ExternalLedgerIndex {
    private static final String KEY = "rotp_twoh:external_overwrites";

    final Ledger ledger;
    final Map<UUID, ExternalLedgerRecord> rows = new LinkedHashMap<>();
    final Map<UUID, Reason> pending = new HashMap<>();
    final Set<UUID> ticking = new HashSet<>();
    /** In-memory backoff after a failed automatic teardown or member expiry: next game tick and current delay. */
    final Map<UUID, long[]> retries = new HashMap<>();
    private final Map<UUID, Set<UUID>> byAuthor = new HashMap<>();
    private final Map<UUID, Set<UUID>> byTarget = new HashMap<>();
    private final Map<SubjectRef.Area, Set<UUID>> byArea = new HashMap<>();
    private final Map<UUID, UUID> suspendedBy = new HashMap<>();
    private final Map<UUID, Set<UUID>> coveredBy = new HashMap<>();
    private final List<CompoundTag> unread = new ArrayList<>();

    ExternalLedgerIndex(Ledger ledger) {
        this.ledger = ledger;
    }

    void load(CompoundTag saved) {
        for (Tag value : saved.getList(KEY, Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) value;
            try {
                var row = ExternalLedgerCodec.load(tag);
                Reason retry = tag.contains("pending") ? Reason.valueOf(tag.getString("pending")) : null;
                if (used(row.id()) || row.covered().contains(row.id()) || row.suspended() != null
                        && (used(row.suspended().id()) || row.suspended().id().equals(row.id())
                        || !ExternalLedger.validDependency(row))) {
                    throw new IllegalArgumentException("Conflicting overwrite identity");
                }
                index(row);
                if (retry != null) pending.put(row.id(), retry);
            } catch (RuntimeException failure) {
                // Isolate malformed or future host metadata. Never rewrite its receipt or discard unrelated rows.
                unread.add(tag.copy());
                LogUtils.getLogger().warn("Keeping an unreadable external overwrite for a compatible host", failure);
            }
        }
    }

    void save(CompoundTag saved) {
        var ended = ledger.heldBack();
        if (rows.isEmpty() && unread.isEmpty() && ended.isEmpty()) {
            saved.remove(KEY);
            return;
        }
        // The world on the disk is the one from before the oldest change it does not know yet, and these come newest first.
        var saves = new LinkedHashMap<>(rows);
        for (var row : ended) saves.put(row.id(), row);
        var list = new ListTag();
        for (var row : saves.values()) {
            var tag = ExternalLedgerCodec.save(row);
            var reason = pending.get(row.id());
            if (reason != null) tag.putString("pending", reason.name());
            list.add(tag);
        }
        for (var tag : unread) list.add(tag.copy());
        saved.put(KEY, list);
    }

    private static <K> void add(Map<K, Set<UUID>> index, K key, UUID value) {
        index.computeIfAbsent(key, ignored -> new HashSet<>()).add(value);
    }

    private static <K> void remove(Map<K, Set<UUID>> index, K key, UUID value) {
        var ids = index.get(key);
        if (ids != null && ids.remove(value) && ids.isEmpty()) index.remove(key);
    }

    boolean used(UUID id) {
        return ledger.hasLocal(id) || rows.containsKey(id) || suspendedBy.containsKey(id);
    }

    void index(ExternalLedgerRecord row) {
        rows.put(row.id(), row);
        add(byAuthor, row.author(), row.id());
        for (UUID entity : row.entities()) add(byTarget, entity, row.id());
        for (var part : row.participants()) {
            if (part.subject() instanceof SubjectRef.Area area) add(byArea, area, row.id());
        }
        if (row.suspended() != null) {
            suspendedBy.put(row.suspended().id(), row.id());
            add(byAuthor, row.suspended().author(), row.suspended().id());
        }
        for (UUID prior : row.covered()) add(coveredBy, prior, row.id());
        if (row.expires().isPresent() || row.session().isPresent() || row.intent() == Intent.HOSTILE
                || row.participants().stream().anyMatch(part -> part.durationTicks().isPresent())) {
            ticking.add(row.id());
        }
    }

    void unindex(ExternalLedgerRecord row) {
        rows.remove(row.id());
        remove(byAuthor, row.author(), row.id());
        for (UUID entity : row.entities()) remove(byTarget, entity, row.id());
        for (var part : row.participants()) {
            if (part.subject() instanceof SubjectRef.Area area) remove(byArea, area, row.id());
        }
        if (row.suspended() != null) {
            suspendedBy.remove(row.suspended().id());
            remove(byAuthor, row.suspended().author(), row.suspended().id());
        }
        for (UUID prior : row.covered()) remove(coveredBy, prior, row.id());
        ticking.remove(row.id());
        pending.remove(row.id());
        retries.remove(row.id());
        ledger.setDirty();
    }

    /** The thing on the disk still has what this former row tells, until the world is saved. Its owner is asked at the next start. */
    void holdBack(ExternalLedgerRecord row) {
        // The write that this one had suspended is on record again itself, and one of the two would be unreadable.
        if (row.suspended() == null) ledger.givenBack(row.id(), row);
    }

    Set<UUID> targets(UUID entity) {
        return byTarget.getOrDefault(entity, Set.of());
    }

    Set<UUID> associated(UUID entity) {
        var ids = new HashSet<>(targets(entity));
        for (var id : byAuthor.getOrDefault(entity, Set.of())) ids.add(suspendedBy.getOrDefault(id, id));
        return ids;
    }

    @Nullable ExternalLedgerRecord relief(UUID suppression) {
        return rows.get(suspendedBy.get(suppression));
    }

    boolean covered(UUID id) {
        return coveredBy.containsKey(id);
    }

    int authorCount(UUID author) {
        var ids = byAuthor.getOrDefault(author, Set.of());
        return coveredBy.isEmpty() ? ids.size() : (int) ids.stream().filter(id -> !covered(id)).count();
    }

    Collection<AuthoredRecord> authored(UUID author) {
        var result = new ArrayList<AuthoredRecord>();
        for (var id : byAuthor.getOrDefault(author, Set.of())) {
            if (covered(id)) continue;
            var row = rows.get(id);
            result.add(row == null ? relief(id).suspendedRow() : row.authored());
        }
        return result;
    }

    Stream<AuthoredRecord> everyone() {
        return byAuthor.keySet().stream().flatMap(author -> authored(author).stream());
    }

    @Nullable StateRecord visible(UUID target, UUID id, long now) {
        var row = rows.get(id);
        return row == null || covered(id) ? null : row.projection(target, now);
    }

    List<StateRecord> visible(UUID target, long now) {
        return targets(target).stream().map(id -> visible(target, id, now)).filter(Objects::nonNull)
                .sorted(Comparator.comparing(StateRecord::id)).toList();
    }

    long targetCount(UUID target, long now) {
        return targets(target).stream().filter(id -> visible(target, id, now) != null).count();
    }

    long targetCount(SubjectRef.Area area) {
        return byArea.getOrDefault(area, Set.of()).stream().filter(id -> !covered(id)).count();
    }

    private record Field(SubjectRef subject, ResourceLocation key) {}

    private static Set<Field> fields(List<WritePlan.Participant> parts) {
        var fields = new HashSet<Field>();
        for (var part : parts) fields.add(new Field(part.subject(), part.conflictKey()));
        return fields;
    }

    /** Cover only matching fields of a complete group. A native generation is evidence, not the field's identity. */
    Set<UUID> priorLayers(WriteRequest request, WritePlan.Ready plan) {
        var first = plan.participants().getFirst().subject();
        var candidates = first instanceof SubjectRef.Area area ? byArea.getOrDefault(area, Set.of())
                : targets(ExternalLedgerRecord.entities(first).findFirst().orElseThrow());
        if (candidates.isEmpty()) return Set.of();
        var fields = fields(plan.participants());
        var result = new HashSet<UUID>();
        for (UUID id : candidates) {
            var row = rows.get(id);
            if (covered(id) || pending.containsKey(id) || row.suspended() != null
                    || !row.handler().equals(request.handlerId()) || !row.operation().equals(request.operationId())
                    || !fields.equals(fields(row.participants()))) continue;
            result.add(id);
        }
        return result;
    }
}
