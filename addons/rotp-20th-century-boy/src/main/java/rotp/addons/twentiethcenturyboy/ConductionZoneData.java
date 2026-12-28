package rotp.addons.twentiethcenturyboy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The overworld owns the clock and the ordered layers, even when their target dimension is unloaded. */
final class ConductionZoneData extends SavedData {
    private static final String NAME = TwentiethCenturyBoyAddon.MOD_ID + "_conduction_zones";
    private static final Factory<ConductionZoneData> FACTORY =
            new Factory<>(ConductionZoneData::new, ConductionZoneData::load);
    private final LinkedHashMap<UUID, Zone> layers = new LinkedHashMap<>();
    private final Collection<Zone> newestFirst = layers.reversed().values();

    record Zone(UUID recordId, UUID author, ResourceLocation dimension, BlockPos origin,
            String mode, int radius, long createdAt, long expiresAt) {
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Record", recordId);
            tag.putUUID("Author", author);
            tag.putString("Dimension", dimension.toString());
            tag.putLong("Origin", origin.asLong());
            tag.putString("Mode", mode);
            tag.putInt("Radius", radius);
            tag.putLong("Created", createdAt);
            tag.putLong("Expires", expiresAt);
            return tag;
        }

        @Nullable
        static Zone read(CompoundTag tag) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            String mode = tag.getString("Mode");
            int radius = tag.getInt("Radius");
            long start = tag.getLong("Created");
            long end = tag.getLong("Expires");
            if (!tag.hasUUID("Record") || !tag.hasUUID("Author") || dimension == null
                    || !tag.contains("Origin", Tag.TAG_LONG) || !tag.contains("Created", Tag.TAG_LONG)
                    || !tag.contains("Expires", Tag.TAG_LONG) || end <= start
                    || radius < 1 || radius > ConductionZone.MAX_RADIUS
                    || !mode.equals("ground") && !mode.equals("reflect")) {
                return null;
            }
            return new Zone(tag.getUUID("Record"), tag.getUUID("Author"), dimension,
                    BlockPos.of(tag.getLong("Origin")), mode, radius, start, end);
        }
    }

    @Nullable
    static ConductionZoneData existing(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, NAME);
    }

    static boolean add(MinecraftServer server, Zone zone) {
        var data = server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        if (data.layers.putIfAbsent(zone.recordId(), zone) != null) {
            return false;
        }
        data.setDirty();
        return true;
    }

    @Nullable
    Zone get(UUID recordId) {
        return layers.get(recordId);
    }

    boolean isEmpty() {
        return layers.isEmpty();
    }

    @Nullable
    Zone at(ResourceLocation dimension, BlockPos position, long now) {
        // Preserve insertion order across reloads, including multiple writes on one tick.
        for (Zone zone : newestFirst) {
            if (zone.dimension().equals(dimension) && zone.createdAt() <= now && now < zone.expiresAt()
                    && zone.origin().distSqr(position) <= zone.radius() * zone.radius()) {
                return zone;
            }
        }
        return null;
    }

    void remove(Zone zone) {
        if (layers.remove(zone.recordId(), zone)) {
            setDirty();
        }
    }

    List<UUID> expire(long now) {
        if (layers.isEmpty()) {
            return List.of();
        }
        List<UUID> ended = new ArrayList<>();
        for (var iterator = layers.values().iterator(); iterator.hasNext();) {
            Zone zone = iterator.next();
            if (now >= zone.expiresAt()) {
                iterator.remove();
                ended.add(zone.recordId());
            }
        }
        if (!ended.isEmpty()) {
            setDirty();
        }
        return ended;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag zones = new ListTag();
        layers.values().forEach(zone -> zones.add(zone.save()));
        tag.put("Zones", zones);
        return tag;
    }

    static ConductionZoneData load(CompoundTag tag, HolderLookup.Provider registries) {
        ConductionZoneData data = new ConductionZoneData();
        ListTag zones = tag.getList("Zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < zones.size(); i++) {
            Zone zone = Zone.read(zones.getCompound(i));
            if (zone != null) {
                data.layers.putIfAbsent(zone.recordId(), zone);
            }
        }
        return data;
    }
}
