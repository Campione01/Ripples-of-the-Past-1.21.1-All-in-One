package rotp.addons.twoh.overwrite.conversion;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;

/** The overworld owns conversion identity even when the representation changes level. */
final class ConversionLedger extends SavedData {
    private static final String NAME = "rotp_twoh_conversions";
    private static final Factory<ConversionLedger> FACTORY = new Factory<>(ConversionLedger::new, ConversionLedger::load, null);

    private final Map<UUID, Entry> records = new LinkedHashMap<>();
    private final Map<UUID, Entry> subjects = new HashMap<>();
    private final Map<UUID, Entry> bodies = new HashMap<>();
    private final Map<GlobalPos, Entry> blocks = new HashMap<>();

    static ConversionLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @Nullable Entry get(UUID id) { return records.get(id); }
    @Nullable Entry subject(UUID id) { return subjects.get(id); }
    @Nullable Entry body(UUID id) { return bodies.get(id); }
    @Nullable Entry block(ServerLevel level, BlockPos pos) { return blocks.get(GlobalPos.of(level.dimension(), pos)); }
    List<Entry> entries() { return List.copyOf(records.values()); }

    void add(Entry entry) {
        insert(entry);
        setDirty();
    }

    void move(Entry entry, Site site, long now) {
        unindexSite(entry);
        entry.site = site;
        entry.lastSeen = now;
        entry.misses = 0;
        indexSite(entry);
        setDirty();
    }

    void phase(Entry entry, Phase phase) {
        unindexSite(entry);
        entry.phase = phase;
        indexSite(entry);
        setDirty();
    }

    void remove(Entry entry) {
        if (records.remove(entry.id, entry)) {
            subjects.remove(entry.subject, entry);
            unindexSite(entry);
            setDirty();
        }
    }

    private void insert(Entry entry) {
        if (records.containsKey(entry.id) || subjects.containsKey(entry.subject)) {
            throw new IllegalStateException("Duplicate conversion " + entry.id);
        }
        records.put(entry.id, entry);
        subjects.put(entry.subject, entry);
        indexSite(entry);
    }

    private void indexSite(Entry entry) {
        if (entry.phase != Phase.ACTIVE) return;
        if (entry.site.kind() == Kind.ENTITY) bodies.put(entry.site.entity(), entry);
        if (entry.site.kind() == Kind.BLOCK) blocks.put(blockKey(entry.site), entry);
    }

    private void unindexSite(Entry entry) {
        if (entry.site.kind() == Kind.ENTITY) bodies.remove(entry.site.entity(), entry);
        if (entry.site.kind() == Kind.BLOCK) blocks.remove(blockKey(entry.site), entry);
    }

    private static GlobalPos blockKey(Site site) {
        return GlobalPos.of(site.dimension(), BlockPos.containing(site.position()));
    }

    enum Phase { ACTIVE, DEAD, PENDING_DEATH, WAITING_RESPAWN }

    static final class Entry {
        final UUID id;
        final UUID author;
        final UUID subject;
        final boolean player;
        final ConversionResult result;
        final long paidSouls;
        @Nullable final UUID realm;
        CompoundTag original;
        CompoundTag replacedBlock = new CompoundTag();
        Site site;
        Phase phase = Phase.ACTIVE;
        long generation;
        UUID bindingToken;
        long lastSeen;
        int misses;
        GameType savedMode = GameType.SURVIVAL;
        @Nullable UUID destroyer;
        @Nullable UUID direct;

        Entry(UUID id, UUID author, UUID subject, boolean player, ConversionResult result, long paidSouls,
                @Nullable UUID realm, CompoundTag original, Site site, long now) {
            this.id = id;
            this.author = author;
            this.subject = subject;
            this.player = player;
            this.result = result;
            this.paidSouls = paidSouls;
            this.realm = realm;
            this.original = original.copy();
            this.site = site;
            this.lastSeen = now;
            this.bindingToken = UUID.randomUUID();
        }

        Token token() {
            return new Token(id, generation);
        }

        boolean vessel() {
            return result.kind() != ConversionResult.Kind.CREATURE;
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putUUID("Author", author);
            tag.putUUID("Subject", subject);
            tag.putBoolean("Player", player);
            tag.putString("ResultKind", result.kind().name());
            tag.putString("ResultId", result.id().toString());
            tag.putLong("Paid", paidSouls);
            if (realm != null) tag.putUUID("Realm", realm);
            tag.put("Original", original.copy());
            tag.put("ReplacedBlock", replacedBlock.copy());
            tag.put("Site", VesselLocations.save(site));
            tag.putString("Phase", phase.name());
            tag.putLong("Generation", generation);
            tag.putUUID("BindingToken", bindingToken);
            tag.putLong("LastSeen", lastSeen);
            tag.putInt("Misses", misses);
            tag.putInt("SavedMode", savedMode.getId());
            if (destroyer != null) tag.putUUID("Destroyer", destroyer);
            if (direct != null) tag.putUUID("Direct", direct);
            return tag;
        }

        private static Entry load(CompoundTag tag) {
            if (!tag.hasUUID("Id") || !tag.hasUUID("Author") || !tag.hasUUID("Subject") || !tag.hasUUID("BindingToken")) return null;
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("ResultId"));
            Site site = VesselLocations.load(tag.getCompound("Site"));
            if (id == null || site == null || tag.getLong("Generation") < 0 || tag.getLong("Paid") < 0) return null;
            try {
                var result = new ConversionResult(ConversionResult.Kind.valueOf(tag.getString("ResultKind")), id);
                var entry = new Entry(tag.getUUID("Id"), tag.getUUID("Author"), tag.getUUID("Subject"), tag.getBoolean("Player"),
                        result, tag.getLong("Paid"), uuid(tag, "Realm"), tag.getCompound("Original"), site, tag.getLong("LastSeen"));
                entry.replacedBlock = tag.getCompound("ReplacedBlock").copy();
                entry.phase = Phase.valueOf(tag.getString("Phase"));
                entry.generation = tag.getLong("Generation");
                entry.bindingToken = tag.getUUID("BindingToken");
                entry.misses = Math.clamp(tag.getInt("Misses"), 0, 3);
                entry.savedMode = GameType.byId(tag.getInt("SavedMode"));
                entry.destroyer = uuid(tag, "Destroyer");
                entry.direct = uuid(tag, "Direct");
                return entry;
            }
            catch (IllegalArgumentException invalid) {
                return null;
            }
        }

        @Nullable
        private static UUID uuid(CompoundTag tag, String key) {
            return tag.hasUUID(key) ? tag.getUUID(key) : null;
        }
    }

    private static ConversionLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        ConversionLedger ledger = new ConversionLedger();
        ListTag records = tag.getList("Conversions", Tag.TAG_COMPOUND);
        for (int i = 0; i < records.size(); i++) {
            Entry entry = Entry.load(records.getCompound(i));
            if (entry != null && !ledger.records.containsKey(entry.id) && !ledger.subjects.containsKey(entry.subject)) {
                ledger.insert(entry);
            }
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        records.values().forEach(entry -> list.add(entry.save()));
        tag.put("Conversions", list);
        return tag;
    }
}
