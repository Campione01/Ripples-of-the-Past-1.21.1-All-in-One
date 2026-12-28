package rotp.addons.sbrextras.plate;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.sbrextras.FeatureState;

/** One race book for the entire save. Physical possession alone never changes the holder. */
public final class RaceRoster extends SavedData {
    private static final String NAME = "rotp_sbr_extras_race";
    private static final Factory<RaceRoster> FACTORY = new Factory<>(RaceRoster::new, RaceRoster::load, null);
    private final Map<String, Entry> entries = new TreeMap<>();

    public enum Result { VIEW, ENTERED, DUPLICATE, NEED_PLATE, NOT_HOLDER, OFFERED, NOT_OFFERED, TRANSFERRED, RECLAIMED, MISSING }

    public record Entry(UUID holder, UUID plate, Optional<UUID> receiver) {
        Entry(UUID holder, UUID plate) {
            this(holder, plate, Optional.empty());
        }

        public Entry withoutOffer() {
            return new Entry(holder, plate);
        }

        public static Entry load(CompoundTag row) {
            var receiver = row.hasUUID("Receiver") ? Optional.of(row.getUUID("Receiver")) : Optional.<UUID>empty();
            return new Entry(row.getUUID("Holder"), row.getUUID("Plate"), receiver);
        }

        public CompoundTag save() {
            var row = new CompoundTag();
            row.putUUID("Holder", holder);
            row.putUUID("Plate", plate);
            receiver.ifPresent(id -> row.putUUID("Receiver", id));
            return row;
        }
    }

    public static RaceRoster get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Looking at an unregistered plate must not create a race book. */
    @Nullable
    public static RaceRoster existing(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, NAME);
    }

    public Map<String, Entry> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public static RaceRoster load(CompoundTag tag, HolderLookup.Provider registries) {
        var roster = new RaceRoster();
        var rows = tag.getCompound("Numbers");
        for (String number : rows.getAllKeys()) {
            roster.entries.put(number, Entry.load(rows.getCompound(number)));
        }
        return roster;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var rows = new CompoundTag();
        entries.forEach((number, entry) -> rows.put(number, entry.save()));
        tag.put("Numbers", rows);
        return tag;
    }

    public Result enter(FeatureState state, UUID rider, ItemStack held) {
        if (!held.is(PlateFeature.ITEM.get())) {
            return Result.NEED_PLATE;
        }
        if (!state.uniqueNumbers()) {
            return Result.ENTERED;
        }
        NumberPlate face = NumberPlate.get(held);
        String number = face.number();
        Entry current = entries.get(number);
        if (current != null) {
            return current.holder().equals(rider) && face.registration().equals(Optional.of(current.plate()))
                    ? Result.ENTERED : Result.DUPLICATE;
        }
        String old = registeredNumber(face);
        if (old != null) {
            // The face changed while uniqueness was off. Reconcile only on explicit entry.
            if (!entries.get(old).holder().equals(rider)) {
                return Result.NOT_HOLDER;
            }
            move(old, number);
        } else {
            UUID id = UUID.randomUUID();
            NumberPlate.set(held, face.register(id));
            entries.put(number, new Entry(rider, id));
            setDirty();
        }
        return Result.ENTERED;
    }

    @Nullable
    public String registeredNumber(NumberPlate face) {
        if (face.registration().isEmpty()) {
            return null;
        }
        UUID id = face.registration().get();
        for (var row : entries.entrySet()) {
            if (row.getValue().plate().equals(id)) {
                return row.getKey();
            }
        }
        return null;
    }

    /** Spare plates can display any number. Only a registered plate moves a reservation. */
    public boolean renumber(FeatureState state, NumberPlate face, String next, boolean commit) {
        return renumber(state, face, next, commit, null);
    }

    /** As above, and a rider other than the reservation's holder (the actor, when one acts) cannot move it. */
    public boolean renumber(FeatureState state, NumberPlate face, String next, boolean commit, @Nullable UUID actor) {
        if (!state.uniqueNumbers()) {
            return true;
        }
        String old = registeredNumber(face);
        if (old == null || old.equals(next)) {
            return true;
        }
        if (actor != null && !entries.get(old).holder().equals(actor)) {
            return false;
        }
        if (entries.containsKey(next)) {
            return false;
        }
        if (commit) {
            move(old, next);
        }
        return true;
    }

    private void move(String old, String next) {
        Entry entry = entries.get(old);
        entries.put(next, entry.withoutOffer());
        entries.remove(old);
        setDirty();
    }

    /** Compare both reservations before publishing the new face to the physical slot and trackers. */
    public boolean moveWithPlate(String from, Entry expected, String to, Entry replacement, BooleanSupplier publish) {
        if (!NumberPlate.valid(to) || !expected.equals(entries.get(from)) || entries.containsKey(to)
                || !expected.withoutOffer().equals(replacement.withoutOffer())) {
            return false;
        }
        entries.remove(from);
        entries.put(to, replacement);
        boolean committed = false;
        try {
            committed = publish.getAsBoolean();
            if (committed) {
                setDirty();
            }
            return committed;
        } finally {
            if (!committed) {
                entries.remove(to);
                entries.put(from, expected);
            }
        }
    }

    public Result offer(UUID holder, String number, UUID receiver) {
        Entry entry = entries.get(number);
        if (entry == null) {
            return Result.MISSING;
        }
        if (!entry.holder().equals(holder)) {
            return Result.NOT_HOLDER;
        }
        entries.put(number, new Entry(holder, entry.plate(), Optional.of(receiver)));
        setDirty();
        return Result.OFFERED;
    }

    public Result confirm(UUID receiver, String number, ItemStack held) {
        Entry entry = entries.get(number);
        if (entry == null || !entry.receiver().equals(Optional.of(receiver))) {
            return Result.NOT_OFFERED;
        }
        if (!held.is(PlateFeature.ITEM.get()) || !NumberPlate.get(held).number().equals(number)
                || !NumberPlate.get(held).registration().equals(Optional.of(entry.plate()))) {
            return Result.NEED_PLATE;
        }
        entries.put(number, new Entry(receiver, entry.plate()));
        setDirty();
        return Result.TRANSFERRED;
    }

    public Result reclaim(UUID requester, String number, boolean owner) {
        Entry entry = entries.get(number);
        if (entry == null) {
            return Result.MISSING;
        }
        if (!owner && !entry.holder().equals(requester)) {
            return Result.NOT_HOLDER;
        }
        entries.remove(number);
        setDirty();
        return Result.RECLAIMED;
    }
}
