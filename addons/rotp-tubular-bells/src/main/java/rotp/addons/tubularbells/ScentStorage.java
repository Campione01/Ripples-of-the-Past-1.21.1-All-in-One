package rotp.addons.tubularbells;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.ApiStatus;

/** Watch only inventories receiving a scent, and revisit their slots at expiry. */
@ApiStatus.Internal
public final class ScentStorage {
    private final Map<BlockEntity, Long> due = new WeakHashMap<>();

    ScentStorage() {}

    public static void stored(BlockEntity block, ItemStack stack) {
        if (!(block.getLevel() instanceof ServerLevel level)) return;
        ScentDecoy scent = ScentDecoy.on(stack);
        if (scent == null) return;
        block.setData(Scent.HAS_DECOY, true);
        level.getData(Scent.STORAGE).due.merge(block, scent.until(), Math::min);
    }

    static void load(ChunkEvent.Load event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || !(chunk.getLevel() instanceof ServerLevel level)) return;
        for (BlockEntity block : chunk.getBlockEntities().values()) {
            if (block.hasData(Scent.HAS_DECOY) && block instanceof Container) {
                level.getData(Scent.STORAGE).due.put(block, level.getGameTime());
            }
        }
    }

    static void expire(ServerLevel level) {
        ScentStorage storage = level.getExistingDataOrNull(Scent.STORAGE);
        if (storage == null || storage.due.isEmpty()) return;
        long now = level.getGameTime();
        var entries = storage.due.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            BlockEntity block = entry.getKey();
            if (block.isRemoved()) {
                entries.remove();
            } else if (entry.getValue() <= now) {
                long next = ScentDecoy.clean((Container) block, now);
                if (next == Long.MAX_VALUE) {
                    block.removeData(Scent.HAS_DECOY);
                    entries.remove();
                } else {
                    entry.setValue(next);
                }
            }
        }
    }
}
