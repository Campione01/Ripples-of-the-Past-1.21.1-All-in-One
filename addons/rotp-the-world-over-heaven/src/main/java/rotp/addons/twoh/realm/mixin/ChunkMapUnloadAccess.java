package rotp.addons.twoh.realm.mixin;

import java.util.Queue;
import java.util.function.BooleanSupplier;

import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The chunk unload queue and its tick (private and protected in vanilla), for the tests of the unload pass. */
@Mixin(ChunkMap.class)
public interface ChunkMapUnloadAccess {
    @Accessor("unloadQueue")
    Queue<Runnable> twoh$unloadQueue();

    @Invoker("tick")
    void twoh$tick(BooleanSupplier hasMoreTime);
}
