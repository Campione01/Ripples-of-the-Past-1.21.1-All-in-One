package rotp.addons.twoh.realm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import rotp.addons.twoh.StackContents;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.realm.RealmRecovery.Arena;
import rotp.addons.twoh.realm.RealmRecovery.SetBlock;

/**
 * A block that somebody has brought into an arena of the Dark Dimension and set there is his: when the arena closes he has again what
 * he set it from, as long as something stands in its place. One that falls is his where it lands. Server thread.
 */
public final class RealmSetBlocks {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** What a block takes out of its item into itself. */
    private static final List<DataComponentType<?>> CONTENTS =
            List.of(DataComponents.CONTAINER, DataComponents.CONTAINER_LOOT, DataComponents.BEES);

    private RealmSetBlocks() {}

    /**
     * He has just put a block here out of this stack.
     *
     * @param before what stood there
     * @param stack  as it was before one was taken from it
     */
    public static void set(ServerLevel realm, BlockPos cell, BlockState before, ServerPlayer setter, ItemStack stack) {
        Vec3 at = Vec3.atCenterOf(cell);
        Arena arena = RealmService.arenaAt(realm, at);
        // What the rules of the arena forbid is taken back as soon as they hear of it.
        if (arena == null || RealmRules.blocked(realm, at, setter)) return;
        var recovery = RealmRecovery.get(realm.getServer());
        SetBlock last = recovery.takeSetBlock(arena.id(), cell);
        // The other half of a double slab, or one more candle.
        boolean more = last != null && realm.getBlockState(cell).is(before.getBlock());
        var from = new ArrayList<ItemStack>(more ? last.from() : List.of());
        // What was made in there ends with it, and a being that is this thing has its own way home.
        if (!setter.hasInfiniteMaterials() && ArenaHold.madeIn(stack) == null && VesselLocations.token(stack).isEmpty()) {
            ItemStack one = stack.copyWithCount(1);
            CONTENTS.forEach(type -> asMade(one, type));
            // It would come out of the block as well.
            if (realm.getBlockEntity(cell) instanceof Clearable) asMade(one, DataComponents.BLOCK_ENTITY_DATA);
            gather(from, one);
        }
        if (!from.isEmpty()) {
            recovery.putSetBlock(arena.id(), new SetBlock(cell.immutable(), more ? last.setter() : setter.getUUID(), from));
        }
    }

    /**
     * The block here is broken, so nothing of it comes home when the arena closes.
     *
     * @return what somebody had set it from; empty when nobody had
     */
    public static List<ItemStack> broken(ServerLevel realm, BlockPos cell) {
        Arena arena = RealmService.arenaAt(realm, Vec3.atCenterOf(cell));
        SetBlock last = arena == null ? null : RealmRecovery.get(realm.getServer()).takeSetBlock(arena.id(), cell);
        return last == null ? List.of() : last.from();
    }

    /** The block here has begun to fall as this body. */
    public static void falls(ServerLevel level, BlockPos cell, FallingBlockEntity body) {
        // One that is held in its place gives out a body that is in no world.
        if (level.dimension() != TwohRealm.DIMENSION || !body.isAddedToLevel()) return;
        Arena arena = RealmService.arenaAt(level, Vec3.atCenterOf(cell));
        if (arena != null) RealmRecovery.get(level.getServer()).letFall(arena.id(), cell, body);
    }

    /** The block that fell as this body has just come to stand here. */
    public static void landed(ServerLevel level, BlockPos cell, FallingBlockEntity body) {
        if (level.dimension() != TwohRealm.DIMENSION) return;
        var recovery = RealmRecovery.get(level.getServer());
        // It can have come down beyond the rim.
        for (Arena arena : recovery.arenas()) {
            SetBlock block = recovery.takeFalling(arena.id(), body);
            if (block != null) recovery.putSetBlock(arena.id(), new SetBlock(cell.immutable(), block.setter(), block.from()));
        }
    }

    /**
     * Everybody has again what he set in this arena, in his bag or at his feet. It lies down in there, to be sent home, if he is not to
     * be found. Whatever ends with the arena is over by now, or a block could be hidden under it.
     */
    static void comeHome(ServerLevel realm, Arena arena) {
        var recovery = RealmRecovery.get(realm.getServer());
        var theirs = new LinkedHashMap<UUID, List<ItemStack>>();
        for (SetBlock block : recovery.takeSetBlocks(arena.id())) {
            if (!isGone(realm.getBlockState(block.cell()))) owe(theirs, block.setter(), takenUp(realm, block));
        }
        for (Entity body : RealmService.arenaEntities(realm, arena)) {
            SetBlock falling = recovery.takeFalling(arena.id(), body);
            if (falling == null) continue;
            body.discard();
            owe(theirs, falling.setter(), falling.from());
        }
        theirs.forEach((id, stacks) -> {
            ServerPlayer setter = realm.getServer().getPlayerList().getPlayer(id);
            for (ItemStack stack : stacks) {
                if (setter == null || !setter.isAlive()) {
                    realm.addFreshEntity(new ItemEntity(realm, arena.centre().x, arena.centre().y, arena.centre().z, stack));
                    continue;
                }
                setter.getInventory().add(stack);
                ItemEntity drop = stack.isEmpty() ? null : setter.drop(stack, false);
                // At his feet is where he comes out, which can be far from the caster.
                if (drop != null && drop.level() == realm) {
                    recovery.returnFor(setter, arena.id()).ifPresent(home -> recovery.setReturn(drop, arena.id(), home));
                }
            }
        });
    }

    private static void owe(Map<UUID, List<ItemStack>> theirs, UUID setter, List<ItemStack> from) {
        var stacks = theirs.computeIfAbsent(setter, ignored -> new ArrayList<>());
        from.forEach(stack -> gather(stacks, stack));
    }

    /** A log can have been stripped by then, and a sapling can have grown. */
    private static boolean isGone(BlockState now) {
        return now.isAir() || now.getBlock() instanceof LiquidBlock || now.getBlock() instanceof BaseFireBlock;
    }

    /** What he set it from, with what the block holds now if that stays in there when it is mined by hand. */
    private static List<ItemStack> takenUp(ServerLevel realm, SetBlock block) {
        var holder = realm.getBlockEntity(block.cell());
        if (holder == null) return block.from();
        BlockState now = realm.getBlockState(block.cell());
        ItemStack own = block.from().getFirst();
        try {
            for (ItemStack drop : Block.getDrops(now, realm, block.cell(), holder)) {
                // A being in there is followed from place to place, so all of it lies down.
                if (!drop.is(own.getItem()) || !VesselLocations.tokens(drop).isEmpty()) continue;
                boolean full = !StackContents.of(drop).isEmpty();
                own.applyComponents(drop.getComponentsPatch());
                if (full) Clearable.tryClear(holder);
                break;
            }
        } catch (RuntimeException failure) {
            LOGGER.error("What {} at {} holds could not go home in it", now, block.cell(), failure);
        }
        return block.from();
    }

    private static <T> void asMade(ItemStack stack, DataComponentType<T> type) {
        stack.set(type, stack.getPrototype().get(type));
    }

    /** No stack becomes bigger than a bag takes it. */
    private static void gather(List<ItemStack> stacks, ItemStack more) {
        for (ItemStack stack : stacks) {
            if (!ItemStack.isSameItemSameComponents(stack, more)) continue;
            int fits = Math.min(more.getCount(), stack.getMaxStackSize() - stack.getCount());
            stack.grow(fits);
            more.shrink(fits);
            if (more.isEmpty()) return;
        }
        stacks.add(more);
    }
}
