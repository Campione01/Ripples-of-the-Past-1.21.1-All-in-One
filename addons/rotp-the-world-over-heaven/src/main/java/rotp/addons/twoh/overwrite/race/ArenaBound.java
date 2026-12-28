package rotp.addons.twoh.overwrite.race;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.nbt.CompoundTag;

/**
 * Of a write that ends with his Dark Dimension.
 *
 * @param session the arena it ends with
 * @param covered the lasting write of the same kind that goes on then
 */
public record ArenaBound<T>(UUID session, Optional<T> covered) {
    private static final String SESSION = "arena";
    private static final String COVERED = "covered";

    /** Into the row of the write that ends with the arena; {@code saveWrite} makes the row of the one under it. */
    void save(CompoundTag row, Function<T, CompoundTag> saveWrite) {
        row.putUUID(SESSION, session);
        covered.ifPresent(write -> row.put(COVERED, saveWrite.apply(write)));
    }

    /** Empty for the row of a write that lasts. */
    static <T> Optional<ArenaBound<T>> load(CompoundTag row, Function<CompoundTag, Optional<T>> loadWrite) {
        return row.hasUUID(SESSION) ? Optional.of(new ArenaBound<>(row.getUUID(SESSION), loadWrite.apply(row.getCompound(COVERED))))
                : Optional.empty();
    }

    /**
     * What a new write takes over from the one that is there.
     *
     * @param former whose former state its undo gives back; empty for what is there now
     * @param added  whose price counts with its own
     * @param bound  empty if the new one lasts
     */
    record Over<T>(Optional<T> former, Optional<T> added, Optional<ArenaBound<T>> bound) {}

    /**
     * What ends with the arena stands on what lasts, and what lasts takes the place of what would have ended.
     *
     * @param there   the write that is there
     * @param session the arena the new one ends with; empty if it lasts
     */
    static <T> Over<T> over(Optional<T> there, Function<T, Optional<ArenaBound<T>>> boundOf, Optional<UUID> session) {
        var ending = there.filter(write -> boundOf.apply(write).isPresent());
        var lasting = ending.isPresent() ? ending.flatMap(boundOf).flatMap(ArenaBound::covered) : there;
        var goesOn = session.isPresent() ? ending : lasting;
        return new Over<>(goesOn.or(() -> ending), goesOn, session.map(arena -> new ArenaBound<>(arena, lasting)));
    }
}
