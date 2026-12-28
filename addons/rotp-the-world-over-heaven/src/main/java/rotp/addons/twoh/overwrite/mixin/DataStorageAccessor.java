package rotp.addons.twoh.overwrite.mixin;

import java.io.File;
import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The game writes all changed data of a world or none; a single file needs its place. */
@Mixin(DimensionDataStorage.class)
public interface DataStorageAccessor {
    /** By file name; null for a name that was asked for and has no file. */
    @Accessor("cache")
    Map<String, SavedData> rotpTwoh$cache();

    @Accessor("registries")
    HolderLookup.Provider rotpTwoh$registries();

    @Invoker("getDataFile")
    File rotpTwoh$file(String name);
}
