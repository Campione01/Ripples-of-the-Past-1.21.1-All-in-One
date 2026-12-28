package rotp.addons.spin.world;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.spin.config.SpinConfig;

/** Original spawn sites, independent of the live entity list and of chunk loading. */
public final class SpinMasterSites extends SavedData {
    public static final String ID = "rotp_spin_master_sites";
    private static final Factory<SpinMasterSites> FACTORY = new Factory<>(SpinMasterSites::new, SpinMasterSites::load);
    private final LongArrayList sites = new LongArrayList();

    public static SpinMasterSites get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, ID);
    }

    public boolean allows(BlockPos pos) {
        double radius = SpinConfig.MASTER_UNIQUE_RADIUS.get();
        if (radius == 0) return true;
        for (int i = 0; i < sites.size(); i++) {
            long site = sites.getLong(i);
            double dx = pos.getX() - BlockPos.getX(site);
            double dz = pos.getZ() - BlockPos.getZ(site);
            if (dx * dx + dz * dz <= radius * radius) return false;
        }
        return true;
    }

    public void record(BlockPos pos) {
        sites.add(pos.asLong());
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("Sites", sites.toLongArray());
        return tag;
    }

    public static SpinMasterSites load(CompoundTag tag, HolderLookup.Provider registries) {
        SpinMasterSites data = new SpinMasterSites();
        for (long site : tag.getLongArray("Sites")) data.sites.add(site);
        return data;
    }
}
