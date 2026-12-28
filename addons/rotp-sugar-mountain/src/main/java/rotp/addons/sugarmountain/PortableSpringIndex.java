package rotp.addons.sugarmountain;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** One authority across dimensions, including when the old pool's chunk is absent. */
final class PortableSpringIndex extends SavedData {
    private static final Factory<PortableSpringIndex> FACTORY =
            new Factory<>(PortableSpringIndex::new, PortableSpringIndex::load);
    private final Map<UUID, Site> sites = new HashMap<>();

    record Site(GlobalPos source, UUID entity, long expires) {}

    static PortableSpringIndex get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY,
                SugarMountainAddon.MOD_ID + "_portable_springs");
    }

    boolean active(UUID owner, GlobalPos source, UUID entity, long now) {
        Site site = sites.get(owner);
        return site != null && site.expires() > now && site.entity().equals(entity) && site.source().equals(source);
    }

    void replace(ServerLevel level, UUID owner, Site next) {
        long now = level.getGameTime();
        sites.values().removeIf(site -> site.expires() <= now);
        Site previous = sites.put(owner, next);
        setDirty();
        if (previous != null) {
            ServerLevel old = level.getServer().getLevel(previous.source().dimension());
            if (old != null && old.getEntity(previous.entity()) instanceof PortableSpring spring) {
                spring.discard();
            }
        }
    }

    void forget(UUID owner, UUID entity) {
        Site site = sites.get(owner);
        if (site != null && site.entity().equals(entity)) {
            sites.remove(owner);
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        sites.forEach((owner, site) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putUUID("Entity", site.entity());
            entry.putString("Dimension", site.source().dimension().location().toString());
            entry.putLong("Pos", site.source().pos().asLong());
            entry.putLong("Expires", site.expires());
            list.add(entry);
        });
        tag.put("Sites", list);
        return tag;
    }

    static PortableSpringIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        PortableSpringIndex index = new PortableSpringIndex();
        for (Tag value : tag.getList("Sites", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dimension != null && entry.hasUUID("Owner") && entry.hasUUID("Entity")
                    && entry.contains("Pos", Tag.TAG_LONG)) {
                GlobalPos source = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension),
                        BlockPos.of(entry.getLong("Pos")));
                index.sites.put(entry.getUUID("Owner"),
                        new Site(source, entry.getUUID("Entity"), entry.getLong("Expires")));
            }
        }
        return index;
    }
}
