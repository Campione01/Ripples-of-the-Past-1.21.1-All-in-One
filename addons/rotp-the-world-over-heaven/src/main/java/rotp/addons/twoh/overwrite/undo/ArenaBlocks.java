package rotp.addons.twoh.overwrite.undo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.realm.RealmSetBlocks;

/**
 * A block that ends with an arena of the Dark Dimension gives nothing of its own when it is mined: one that an overwrite has put there,
 * or one from a stack that was made in there. What somebody had set there before is his again. A block that only stands as an overwrite
 * left it until then gives what it would have given before. Server thread.
 */
public final class ArenaBlocks {
    private record Placed(UUID arena, Block block) {}

    /** Blocks from stacks that end with an arena. No arena outlives its server. */
    private static final Map<MinecraftServer, Map<BlockPos, Placed>> PLACED = new WeakHashMap<>();

    private ArenaBlocks() {}

    public static void register(IEventBus bus) {
        bus.addListener(BlockDropsEvent.class, ArenaBlocks::onDrops);
    }

    public static void closed(MinecraftServer server, UUID arena) {
        placed(server).values().removeIf(block -> block.arena().equals(arena));
    }

    private static Map<BlockPos, Placed> placed(MinecraftServer server) {
        return PLACED.computeIfAbsent(server, ignored -> new HashMap<>());
    }

    /**
     * A block has just been put here out of this stack.
     *
     * @param before what stood there
     * @param setter null when nobody did it by hand
     * @param stack  as it was before one was taken from it
     */
    public static void setDown(ServerLevel level, BlockPos pos, BlockState before, @Nullable Player setter, ItemStack stack) {
        if (level.dimension() != TwohRealm.DIMENSION) return;
        var now = level.getBlockState(pos);
        var other = BlockHalves.other(pos, now);
        var arena = ArenaHold.madeIn(stack);
        for (var cell : other == null ? List.of(pos) : List.of(pos, other)) {
            if (arena == null) placed(level.getServer()).remove(cell);
            else placed(level.getServer()).put(cell.immutable(), new Placed(arena, now.getBlock()));
        }
        if (setter instanceof ServerPlayer player) RealmSetBlocks.set(level, pos, before, player, stack);
    }

    private static void onDrops(BlockDropsEvent event) {
        var level = event.getLevel();
        if (level.dimension() != TwohRealm.DIMENSION) return;
        var state = event.getState();
        var brought = RealmSetBlocks.broken(level, event.getPos());
        var block = placed(level.getServer()).remove(event.getPos());
        BlockState before = null;
        boolean ends = block != null && block.block() == state.getBlock();
        boolean stateEnds = true;
        for (var cover : CoveredCells.on(level, event.getPos()).reversed()) {
            if (ends || !cover.put(state)) break;
            var write = WriteLog.find(level.getServer(), cover.write());
            boolean bound = write != null && write.realm().isPresent();
            if (!cover.stateOnly()) {
                ends = bound;
                break;
            }
            stateEnds &= bound;
            if (stateEnds) before = cover.before();
        }
        if (ends) {
            // What somebody keeps in it is his. A shulker box would have it in its own item.
            if (event.getBlockEntity() instanceof Container box) Containers.dropContents(level, event.getPos(), box);
            brought.forEach(stack -> Block.popResource(level, event.getPos(), stack));
            event.setCanceled(true);
        } else if (before != null) {
            var at = Vec3.atCenterOf(event.getPos());
            event.getDrops().clear();
            for (var stack : Block.getDrops(before, level, event.getPos(), event.getBlockEntity(), event.getBreaker(), event.getTool())) {
                var drop = new ItemEntity(level, at.x, at.y, at.z, stack);
                drop.setDefaultPickUpDelay();
                event.getDrops().add(drop);
            }
        }
    }
}
