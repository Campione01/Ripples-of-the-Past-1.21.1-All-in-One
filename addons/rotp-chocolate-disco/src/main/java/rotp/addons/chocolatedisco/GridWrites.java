package rotp.addons.chocolatedisco;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import rotp.core.api.overwrite.OverwriteLifecycle;

/** Ordered layers belong to one manifestation. Undoing a record exposes any earlier live grant. */
final class GridWrites {
    record Change(String mode, UUID record, long until, int extra, @Nullable BlockPos destination) {}

    private UUID generation = UUID.randomUUID();
    private final LinkedHashMap<UUID, Change> active = new LinkedHashMap<>();
    private UUID pending;

    UUID generation() { return generation; }
    @Nullable UUID pending() { return pending; }
    boolean has(String mode) { return get(mode) != null; }

    @Nullable Change get(String mode) {
        if (active.isEmpty()) return null;
        for (Change change : active.reversed().values()) {
            if (change.mode().equals(mode)) return change;
        }
        return null;
    }

    boolean owns(UUID record, String mode) {
        Change change = active.get(record);
        return change != null && change.mode().equals(mode);
    }

    void put(Change change) {
        active.put(change.record(), change);
    }

    void clear(UUID record) {
        active.remove(record);
    }

    void prepareDump(ServerLevel level) {
        finishDump(level);
        pending = UUID.randomUUID();
    }

    void finishDump(ServerLevel level) {
        if (pending == null) return;
        pending = null;
        for (var change : List.copyOf(active.values())) {
            if (change.mode().equals("dump")) {
                clear(change.record());
                complete(level, change);
            }
        }
    }

    private static void complete(ServerLevel level, Change change) {
        OverwriteLifecycle.complete(level.getServer(), GridProvider.HANDLER, change.record());
    }

    void end(ServerLevel level) {
        // A single grid ending cannot retire a field's other live participants.
        for (var change : List.copyOf(active.values())) {
            if (!change.mode().equals("suppress") && !change.mode().equals("redirect")) complete(level, change);
        }
        active.clear();
    }

    boolean expire(ServerLevel level) {
        if (active.isEmpty()) return false;
        long now = level.getServer().overworld().getGameTime();
        return active.values().removeIf(change -> now >= change.until());
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("Generation", generation);
        if (pending != null) tag.putUUID("Pending", pending);
        var changes = new ListTag();
        for (Change change : active.values()) {
            var entry = new CompoundTag();
            entry.putString("Mode", change.mode());
            entry.putUUID("Record", change.record());
            entry.putLong("Until", change.until());
            entry.putInt("Extra", change.extra());
            if (change.destination() != null) entry.putLong("Destination", change.destination().asLong());
            changes.add(entry);
        }
        tag.put("Changes", changes);
        return tag;
    }

    void load(CompoundTag tag) {
        if (tag.hasUUID("Generation")) generation = tag.getUUID("Generation");
        pending = tag.hasUUID("Pending") ? tag.getUUID("Pending") : null;
        var changes = tag.getList("Changes", Tag.TAG_COMPOUND);
        for (int i = 0; i < changes.size(); i++) {
            var entry = changes.getCompound(i);
            put(new Change(entry.getString("Mode"), entry.getUUID("Record"), entry.getLong("Until"),
                    entry.getInt("Extra"), entry.contains("Destination") ? BlockPos.of(entry.getLong("Destination")) : null));
        }
    }
}
