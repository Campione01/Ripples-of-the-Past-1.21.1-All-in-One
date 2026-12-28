package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.ObjIntConsumer;
import java.util.stream.Collectors;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import rotp.addons.twoh.StackContents;
import rotp.addons.twoh.TwohPastMaterials;
import rotp.addons.twoh.overwrite.past.PastCells.Cell;
import rotp.addons.twoh.overwrite.undo.Contents;

/** What lay in the chests that a past tells of. The loot of one that nobody has opened is not there yet. */
final class PastStores {
    /** What falls out of a block comes to lie in its place or beside it. */
    private static final int FELL_BLOCKS = 1;
    /** As old is at most what came into the world in the tick that is over. */
    private static final int NEW_TICKS = 1;

    /** What a chest has not found among its own things. */
    private record Missing(ItemStack thing, ObjIntConsumer<ItemEntity> use) {}

    private PastStores() {}

    /** The stacks in there. A mod can keep more in one than the game saves in a stack. */
    private static List<ItemStack> things(Optional<CompoundTag> held, HolderLookup.Provider registries) {
        if (Contents.count(held.orElse(null)) <= 0) return List.of();
        return Contents.items(held.get()).stream().map(saved -> {
            CompoundTag one = saved.copy();
            one.putInt("count", 1);
            return ItemStack.parseOptional(registries, one).copyWithCount(saved.getInt("count"));
        }).filter(stack -> !stack.isEmpty()).toList();
    }

    private static Object2IntMap<ItemStack> kinds(List<ItemStack> stacks) {
        var kinds = new Object2IntOpenCustomHashMap<ItemStack>(ItemStackLinkedSet.TYPE_AND_TAG);
        for (ItemStack stack : stacks) kinds.addTo(stack, stack.getCount());
        return kinds;
    }

    /** Whether the same is in both, wherever it lies in there, or nobody has opened either of them. */
    static boolean holdSame(Optional<CompoundTag> one, Optional<CompoundTag> other, HolderLookup.Provider registries) {
        int count = Contents.count(one.orElse(null));
        return count == Contents.count(other.orElse(null))
                && (count <= 0 || kinds(things(one, registries)).equals(kinds(things(other, registries))));
    }

    /** Whether this is that block as a thing with all that was in it, as a shulker box falls. */
    private static boolean isWhole(ItemStack fallen, BlockState block, List<ItemStack> things) {
        return fallen.is(block.getBlock().asItem()) && kinds(StackContents.of(fallen)).equals(kinds(things));
    }

    /** What fell out of this block in the tick that is over and lies there now. */
    static List<UUID> fallen(ServerLevel level, BlockPos pos, BlockState block, Optional<CompoundTag> held) {
        List<ItemStack> things = things(held, level.registryAccess());
        return things.isEmpty() ? List.of() : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(FELL_BLOCKS),
                lying -> lying.isAlive() && lying.getAge() <= NEW_TICKS && (isWhole(lying.getItem(), block, things)
                        || things.stream().anyMatch(thing -> ItemStack.isSameItemSameComponents(thing, lying.getItem()))))
                .stream().map(Entity::getUUID).toList();
    }

    /**
     * What of it still lies in some loaded place goes back into its chest, and the rest is made anew for its price.
     *
     * @param cells all places that the rewrite is about
     * @param open those of them that get back what was there
     * @return for each chest that is filled what takes its things from where they lie
     */
    static Map<BlockPos, List<PastPlan.Act>> fill(PastAsk ask, PastPlan plan, PastCells cells, List<Cell> open) {
        MinecraftServer server = ask.writer().server;
        Set<BlockPos> comes = open.stream().map(Cell::pos).collect(Collectors.toSet());
        var claims = new PastClaims();
        var chests = new LinkedHashMap<BlockPos, List<PastPlan.Act>>();
        var heaps = new LinkedHashSet<ItemEntity>();
        var missing = new ArrayList<Missing>();
        for (Cell cell : cells.cells()) {
            List<ItemStack> things = things(cell.contents(), server.registryAccess());
            if (things.isEmpty()) continue;
            var goes = new ArrayList<PastPlan.Act>();
            // What is found for a chest that does not come stays where it lies, and is not for the others.
            if (comes.contains(cell.pos())) chests.put(cell.pos(), goes);
            ObjIntConsumer<ItemEntity> use = (item, count) -> goes.add(acts -> acts.remove(ask.being(), item, count));
            List<ItemEntity> lying = cell.loose().stream().map(id -> PastPockets.lying(server, id)).filter(Objects::nonNull).toList();
            heaps.addAll(lying);
            if (lying.stream().filter(item -> isWhole(item.getItem(), cell.before(), things))
                    .anyMatch(item -> claims.lying(List.of(item), item.getItem(), 1, true, use) == 0)) continue;
            for (ItemStack thing : things) {
                int left = claims.lying(lying, thing, thing.getCount(), true, use);
                if (left > 0 && comes.contains(cell.pos())) missing.add(new Missing(thing.copyWithCount(left), use));
            }
        }
        double anew = 0;
        // What fell out of two chests can have become one heap, which has the id of only one of them.
        for (Missing one : missing) {
            int left = claims.lying(heaps, one.thing(), one.thing().getCount(), true, one.use());
            if (left > 0) anew += TwohPastMaterials.price(server, one.thing().copyWithCount(left));
        }
        plan.costs(anew * ask.ageFactor());
        return chests;
    }
}
