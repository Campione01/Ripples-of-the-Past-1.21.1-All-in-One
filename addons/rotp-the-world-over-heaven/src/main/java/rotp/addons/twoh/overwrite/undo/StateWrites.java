package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** What an author wrote on how one block is: the rows of that block's own page. Server thread, in a loaded chunk. */
public final class StateWrites {
    /**
     * Everything one operation of his did to the block in this cell.
     *
     * @param id      the newest of these writes
     * @param before  the block before the first of them
     * @param written the block as the newest one left it
     * @param bound   whether the newest one ends with an arena of the Dark Dimension
     */
    public record Row(UUID id, ResourceLocation operation, BlockState before, BlockState written, boolean bound) {}

    private StateWrites() {}

    /** The oldest first. Nothing of a block that stood here earlier is among them. */
    public static List<Row> on(ServerLevel level, BlockPos pos, UUID author) {
        var rows = new LinkedHashMap<ResourceLocation, Row>();
        for (var cover : standing(level, pos)) {
            var write = WriteLog.find(level.getServer(), cover.write());
            if (write == null || !write.author().equals(author)) continue;
            var earlier = rows.get(write.operation());
            rows.put(write.operation(), new Row(write.id(), write.operation(),
                    earlier == null ? cover.before() : earlier.before(), cover.written(), write.realm().isPresent()));
        }
        return List.copyOf(rows.values());
    }

    /** Takes a row back: the block, with its other half, is as it was before all of it. False when it is no row of his here now. */
    public static boolean takeBack(ServerLevel level, BlockPos pos, UUID author, UUID id) {
        var row = on(level, pos, author).stream().filter(each -> each.id().equals(id)).findFirst().orElse(null);
        if (row == null) return false;
        var writes = standing(level, pos).stream().map(CoveredCells.Cover::write).distinct().filter(write -> {
            var found = WriteLog.find(level.getServer(), write);
            return found != null && found.author().equals(author) && found.operation().equals(row.operation());
        }).toList();
        boolean isBack = false;
        for (var write : writes.reversed()) isBack |= WriteUndo.turnBack(level, write, pos);
        return isBack;
    }

    /** The covers on the block that is here now, since the last write that put a block here. */
    private static List<CoveredCells.Cover> standing(ServerLevel level, BlockPos pos) {
        var now = level.getBlockState(pos);
        var found = new ArrayList<CoveredCells.Cover>();
        for (var cover : CoveredCells.on(level, pos)) {
            if (!cover.stateOnly()) found.clear();
            else if (cover.put(now)) found.add(cover);
        }
        return found;
    }
}
