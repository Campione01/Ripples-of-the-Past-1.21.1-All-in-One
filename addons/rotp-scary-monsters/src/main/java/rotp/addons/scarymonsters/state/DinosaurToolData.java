package rotp.addons.scarymonsters.state;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.scarymonsters.tool.ToolPlace;

public final class DinosaurToolData extends SavedData {
    private static final Factory<DinosaurToolData> FACTORY =
            new Factory<>(DinosaurToolData::new, DinosaurToolData::load, null);

    public record Location(ToolPlace place, Component who, @Nullable ResourceKey<Level> dimension,
            @Nullable BlockPos pos, @Nullable UUID entity) {
        public static Location of(ToolPlace place) {
            return new Location(place, Component.empty(), null, null, null);
        }

        public static Location block(ServerLevel level, BlockPos pos) {
            return new Location(ToolPlace.CONTAINER, Component.empty(), level.dimension(), pos.immutable(), null);
        }

        public static Location entity(ToolPlace place, Entity entity, Component who) {
            return new Location(place, who, entity.level().dimension(), entity.blockPosition(), entity.getUUID());
        }
    }

    public record Entry(UUID owner, ItemStack icon, long seenAt, Location location, boolean revoked) {}

    private final Map<UUID, Entry> tools = new HashMap<>();
    private final Map<UUID, Integer> ownerResolve = new HashMap<>();

    public static DinosaurToolData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "scary_monsters_dinosaurized_tools");
    }

    public int used(UUID owner) {
        int count = 0;
        for (Entry entry : tools.values()) if (!entry.revoked() && entry.owner().equals(owner)) count++;
        return count;
    }

    public List<Map.Entry<UUID, Entry>> owned(UUID owner) {
        return tools.entrySet().stream().filter(entry -> entry.getValue().owner().equals(owner))
                .map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
    }

    public void observe(UUID id, UUID owner, ItemStack stack, long now, Location location) {
        tools.put(id, new Entry(owner, stack.copyWithCount(1), now, location, false));
        setDirty();
    }

    @Nullable
    public Entry get(UUID id) {
        return tools.get(id);
    }

    public void revoke(UUID id) {
        var entry = tools.get(id);
        if (entry == null || entry.revoked()) return;
        tools.put(id, new Entry(entry.owner(), entry.icon(), entry.seenAt(), entry.location(), true));
        setDirty();
    }

    public void remove(UUID id) {
        if (tools.remove(id) != null) setDirty();
    }

    public void recordResolve(UUID owner, int resolve) {
        Integer previous = ownerResolve.put(owner, resolve);
        if (previous == null || previous != resolve) setDirty();
    }

    public int lastResolve(UUID owner) {
        return ownerResolve.getOrDefault(owner, 0);
    }

    public static DinosaurToolData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new DinosaurToolData();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (Tag row : tag.getList("Tools", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) row;
            if (!entry.hasUUID("Id") || !entry.hasUUID("Owner")) continue;
            var dimension = entry.contains("Dimension", Tag.TAG_STRING)
                    ? ResourceLocation.tryParse(entry.getString("Dimension")) : null;
            Tag savedName = entry.get("Who");
            // The component codec also reads old string tags as literal names.
            Component who = savedName == null ? Component.empty()
                    : ComponentSerialization.CODEC.parse(ops, savedName).result().orElseGet(Component::empty);
            Location location = new Location(place(entry.getString("Place")), who,
                    dimension == null ? null : ResourceKey.create(Registries.DIMENSION, dimension),
                    entry.contains("Pos", Tag.TAG_LONG) ? BlockPos.of(entry.getLong("Pos")) : null,
                    entry.hasUUID("Entity") ? entry.getUUID("Entity") : null);
            data.tools.put(entry.getUUID("Id"), new Entry(entry.getUUID("Owner"),
                    ItemStack.parseOptional(registries, entry.getCompound("Icon")), entry.getLong("SeenAt"),
                    location, entry.getBoolean("Revoked")));
        }
        for (Tag row : tag.getList("OwnerResolve", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) row;
            if (entry.hasUUID("Owner")) data.ownerResolve.put(entry.getUUID("Owner"), entry.getInt("Resolve"));
        }
        return data;
    }

    private static ToolPlace place(String saved) {
        try {
            return ToolPlace.valueOf(saved);
        } catch (IllegalArgumentException invalid) {
            return ToolPlace.UNKNOWN;
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        tools.forEach((id, entry) -> {
            var row = new CompoundTag();
            row.putUUID("Id", id);
            row.putUUID("Owner", entry.owner());
            row.put("Icon", entry.icon().saveOptional(registries));
            row.putLong("SeenAt", entry.seenAt());
            row.putBoolean("Revoked", entry.revoked());
            var location = entry.location();
            row.putString("Place", location.place().name());
            row.put("Who", ComponentSerialization.CODEC.encodeStart(ops, location.who()).result()
                    .orElseGet(() -> StringTag.valueOf(location.who().getString(128))));
            if (location.dimension() != null) row.putString("Dimension", location.dimension().location().toString());
            if (location.pos() != null) row.putLong("Pos", location.pos().asLong());
            if (location.entity() != null) row.putUUID("Entity", location.entity());
            list.add(row);
        });
        tag.put("Tools", list);
        ListTag owners = new ListTag();
        ownerResolve.forEach((owner, resolve) -> {
            var row = new CompoundTag();
            row.putUUID("Owner", owner);
            row.putInt("Resolve", resolve);
            owners.add(row);
        });
        tag.put("OwnerResolve", owners);
        return tag;
    }
}
