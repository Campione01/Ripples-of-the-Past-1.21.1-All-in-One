package rotp.addons.scarymonsters.object;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.CopyWay;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.apply.OpenMenus;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.util.mod.LogOnce;

/**
 * A non-living source kept whole inside its dinosaur (owner: 保留原ntb屬性等，還原後無縫變回原屬性): a block as its state and its
 * block entity's full data, a carried item with its components. Entities use the dinosaur's SourceEntityNBT, as
 * creatures do. A killed object dinosaur drops what its object drops when mined, contents included. What would not come
 * back out of its dinosaur does not go into one. Server thread.
 */
public final class ObjectSources {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** What an object dinosaur's ObjectSource holds: an entity (its NBT is the dinosaur's SourceEntityNBT), a block, an item. */
    public static final String ENTITY = "entity";
    public static final String BLOCK = "block";
    public static final String ITEM = "item";
    /** A two-block source's other half (a bed's), kept beside the block it was taken with. */
    static final String OTHER_HALF = "OtherHalf";
    private static final String BLOCK_ENTITY = "BlockEntity";
    /** How far from where a reverted block's dinosaur stands its block may be put back. */
    static final int PLACE_RADIUS = 3;
    /** An object's size class by its box: small up to half a cubic block, medium up to two (a full block is medium). */
    static final double SMALL_VOLUME = 0.5D;
    static final double MEDIUM_VOLUME = 2.0D;

    private ObjectSources() {}

    public static ScaryDinosaurType size(float width, float height) {
        double volume = (double) width * width * height;
        if (volume <= SMALL_VOLUME) return ScaryDinosaurType.SMALL;
        return volume <= MEDIUM_VOLUME ? ScaryDinosaurType.MEDIUM : ScaryDinosaurType.LARGE;
    }

    /** A placed block's box: its shape's bounds, a full block when it has no shape. */
    public static AABB box(ServerLevel level, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getShape(level, pos);
        return shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
    }

    /** A carried block item's box: its block's default shape. */
    public static AABB box(ItemStack stack) {
        if (stack.getItem() instanceof BlockItem item) {
            VoxelShape shape = item.getBlock().defaultBlockState().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (!shape.isEmpty()) return shape.bounds();
        }
        return new AABB(0, 0, 0, 0.5D, 0.5D, 0.5D);
    }

    /** A placed block's material colour: its map colour there; -1 when it has none. */
    public static int materialColor(ServerLevel level, BlockPos pos, BlockState state) {
        // a bed is its dye on either half (vanilla colours only the foot; its head is wool)
        if (state.getBlock() instanceof BedBlock bed) return bed.getColor().getMapColor().col;
        MapColor color = state.getMapColor(level, pos);
        return color == MapColor.NONE ? -1 : color.col;
    }

    /** A carried block item's: its block's own map colour. */
    public static int materialColor(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return -1;
        if (item.getBlock() instanceof BedBlock bed) return bed.getColor().getMapColor().col;
        MapColor color = item.getBlock().defaultMapColor();
        return color == MapColor.NONE ? -1 : color.col;
    }

    /** An entity object's: a boat's planks, a block its pick item places, a minecart's iron, else wood (stands, frames). */
    public static int materialColor(Entity entity) {
        if (entity instanceof Boat boat) return boat.getVariant().getPlanks().defaultMapColor().col;
        ItemStack picked = entity.getPickResult();
        if (picked != null && picked.getItem() instanceof BlockItem) return materialColor(picked);
        if (entity instanceof AbstractMinecart) return MapColor.METAL.col;
        return MapColor.WOOD.col;
    }

    /**
     * The block with everything in it; null if it has to stay where it is. A menu of another mod near it is closed
     * first: it may go on handing out what the dinosaur holds then.
     */
    @Nullable
    public static CompoundTag captureBlock(ServerLevel level, BlockPos pos, BlockState state) {
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (pos.closerToCenterThan(player.position(), OpenMenus.REACH_BLOCKS)) {
                WorldCopies.closeMenuOfAnotherMod(player);
            }
        }
        CompoundTag tag = captureOne(level, pos);
        if (tag == null) return null;
        tag.putLong("Pos", pos.asLong());
        tag.putString("Dimension", level.dimension().location().toString());
        // a bed is two blocks: its other half goes with it (alone, it would break, and a head half drops a bed)
        BlockPos other = otherHalf(pos, state);
        if (other != null && level.getBlockState(other).is(state.getBlock())) {
            CompoundTag half = captureOne(level, other);
            if (half == null) return null;
            tag.put(OTHER_HALF, half);
        }
        return tag;
    }

    @Nullable
    private static CompoundTag captureOne(ServerLevel level, BlockPos pos) {
        BlockCopy copy = WorldCopies.takeBlock(level, pos);
        if (copy == null) return null;
        CompoundTag data = copy.data();
        // asked as it will be saved, without the object it was taken of
        if (data == null ? copy.state().hasBlockEntity()
                : !copy.knowsContents() || !returns(level, List.of(BlockCopy.of(pos, copy.state(), data)))) {
            LogOnce.warn(LOGGER, copy.state().getBlock(), "{} at {} cannot be kept in a dinosaur and stays as it is",
                    copy.state().getBlock(), pos.toShortString());
            return null;
        }
        CompoundTag tag = new CompoundTag();
        tag.put("State", NbtUtils.writeBlockState(copy.state()));
        if (data != null) tag.put(BLOCK_ENTITY, data.copy());
        return tag;
    }

    private static boolean returns(ServerLevel level, List<BlockCopy> copies) {
        return WorldCopies.returnable(level, copies, ProofItems.GO_BACK).size() == copies.size();
    }

    private static BlockCopy copyAt(BlockPos pos, BlockState state, CompoundTag block) {
        if (!block.contains(BLOCK_ENTITY, Tag.TAG_COMPOUND)) return BlockCopy.of(pos, state, null);
        CompoundTag data = block.getCompound(BLOCK_ENTITY).copy();
        data.putInt("x", pos.getX());
        data.putInt("y", pos.getY());
        data.putInt("z", pos.getZ());
        return BlockCopy.of(pos, state, data);
    }

    /** Where a two-block source's other half is (a bed's), or null. */
    @Nullable
    public static BlockPos otherHalf(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof BedBlock ? pos.relative(BedBlock.getConnectedDirection(state)) : null;
    }

    /**
     * Takes the block away without a drop: its block entity goes first, so the block finds nothing to spill when it is
     * replaced (a container's contents live on in the snapshot), vanilla or modded alike.
     */
    public static void removeBlock(ServerLevel level, BlockPos pos, BlockState state) {
        int flags = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
        BlockPos other = otherHalf(pos, state);
        if (other != null && level.getBlockState(other).is(state.getBlock())) {
            // neither half may break the other on its way out
            flags |= Block.UPDATE_KNOWN_SHAPE;
            BlockState otherState = level.getBlockState(other);
            level.removeBlockEntity(other);
            level.setBlock(other, otherState.getFluidState().createLegacyBlock(), flags);
        }
        level.removeBlockEntity(pos);
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), flags);
    }

    public static BlockState state(ServerLevel level, CompoundTag block) {
        return NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), block.getCompound("State"));
    }

    /**
     * Puts the block back where its dinosaur stands, or the nearest free spot within {@link #PLACE_RADIUS}, or where it
     * was taken from. False when there is no place or it cannot come back: the dinosaur then stays a dinosaur.
     */
    public static boolean placeBlock(ServerLevel level, CompoundTag block, Vec3 near) {
        return placeBlockAt(level, block, near) != null;
    }

    /** As {@link #placeBlock}, giving where the block went (a bed: its captured half), or null. */
    @Nullable
    public static BlockPos placeBlockAt(ServerLevel level, CompoundTag block, Vec3 near) {
        BlockState state = state(level, block);
        if (state.isAir()) return null;
        CompoundTag half = block.contains(OTHER_HALF, Tag.TAG_COMPOUND) ? block.getCompound(OTHER_HALF) : null;
        BlockState otherState = half != null ? state(level, half) : null;
        BlockPos spot = freeSpot(BlockPos.containing(near), pos -> fits(level, state, otherState, pos));
        if (spot == null && block.contains("Pos", Tag.TAG_LONG)
                && level.dimension().location().toString().equals(block.getString("Dimension"))) {
            BlockPos origin = BlockPos.of(block.getLong("Pos"));
            if (fits(level, state, otherState, origin)) spot = origin;
        }
        if (spot == null) return null;
        BlockPos other = otherState != null ? otherHalf(spot, state) : null;
        List<BlockCopy> copies = new ArrayList<>();
        copies.add(copyAt(spot, state, block));
        if (other != null) copies.add(copyAt(other, otherState, half));
        if (!returns(level, copies)) return null;
        int flags = other != null ? Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE : Block.UPDATE_ALL;
        if (!level.setBlock(spot, state, flags)) return null;
        if (other != null) level.setBlock(other, otherState, flags);
        fill(level, spot, block);
        if (other != null) fill(level, other, half);
        return spot;
    }

    /** What was in the block goes into the one that stands there now. What that does not take lies there. */
    private static void fill(ServerLevel level, BlockPos pos, CompoundTag block) {
        BlockCopy copy = copyAt(pos, level.getBlockState(pos), block);
        if (copy.data() == null) return;
        BlockRestore restore = WorldCopies.prepareBlocks(level, List.of(copy), ProofItems.GO_BACK);
        AtomicRollbackJournal.Outcome outcome =
                AtomicRollbackJournal.apply(List.of(restore.asJournalEntry("dinosaur_block")));
        if (outcome.applied()) {
            restore.commit();
            return;
        }
        LogOnce.warn(LOGGER, copy.state().getBlock(),
                "{} at {} did not take back what its dinosaur kept; it lies there",
                copy.state().getBlock(), pos.toShortString(), outcome.failure());
        WorldCopies.lay(level, pos.getCenter(), copy.items(level.registryAccess(), ProofItems.GO_BACK));
    }

    @Nullable
    private static BlockPos freeSpot(BlockPos center, Predicate<BlockPos> fits) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-PLACE_RADIUS, -PLACE_RADIUS, -PLACE_RADIUS),
                center.offset(PLACE_RADIUS, PLACE_RADIUS, PLACE_RADIUS))) {
            double distance = pos.distSqr(center);
            if (distance < nearest && fits.test(pos)) {
                best = pos.immutable();
                nearest = distance;
            }
        }
        return best;
    }

    private static boolean fits(ServerLevel level, BlockState state, @Nullable BlockState other, BlockPos pos) {
        if (!fits(level, state, pos)) return false;
        BlockPos half = other != null ? otherHalf(pos, state) : null;
        return half == null || fits(level, other, half);
    }

    private static boolean fits(ServerLevel level, BlockState state, BlockPos pos) {
        return isFree(level, pos) && state.canSurvive(level, pos);
    }

    private static boolean isFree(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getBlockState(pos).canBeReplaced() && level.getBlockEntity(pos) == null;
    }

    /**
     * A killed dinosaur's block: what it drops when mined lies there, and its contents. It stands in the nearest free
     * spot for this one call, unseen, and lets go of what it holds by its own rules: one spills it, one keeps it in its
     * item.
     */
    public static void breakBlock(ServerLevel level, CompoundTag block, Vec3 at) {
        BlockState state = state(level, block);
        if (state.isAir()) return;
        BlockPos center = BlockPos.containing(at);
        List<ItemStack> drops = new ArrayList<>();
        List<ItemStack> contents = List.of();
        BlockPos spot = block.contains(BLOCK_ENTITY, Tag.TAG_COMPOUND)
                ? freeSpot(center, pos -> isFree(level, pos)) : null;
        if (spot == null || !returns(level, List.of(copyAt(spot, state, block)))) {
            drops.addAll(Block.getDrops(state, level, center, null));
            contents = copyAt(center, state, block).items(level.registryAccess(), ProofItems.GO_BACK);
        }
        else {
            BlockState before = level.getBlockState(spot);
            int lying = itemsNear(level, spot);
            level.setBlock(spot, state, Block.UPDATE_KNOWN_SHAPE);
            fill(level, spot, block);
            BlockEntity blockEntity = level.getBlockEntity(spot);
            // the game lets bees out only for somebody who mines their hive
            if (blockEntity instanceof BeehiveBlockEntity hive) {
                hive.emptyAllLivingFromHive(null, state, BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
            }
            drops.addAll(Block.getDrops(state, level, spot, blockEntity));
            level.setBlock(spot, before, Block.UPDATE_KNOWN_SHAPE);
            // another mod's block may give its contents only to whoever mines it
            if (blockEntity != null && itemsNear(level, spot) == lying
                    && drops.stream().noneMatch(drop -> carriesAny(level, drop))) {
                contents = contents(level, blockEntity, block.getCompound(BLOCK_ENTITY));
            }
        }
        // a bed's loot comes from its head half, whichever half was taken
        if (block.contains(OTHER_HALF, Tag.TAG_COMPOUND)) {
            drops.addAll(Block.getDrops(state(level, block.getCompound(OTHER_HALF)), level, center, null));
        }
        drops.forEach(drop -> Block.popResource(level, center, drop));
        WorldCopies.lay(level, at, contents);
    }

    private static int itemsNear(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(PLACE_RADIUS)).size();
    }

    /** Whether the stack brings others with it, in whatever component its mod keeps them. */
    private static boolean carriesAny(ServerLevel level, ItemStack stack) {
        int[] forms = new int[1];
        ItemForm.forEach(stack, level.registryAccess(), (form, count) -> forms[0]++);
        return forms[0] > 1 || carriesItems(stack);
    }

    // A chest's item has an empty container by default: only one that holds items carries the contents (a shulker box).
    static boolean carriesItems(ItemStack stack) {
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return container != null && container.nonEmptyItems().iterator().hasNext() || bundle != null && !bundle.isEmpty();
    }

    private static List<ItemStack> contents(ServerLevel level, BlockEntity blockEntity, CompoundTag data) {
        List<ItemStack> items = new ArrayList<>();
        if (blockEntity instanceof Container container) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                ItemStack stack = container.getItem(slot);
                if (!stack.isEmpty()) items.add(stack.copy());
            }
            return items;
        }
        // Other mods' inventories: a vanilla-style "Items" list, or an ItemStackHandler saved under a key as {Items:[...]}.
        addItems(level, data, items);
        for (String key : data.getAllKeys()) {
            if (data.contains(key, Tag.TAG_COMPOUND)) addItems(level, data.getCompound(key), items);
        }
        return items;
    }

    private static void addItems(ServerLevel level, CompoundTag holder, List<ItemStack> items) {
        if (!holder.contains("Items", Tag.TAG_LIST)) return;
        ListTag list = holder.getList("Items", Tag.TAG_COMPOUND);
        for (int index = 0; index < list.size(); index++) {
            ItemStack.parse(level.registryAccess(), list.getCompound(index)).ifPresent(items::add);
        }
    }

    /** The stack as its dinosaur keeps it; null if it has to stay where it is. */
    @Nullable
    public static CompoundTag captureItem(ServerLevel level, ItemStack stack) {
        Tag saved = ForeignCode.get(() -> stack.save(level.registryAccess()), failure -> LogOnce.warn(LOGGER,
                stack.getItem(), "{} cannot be kept in a dinosaur and stays as it is", stack.getItem(), failure));
        if (saved == null) return null;
        CompoundTag tag = new CompoundTag();
        tag.put("Stack", saved);
        return item(level, tag).isEmpty() ? null : tag;
    }

    public static ItemStack item(ServerLevel level, CompoundTag item) {
        return ItemStack.parseOptional(level.registryAccess(), item.getCompound("Stack"));
    }

    /** A carried item comes back into its owner's inventory if he is near, else it lies where its dinosaur stood. */
    public static boolean returnItem(ServerLevel level, CompoundTag item, Vec3 at, @Nullable UUID owner) {
        ItemStack stack = item(level, item);
        if (stack.isEmpty()) return false;
        ServerPlayer player = owner != null && level.getPlayerByUUID(owner) instanceof ServerPlayer online ? online : null;
        if (player != null && player.distanceToSqr(at) <= 64.0D * 64.0D && player.getInventory().add(stack)) return true;
        ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, stack);
        dropped.setDefaultPickUpDelay();
        return level.addFreshEntity(dropped);
    }

    /**
     * All of an entity without its riders, which stay in the world; null if it has to stay as it is, because it could
     * not be made again from what is saved. Changes nothing.
     */
    @Nullable
    public static CompoundTag captureEntity(ServerLevel level, Entity entity) {
        if (entity.isRemoved() || !entity.getType().canSerialize()) return null;
        EntityCopy copy = WorldCopies.takeEntity(entity);
        if (copy == null || copy.way() == CopyWay.OBJECT || !EntityCopies.canMake(copy.data(), level)) {
            LogOnce.warn(LOGGER, entity.getType(), "{} cannot be kept in a dinosaur and stays as it is",
                    EntityType.getKey(entity.getType()));
            return null;
        }
        return copy.data();
    }

    /**
     * Lets an entity out of its dinosaur into the level.
     *
     * @param may asked before it joins, where it will stand
     * @return null if it is not there now: then nothing has changed, and the dinosaur keeps it
     */
    @Nullable
    public static Entity returnEntity(ServerLevel level, CompoundTag source, Vec3 at, Predicate<Entity> may) {
        CompoundTag data = source.copy();
        // of an older save: they stayed in the world then as well
        data.remove("Passengers");
        EntityCopies.Made made = EntityCopies.make(data, level, false);
        if (made == null) return null;
        Entity entity = made.being();
        EntityType<?> type = entity.getType();
        ForeignCode.run(() -> {
            entity.moveTo(at);
            if (may.test(entity)) level.tryAddFreshEntityWithPassengers(entity);
        }, failure -> LogOnce.warn(LOGGER, type, "Another mod failed as {} came out of its dinosaur at {}",
                EntityType.getKey(type), at, failure));
        if (!entity.isAddedToLevel()) {
            EntityCopies.dispose(entity);
            return null;
        }
        WorldCopies.lay(level, at, made.over());
        return entity;
    }

    public static void removeEntity(Entity entity) {
        // Transfer out of the level without a destructive removal that spills a vehicle's inventory.
        entity.remove(Entity.RemovalReason.CHANGED_DIMENSION);
    }

    /**
     * An entity object's own breaking, where its dinosaur died and it is back in the world: struck as by an explosion
     * until it breaks (vehicles drop themselves and their contents, frames their item, then themselves, armour stands
     * their equipment). One that does not break drops its pick item.
     */
    public static void breakEntity(ServerLevel level, Entity entity) {
        for (int attempt = 0; attempt < 4 && !entity.isRemoved(); attempt++) {
            entity.hurt(level.damageSources().explosion(null, null), 1000.0F);
        }
        if (!entity.isRemoved()) {
            ItemStack picked = entity.getPickResult();
            if (picked != null && !picked.isEmpty()) entity.spawnAtLocation(picked);
            entity.discard();
        }
    }
}
