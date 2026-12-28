package rotp.addons.twoh.worldrules;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

public final class WorldRuleSavedData extends SavedData {
    public static final Factory<WorldRuleSavedData> FACTORY = new Factory<>(WorldRuleSavedData::new,
            WorldRuleSavedData::load, null);

    private final Map<Long, WorldRuleZone> entries = new LinkedHashMap<>();
    private final Map<Long, Held> held = new LinkedHashMap<>();
    private long sequence;

    static WorldRuleSavedData local(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, TwohWorldRules.LOCAL_DATA_NAME);
    }

    static WorldRuleSavedData global(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(FACTORY, TwohWorldRules.UNIVERSE_DATA_NAME);
    }

    long nextId() {
        setDirty();
        return ++sequence;
    }

    Collection<WorldRuleZone> entries() {
        return entries.values();
    }

    @Nullable WorldRuleZone get(long id) {
        return entries.get(id);
    }

    @Nullable Held held(long id) {
        return held.get(id);
    }

    List<Long> heldIds() {
        return new ArrayList<>(held.keySet());
    }

    void add(WorldRuleZone zone, double rate, long nextBill, ServerPlayer owner) {
        entries.put(zone.id(), zone);
        if (persistent(zone)) {
            setDirty();
        } else {
            held.put(zone.id(), new Held(rate, nextBill, owner));
        }
    }

    void project(WorldRuleZone zone) {
        entries.put(zone.id(), zone);
    }

    boolean remove(long id) {
        WorldRuleZone zone = entries.remove(id);
        held.remove(id);
        if (zone == null) return false;
        if (persistent(zone)) setDirty();
        return true;
    }

    private static boolean persistent(WorldRuleZone zone) {
        return zone.realm() == null && zone.form() == Form.INSCRIBED;
    }

    private static WorldRuleSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        WorldRuleSavedData data = new WorldRuleSavedData();
        data.sequence = tag.getLong("Sequence");
        ListTag records = tag.getList("Zones", Tag.TAG_COMPOUND);
        for (int index = 0; index < records.size(); index++) {
            CompoundTag record = records.getCompound(index);
            ResourceLocation rule = ResourceLocation.tryParse(record.getString("Rule"));
            ResourceLocation dimension = ResourceLocation.tryParse(record.getString("Dimension"));
            Scope scope = decodeScope(record.getString("Scope"));
            // The widest radius was larger once.
            int radius = Math.min(record.getInt("Radius"), TwohWorldRules.Settings.DEFAULT.maxRadius());
            long id = record.getLong("Id");
            if (rule == null || dimension == null || scope == null
                    || !record.hasUUID("Owner") || id <= 0
                    || scope == Scope.AREA && !TwohWorldRules.validRadius(radius)
                    || scope == Scope.REALM && radius != 0) continue;
            WorldRuleZone zone = new WorldRuleZone(id, rule, record.getString("Option"), scope, Form.INSCRIBED,
                    ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(record.getLong("Center")),
                    radius, record.getUUID("Owner"), record.getString("OwnerName"), null,
                    record.getLong("CreatedAt"), record.getLong("SoulsPaid"), record.getLong("FixedTime"));
            data.entries.put(zone.id(), zone);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag records = new ListTag();
        for (WorldRuleZone zone : entries.values()) {
            if (!persistent(zone)) continue;
            CompoundTag record = new CompoundTag();
            record.putLong("Id", zone.id());
            record.putString("Rule", zone.rule().toString());
            record.putString("Dimension", zone.dimension().location().toString());
            record.putString("Scope", zone.scope().name().toLowerCase(Locale.ROOT));
            record.putString("Option", zone.option());
            record.putLong("Center", zone.center().asLong());
            record.putInt("Radius", zone.radius());
            record.putUUID("Owner", zone.owner());
            record.putString("OwnerName", zone.ownerName());
            record.putLong("CreatedAt", zone.createdAt());
            record.putLong("SoulsPaid", zone.soulsPaid());
            record.putLong("FixedTime", zone.fixedTime());
            records.add(record);
        }
        tag.putLong("Sequence", sequence);
        tag.put("Zones", records);
        return tag;
    }

    private static @Nullable Scope decodeScope(String name) {
        for (Scope scope : Scope.values()) {
            if (scope.name().equalsIgnoreCase(name)) return scope;
        }
        return null;
    }

    static final class Held {
        private final double rate;
        private final WeakReference<ServerPlayer> owner;
        private long nextBill;
        private double remainder;

        Held(double rate, long nextBill, ServerPlayer owner) {
            this.owner = new WeakReference<>(owner);
            this.rate = rate;
            this.nextBill = nextBill;
        }

        @Nullable ServerPlayer owner() { return owner.get(); }

        long due(long now) {
            if (rate == 0 || now < nextBill) return 0;
            nextBill = now + 20;
            double accumulated = remainder + rate;
            long whole = (long) Math.floor(accumulated + 1.0e-9);
            remainder = Math.max(0, accumulated - whole);
            return whole;
        }
    }
}
