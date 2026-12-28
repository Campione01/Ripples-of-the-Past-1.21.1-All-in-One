package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * Which writes were made in the cells of the very block that stands somewhere, and not in one that stood there before. Its block
 * entity has their ids, and they go wherever its data goes: onto the disk with its chunk, and back with a rewind or an undo.
 * A body or a thing needs none of this: its own id says which it is. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class CellHolders {
    private static final AttachmentType<List<UUID>> WRITES = AttachmentType.<List<UUID>>builder(() -> List.of())
            .serialize(UUIDUtil.CODEC.listOf(), writes -> !writes.isEmpty()).build();

    private CellHolders() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("cell_writes"), () -> WRITES);
    }

    /** The writes in the cells of the block that stands there now, also those that are over; none where nothing is loaded. */
    public static List<UUID> writes(ServerLevel level, BlockPos pos) {
        var block = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        var writes = block == null ? null : block.getExistingDataOrNull(WRITES);
        return writes == null ? List.of() : writes;
    }

    /** Notes a write on the block that has this cell now; nothing for a cell of a body or a thing, or where there is none. */
    public static void note(MinecraftServer server, UUID write, CellRef cell) {
        cell.holder().ifLeft(place -> {
            var level = server.getLevel(place.dimension());
            if (level == null || Cells.find(server, cell) == null || writes(level, place.pos()).contains(write)) return;
            var writes = new ArrayList<>(writes(level, place.pos()));
            writes.removeIf(id -> CellLedger.find(server, id) == null);
            writes.add(write);
            level.getBlockEntity(place.pos()).setData(WRITES, List.copyOf(writes));
        });
    }
}
