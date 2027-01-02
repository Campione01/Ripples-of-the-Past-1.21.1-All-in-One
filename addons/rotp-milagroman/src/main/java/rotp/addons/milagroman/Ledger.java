package rotp.addons.milagroman;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The one place that says who the host is and which money is theirs. Saved with the server. Whoever moves money asks here
 * first and writes it down here; a stack only carries the number to look it up by.
 *
 * <p>Fetch it with {@link #get} each time: a rewind of the whole world puts another one in its place.</p>
 */
final class Ledger extends SavedData {
    private static final Factory<Ledger> FACTORY = new Factory<>(Ledger::new, Ledger::load, null);
    private static final String FILE = "milagroman_curse";
    /** How many hosts back the money can be given. */
    private static final int MAX_ABOVE = 64;

    private static final String STATE = "State";
    private static final String REVISION = "Revision";

    /** Money that is not in the host's bag. */
    static final class Out {
        final int note;
        final Money kind;
        int count;
        /** Game time at which it is back with the host. */
        final long due;
        /** Whether something comes on top then. */
        final boolean grows;
        /** Who has taken it, if anybody has. */
        @Nullable final UUID taker;
        final List<Place> places;

        Out(int note, Money kind, int count, long due, boolean grows, @Nullable UUID taker, List<Place> places) {
            this.note = note;
            this.kind = kind;
            this.count = count;
            this.due = due;
            this.grows = grows;
            this.taker = taker;
            this.places = new ArrayList<>(places);
        }

        Out dueAt(long gameTime) {
            return new Out(note, kind, count, gameTime, grows, taker, places);
        }

        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putInt("Note", note);
            tag.putString("Kind", kind.name());
            tag.putInt("Count", count);
            tag.putLong("Due", due);
            tag.putBoolean("Grows", grows);
            if (taker != null) tag.putUUID("Taker", taker);
            var list = new ListTag();
            places.forEach(place -> list.add(place.save()));
            tag.put("Places", list);
            return tag;
        }

        private static Out load(CompoundTag tag) {
            var places = new ArrayList<Place>();
            for (Tag place : tag.getList("Places", Tag.TAG_COMPOUND)) places.add(Place.load((CompoundTag) place));
            return new Out(tag.getInt("Note"), Money.valueOf(tag.getString("Kind")), tag.getInt("Count"), tag.getLong("Due"),
                    tag.getBoolean("Grows"), tag.hasUUID("Taker") ? tag.getUUID("Taker") : null, places);
        }
    }

    // These two only ever grow, also when the host goes back in time without the server.
    private int lastNote;
    private long revision;
    /** Under which ids whoever this world belongs to has played it before. It stays so, whoever goes back in time. */
    private final Set<UUID> formerIds = new HashSet<>();

    @Nullable private UUID host;
    private String hostName = "";
    private long serial;
    private long hostSince;
    /** The villager the host has it from, if it came from one. */
    @Nullable UUID origin;
    /** The hosts before, the last one at the end. */
    final List<UUID> above = new ArrayList<>();
    int transfers;
    int bagNote;
    int[] bag = new int[Money.KINDS];
    final List<Out> outs = new ArrayList<>();
    long lastGrowth;
    /** When the host was last seen, by the clock on the wall in milliseconds. */
    long lastSeenMillis;
    private long tradeDayStart;
    private int tradesToday;
    private final Map<UUID, Long> tradedWith = new HashMap<>();
    /** The one villager who is cursed while nobody is the host. */
    @Nullable UUID villager;

    /** Whether the host's own copy is older than this. */
    boolean copyIsOld;

    static Ledger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    static long time(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    @Nullable
    UUID host() {
        return host;
    }

    String hostName() {
        return hostName;
    }

    boolean isHost(@Nullable UUID id) {
        return id != null && id.equals(host);
    }

    long serial() {
        return serial;
    }

    long hostSince() {
        return hostSince;
    }

    long revision() {
        return revision;
    }

    /** Whether there has ever been cursed money in this world. */
    boolean knowsMoney() {
        return lastNote > 0;
    }

    int nextNote() {
        return ++lastNote;
    }

    void addFormerId(UUID id) {
        if (formerIds.add(id)) setDirty();
    }

    Set<UUID> formerIds() {
        return Collections.unmodifiableSet(formerIds);
    }

    MoneyMark bagMark() {
        return new MoneyMark(serial, bagNote);
    }

    void changed() {
        revision++;
        copyIsOld = true;
        setDirty();
    }

    void begin(UUID newHost, String name, long gameTime, @Nullable UUID fromVillager, List<UUID> before, RandomSource random) {
        end();
        host = newHost;
        hostName = name;
        do {
            serial = random.nextLong();
        } while (serial == MoneyMark.NOBODYS);
        hostSince = lastGrowth = gameTime;
        origin = fromVillager;
        above.addAll(before.subList(Math.max(0, before.size() - MAX_ABOVE), before.size()));
        bagNote = nextNote();
        lastSeenMillis = System.currentTimeMillis();
        changed();
    }

    /**
     * Nobody is the host any more; all money there is is worth nothing. The day of the traders goes on, or two players could
     * open every trader again by passing the curse to and fro.
     */
    void end() {
        host = null;
        hostName = "";
        serial = MoneyMark.NOBODYS;
        origin = null;
        villager = null;
        above.clear();
        transfers = 0;
        bag = new int[Money.KINDS];
        outs.clear();
        changed();
    }

    @Nullable
    Out out(int note, Money kind) {
        for (Out out : outs) {
            if (out.note == note && out.kind == kind) return out;
        }
        return null;
    }

    /** Whether this money is worth anything. */
    boolean isGood(@Nullable MoneyMark mark, @Nullable Money kind) {
        return mark != null && kind != null && host != null && mark.serial() == serial
                && (mark.note() == bagNote || out(mark.note(), kind) != null);
    }

    void take(Out out, int count) {
        out.count -= count;
        if (out.count <= 0) outs.remove(out);
    }

    // -- One trade a day with each trader -----------------------------------------------------------------------------------

    boolean mayTrade(UUID trader, long gameTime) {
        Long last = tradedWith.get(trader);
        return (last == null || gameTime - last >= MilagromanConfig.DAY_TICKS)
                && (gameTime - tradeDayStart >= MilagromanConfig.DAY_TICKS || tradesToday < MilagromanConfig.TRADES_PER_DAY.get())
                && MilagromanConfig.TRADES_PER_DAY.get() > 0;
    }

    /** Whether this host has spent any of the money yet. The list alone does not say so: it outlives the hosts before. */
    boolean hostHasSpent() {
        return host != null && tradedWith.values().stream().anyMatch(time -> time >= hostSince);
    }

    void traded(UUID trader, long gameTime) {
        if (gameTime - tradeDayStart >= MilagromanConfig.DAY_TICKS) {
            tradeDayStart = gameTime;
            tradesToday = 0;
        }
        tradesToday++;
        tradedWith.values().removeIf(last -> gameTime - last >= MilagromanConfig.DAY_TICKS);
        tradedWith.put(trader, gameTime);
        changed();
    }

    // -- Saving -------------------------------------------------------------------------------------------------------------

    /** What goes back with the host: everything but the two numbers that only grow. */
    CompoundTag copyForHost() {
        var copy = new CompoundTag();
        copy.putLong(REVISION, revision);
        copy.put(STATE, saveState());
        copyIsOld = false;
        return copy;
    }

    static long revisionOf(CompoundTag copy) {
        return copy.getLong(REVISION);
    }

    static long serialOf(CompoundTag copy) {
        return copy.getCompound(STATE).getLong("Serial");
    }

    void takeBack(CompoundTag copy) {
        loadState(copy.getCompound(STATE));
        changed();
    }

    private CompoundTag saveState() {
        var tag = new CompoundTag();
        if (host != null) tag.putUUID("Host", host);
        tag.putString("HostName", hostName);
        tag.putLong("Serial", serial);
        tag.putLong("Since", hostSince);
        if (origin != null) tag.putUUID("Origin", origin);
        var before = new ListTag();
        above.forEach(id -> before.add(NbtUtils.createUUID(id)));
        tag.put("Above", before);
        tag.putInt("Transfers", transfers);
        tag.putInt("BagNote", bagNote);
        tag.putIntArray("Bag", bag.clone());
        var list = new ListTag();
        outs.forEach(out -> list.add(out.save()));
        tag.put("Outs", list);
        tag.putLong("LastGrowth", lastGrowth);
        tag.putLong("LastSeen", lastSeenMillis);
        tag.putLong("TradeDay", tradeDayStart);
        tag.putInt("Trades", tradesToday);
        var traders = new CompoundTag();
        tradedWith.forEach((id, time) -> traders.putLong(id.toString(), time));
        tag.put("Traders", traders);
        if (villager != null) tag.putUUID("Villager", villager);
        return tag;
    }

    private void loadState(CompoundTag tag) {
        host = tag.hasUUID("Host") ? tag.getUUID("Host") : null;
        hostName = tag.getString("HostName");
        serial = tag.getLong("Serial");
        hostSince = tag.getLong("Since");
        origin = tag.hasUUID("Origin") ? tag.getUUID("Origin") : null;
        above.clear();
        for (Tag id : tag.getList("Above", Tag.TAG_INT_ARRAY)) above.add(NbtUtils.loadUUID(id));
        transfers = tag.getInt("Transfers");
        bagNote = tag.getInt("BagNote");
        int[] counts = tag.getIntArray("Bag");
        bag = new int[Money.KINDS];
        System.arraycopy(counts, 0, bag, 0, Math.min(counts.length, bag.length));
        outs.clear();
        for (Tag out : tag.getList("Outs", Tag.TAG_COMPOUND)) outs.add(Out.load((CompoundTag) out));
        lastGrowth = tag.getLong("LastGrowth");
        lastSeenMillis = tag.getLong("LastSeen");
        tradeDayStart = tag.getLong("TradeDay");
        tradesToday = tag.getInt("Trades");
        tradedWith.clear();
        var traders = tag.getCompound("Traders");
        for (String id : traders.getAllKeys()) tradedWith.put(UUID.fromString(id), traders.getLong(id));
        villager = tag.hasUUID("Villager") ? tag.getUUID("Villager") : null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("LastNote", lastNote);
        tag.putLong(REVISION, revision);
        var former = new ListTag();
        formerIds.forEach(id -> former.add(NbtUtils.createUUID(id)));
        tag.put("FormerIds", former);
        tag.put(STATE, saveState());
        return tag;
    }

    private static Ledger load(CompoundTag tag, HolderLookup.Provider registries) {
        var ledger = new Ledger();
        ledger.lastNote = tag.getInt("LastNote");
        ledger.revision = tag.getLong(REVISION);
        for (Tag id : tag.getList("FormerIds", Tag.TAG_INT_ARRAY)) ledger.formerIds.add(NbtUtils.loadUUID(id));
        ledger.loadState(tag.getCompound(STATE));
        return ledger;
    }
}
