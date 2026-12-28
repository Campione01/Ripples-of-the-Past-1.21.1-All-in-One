package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.mixin.ItemFrameAccessor;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Finds the cells of blocks, things and bodies. A store that will not say plainly what lies in a cell does not offer that cell. */
public final class Cells {
    /** The most cells that are listed of one holder; a store of a whole network can have thousands. */
    public static final int MOST = 256;
    private static final EquipmentSlot[] WORN = EquipmentSlot.values();

    public enum State {
        OPEN,
        /** It has no cells. */
        NONE,
        /** What lies in it is decided when somebody opens it for the first time. */
        UNOPENED,
        /** Not all of it is loaded. */
        LOST
    }

    /**
     * @param blocks   every block these cells are in, both halves of a large chest
     * @param perBlock how many cells each of these has
     */
    public record Found(State state, List<Cell> cells, List<BlockPos> blocks, int perBlock) {
        public static final Found NOTHING = new Found(State.NONE);

        private Found(State state) {
            this(state, List.of(), List.of(), 0);
        }

        /** The number of a cell, counted through both halves of a large chest. */
        public int number(CellRef cell) {
            return cell.holder().left().map(place -> blocks.indexOf(place.pos()) * perBlock).orElse(0) + cell.slot();
        }
    }

    private Cells() {}

    /** Both halves of a large chest are one store, in the order of its own window. */
    public static Found in(ServerLevel level, BlockPos pos) {
        var state = loaded(level, pos);
        if (state == null) return new Found(State.LOST);
        var blocks = List.of(pos.immutable());
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            if (loaded(level, pos.relative(ChestBlock.getConnectedDirection(state))) == null) return new Found(State.LOST);
            var other = BlockOverwrites.otherChestHalf(level, pos, state);
            if (other != null) {
                blocks = state.getValue(ChestBlock.TYPE) == ChestType.RIGHT ? List.of(blocks.getFirst(), other)
                        : List.of(other, blocks.getFirst());
            }
        }
        var cells = new ArrayList<Cell>();
        int perBlock = 0;
        for (var block : blocks) {
            var store = store(level, block);
            if (store == null) return new Found(State.NONE);
            if (store.unopened()) return new Found(State.UNOPENED);
            store.addTo(cells);
            perBlock = store.size();
        }
        return new Found(cells.isEmpty() ? State.NONE : State.OPEN, List.copyOf(cells), blocks, perBlock);
    }

    /** What a body wears and holds, a player's whole inventory, or what a thing carries. */
    public static Found of(Entity holder) {
        var cells = new ArrayList<Cell>();
        if (holder instanceof ServerPlayer player) {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) cells.add(new BagCell(player, slot));
            cells.addAll(CuriosSlotOverwrites.cells(player, MOST - cells.size()));
        } else if (holder instanceof LivingEntity body && !(body instanceof Player) && !(body instanceof StandEntity)) {
            for (var slot : WORN) {
                if (!body.getItemBySlot(slot).isEmpty() || hasPlace(body, slot)) cells.add(new WornCell(body, slot));
            }
            cells.addAll(CuriosSlotOverwrites.cells(body, MOST - cells.size()));
        }
        var store = store(holder);
        if (store != null) {
            if (store.unopened()) return new Found(State.UNOPENED);
            store.addTo(cells);
        }
        return cells.isEmpty() ? new Found(State.NONE) : new Found(State.OPEN, List.copyOf(cells), List.of(), 0);
    }

    /** An item frame of which the game itself gives nobody what hangs in it. */
    public static boolean isSealedFrame(Entity holder) {
        return holder instanceof ItemFrameAccessor frame && (frame.rotpTwoh$isFixed() || holder.isInvulnerable());
    }

    /** The cell as it is now, or null where its holder is not there or not loaded, or has no such cell any more. */
    @Nullable
    public static Cell find(MinecraftServer server, CellRef ref) {
        return ref.holder().map(block -> {
            var level = server.getLevel(block.dimension());
            var store = level == null ? null : store(level, block.pos());
            return store == null || store.unopened() ? null : store.cell(ref.slot());
        }, id -> {
            var holder = body(server, id);
            if (holder == null) return null;
            switch (ref.part()) {
                case BAG -> {
                    return holder instanceof ServerPlayer player && ref.slot() >= 0
                            && ref.slot() < player.getInventory().getContainerSize() ? new BagCell(player, ref.slot()) : null;
                }
                case WORN -> {
                    return holder instanceof LivingEntity body && ref.slot() >= 0 && ref.slot() < WORN.length
                            ? new WornCell(body, WORN[ref.slot()]) : null;
                }
                case CURIO -> {
                    return holder instanceof LivingEntity body ? CuriosSlotOverwrites.cell(body, ref) : null;
                }
                default -> {
                    var store = store(holder);
                    return store == null || store.unopened() ? null : store.cell(ref.slot());
                }
            }
        });
    }

    /**
     * The slot of a body in which the thing of this cell is held or worn; null for one in a bag, in Curios or in a store.
     *
     * @param holder the cell's, null where it is not there or not loaded
     */
    @Nullable
    public static EquipmentSlot slotOf(CellRef ref, @Nullable Entity holder) {
        if (ref.part() == CellRef.Part.WORN) return ref.slot() >= 0 && ref.slot() < WORN.length ? WORN[ref.slot()] : null;
        if (ref.part() != CellRef.Part.BAG) return null;
        if (ref.slot() == Inventory.SLOT_OFFHAND) return EquipmentSlot.OFFHAND;
        return holder instanceof Player player && ref.slot() == player.getInventory().selected ? EquipmentSlot.MAINHAND
                : armour(ref.slot());
    }

    /** By its number in a player's inventory; null for a cell of the bag and for the other hand. */
    @Nullable
    private static EquipmentSlot armour(int slot) {
        for (var worn : WORN) {
            if (worn.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && worn.getIndex(Inventory.INVENTORY_SIZE) == slot) return worn;
        }
        return null;
    }

    /** A living body or a thing, wherever it is loaded. */
    @Nullable
    static Entity body(MinecraftServer server, UUID id) {
        for (var level : server.getAllLevels()) {
            var found = level.getEntity(id);
            if (found != null && found.isAlive()) return found;
        }
        return null;
    }

    @Nullable
    private static BlockState loaded(ServerLevel level, BlockPos pos) {
        var chunk = level.isOutsideBuildHeight(pos) ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    /** Whether a body can be given something to wear or to hold where it has nothing. */
    private static boolean hasPlace(LivingEntity body, EquipmentSlot slot) {
        if (slot == EquipmentSlot.BODY) return body instanceof Mob && body.canUseSlot(slot);
        if (body instanceof ArmorStand stand && !slot.isArmor() && !stand.isShowArms()) return false;
        return body instanceof ArmorStand || body instanceof Giant || body instanceof Zombie || body instanceof AbstractSkeleton
                || body instanceof AbstractIllager || body instanceof AbstractPiglin || body instanceof AbstractVillager
                || body instanceof Witch
                || slot == EquipmentSlot.MAINHAND && body instanceof Mob mob && mob.canPickUpLoot();
    }

    /** What a mod's thing keeps in slots of its own; null for a body and for what has a {@link Container}. Server side. */
    @Nullable
    public static IItemHandlerModifiable handler(Entity thing) {
        return !(thing instanceof LivingEntity || thing instanceof Container || thing instanceof ItemFrame || thing instanceof ItemEntity)
                && thing.getCapability(Capabilities.ItemHandler.ENTITY) instanceof IItemHandlerModifiable items ? items : null;
    }

    private interface Store {
        boolean unopened();

        int size();

        @Nullable
        Cell cell(int slot);

        default void addTo(List<Cell> cells) {
            for (int slot = 0; slot < size() && cells.size() < MOST; slot++) {
                var cell = cell(slot);
                if (cell != null) cells.add(cell);
            }
        }
    }

    @Nullable
    private static Store store(ServerLevel level, BlockPos pos) {
        var state = loaded(level, pos);
        var block = state == null ? null : level.getBlockEntity(pos);
        if (block == null) return null;
        var place = GlobalPos.of(level.dimension(), pos.immutable());
        var centre = Vec3.atCenterOf(pos);
        if (block instanceof Container container) {
            return new ContainerStore(container, block instanceof RandomizableContainer loot && loot.getLootTable() != null,
                    level, centre, slot -> CellRef.of(place, slot), block);
        }
        return BlockOverwrites.itemHandler(level, pos, state, block, null) instanceof IItemHandlerModifiable handler
                ? new HandlerStore(handler, level, centre, slot -> CellRef.of(place, slot), block) : null;
    }

    @Nullable
    private static Store store(Entity holder) {
        if (!(holder.level() instanceof ServerLevel level)) return null;
        if (holder instanceof AbstractHorse horse) return new HorseStore(horse, level);
        if (holder instanceof ItemFrame frame) return new FrameStore(frame, level);
        Refs refs = slot -> CellRef.of(holder.getUUID(), CellRef.Part.STORE, slot);
        var items = handler(holder);
        if (items != null) return new HandlerStore(items, level, holder.position(), refs, null);
        if (!(holder instanceof Container container) || holder instanceof Player) return null;
        return new ContainerStore(container, holder instanceof ContainerEntity loot && loot.getLootTable() != null,
                level, holder.position(), refs, null);
    }

    private interface Refs {
        CellRef of(int slot);
    }

    private record ContainerStore(Container container, boolean unopened, ServerLevel level, Vec3 place, Refs refs,
            @Nullable BlockEntity block) implements Store {
        @Override
        public int size() {
            return container.getContainerSize();
        }

        @Override
        public Cell cell(int slot) {
            return slot < 0 || slot >= size() || overfull(container.getItem(slot)) ? null
                    : new ContainerCell(refs.of(slot), container, slot, level, place, block);
        }
    }

    private record HorseStore(AbstractHorse horse, ServerLevel level) implements Store {
        private static final int SADDLE = 0;

        @Override
        public boolean unopened() {
            return false;
        }

        @Override
        public int size() {
            return horse.getInventory().getContainerSize();
        }

        @Override
        public Cell cell(int slot) {
            var bag = horse.getInventory();
            if (slot < 0 || slot >= size() || slot == SADDLE && bag.getItem(slot).isEmpty() && !horse.isSaddleable()) return null;
            return new ContainerCell(CellRef.of(horse.getUUID(), CellRef.Part.STORE, slot), bag, slot, level, horse.position(), null) {
                @Override
                boolean accepts(ItemStack stack) {
                    return slot != SADDLE || stack.is(Items.SADDLE);
                }
            };
        }
    }

    private record FrameStore(ItemFrame frame, ServerLevel level) implements Store {
        @Override
        public boolean unopened() {
            return false;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        @Nullable
        public Cell cell(int slot) {
            return slot == 0 ? new FrameCell(frame, level) : null;
        }
    }

    private record HandlerStore(IItemHandlerModifiable items, ServerLevel level, Vec3 place, Refs refs, @Nullable BlockEntity block)
            implements Store {
        @Override
        public boolean unopened() {
            return false;
        }

        @Override
        public int size() {
            return items.getSlots();
        }

        /** A cell it would not hand out whole, or that holds more than a stack, is no plain place for a stack. */
        @Override
        public Cell cell(int slot) {
            if (slot < 0 || slot >= size()) return null;
            var stack = items.getStackInSlot(slot);
            return overfull(stack) || !stack.isEmpty() && !ItemStack.matches(items.extractItem(slot, stack.getCount(), true), stack)
                    ? null : new HandlerCell(refs.of(slot), this, slot);
        }
    }

    private static boolean overfull(ItemStack stack) {
        return stack.getCount() > stack.getMaxStackSize();
    }

    private static class ContainerCell extends Cell {
        private final Container container;
        private final int slot;
        private final ServerLevel level;
        private final Vec3 place;
        @Nullable
        private final BlockEntity block;

        private ContainerCell(CellRef ref, Container container, int slot, ServerLevel level, Vec3 place, @Nullable BlockEntity block) {
            super(ref);
            this.container = container;
            this.slot = slot;
            this.level = level;
            this.place = place;
            this.block = block;
        }

        @Override
        public ItemStack stack() {
            return container.getItem(slot);
        }

        @Override
        public int limit(ItemStack stack) {
            return container.getMaxStackSize(stack);
        }

        @Override
        boolean accepts(ItemStack stack) {
            return container.canPlaceItem(slot, stack)
                    && (!(block instanceof ShulkerBoxBlockEntity box) || box.canPlaceItemThroughFace(slot, stack, null));
        }

        @Override
        void set(ItemStack stack) {
            container.setItem(slot, stack);
        }

        @Override
        void changed() {
            container.setChanged();
        }

        @Override
        ServerLevel level() {
            return level;
        }

        @Override
        Vec3 place() {
            return place;
        }
    }

    private static final class HandlerCell extends Cell {
        private final HandlerStore store;
        private final int slot;

        private HandlerCell(CellRef ref, HandlerStore store, int slot) {
            super(ref);
            this.store = store;
            this.slot = slot;
        }

        @Override
        public ItemStack stack() {
            return store.items().getStackInSlot(slot);
        }

        @Override
        public int limit(ItemStack stack) {
            return Math.min(store.items().getSlotLimit(slot), stack.getMaxStackSize());
        }

        @Override
        boolean accepts(ItemStack stack) {
            return store.items().isItemValid(slot, stack)
                    && (!stack().isEmpty() || store.items().insertItem(slot, stack, true).isEmpty());
        }

        @Override
        void set(ItemStack stack) {
            store.items().setStackInSlot(slot, stack);
        }

        @Override
        void changed() {
            if (store.block() != null) store.block().setChanged();
        }

        @Override
        ServerLevel level() {
            return store.level();
        }

        @Override
        Vec3 place() {
            return store.place();
        }
    }

    private static final class FrameCell extends Cell {
        /** The game hangs no map with more marks than this into a frame, and each frame is one of them. */
        private static final int MOST_MARKS = 256;

        private final ItemFrame frame;
        private final ServerLevel level;

        private FrameCell(ItemFrame frame, ServerLevel level) {
            super(CellRef.of(frame.getUUID(), CellRef.Part.STORE, 0));
            this.frame = frame;
            this.level = level;
        }

        @Override
        public ItemStack stack() {
            return frame.getItem();
        }

        @Override
        public int limit(ItemStack stack) {
            return 1;
        }

        @Override
        boolean accepts(ItemStack stack) {
            var map = stack.is(Items.FILLED_MAP) ? MapItem.getSavedData(stack, level) : null;
            return map == null || !map.isTrackedCountOverLimit(MOST_MARKS);
        }

        /** The map that leaves has to lose the mark of this frame first. */
        @Override
        void set(ItemStack stack) {
            frame.removeFramedMap(frame.getItem());
            frame.setItem(stack);
        }

        @Override
        void changed() {}

        @Override
        ServerLevel level() {
            return level;
        }

        @Override
        Vec3 place() {
            return frame.position();
        }
    }

    private static final class WornCell extends Cell {
        private final LivingEntity body;
        private final EquipmentSlot slot;

        private WornCell(LivingEntity body, EquipmentSlot slot) {
            super(CellRef.of(body.getUUID(), CellRef.Part.WORN, slot.ordinal()));
            this.body = body;
            this.slot = slot;
        }

        @Override
        public ItemStack stack() {
            return body.getItemBySlot(slot);
        }

        @Override
        public int limit(ItemStack stack) {
            return slot.isArmor() ? 1 : stack.getMaxStackSize();
        }

        @Override
        boolean accepts(ItemStack stack) {
            return !slot.isArmor() || (slot == EquipmentSlot.BODY ? body instanceof Mob mob && mob.isBodyArmorItem(stack)
                    : stack.canEquip(slot, body));
        }

        @Override
        void set(ItemStack stack) {
            body.setItemSlot(slot, stack);
        }

        @Override
        void changed() {}

        @Override
        ServerLevel level() {
            return (ServerLevel) body.level();
        }

        @Override
        Vec3 place() {
            return body.position();
        }
    }

    private static final class BagCell extends Cell {
        private final ServerPlayer player;
        private final int slot;

        private BagCell(ServerPlayer player, int slot) {
            super(CellRef.of(player.getUUID(), CellRef.Part.BAG, slot));
            this.player = player;
            this.slot = slot;
        }

        /** Null for a cell of the bag and for the other hand. */
        @Nullable
        private EquipmentSlot armour() {
            return Cells.armour(slot);
        }

        @Override
        public ItemStack stack() {
            return player.getInventory().getItem(slot);
        }

        @Override
        public int limit(ItemStack stack) {
            return armour() != null ? 1 : stack.getMaxStackSize();
        }

        @Override
        boolean accepts(ItemStack stack) {
            var worn = armour();
            return worn == null || stack.canEquip(worn, player);
        }

        @Override
        void set(ItemStack stack) {
            player.getInventory().setItem(slot, stack);
        }

        @Override
        void changed() {
            player.getInventory().setChanged();
        }

        @Override
        ServerLevel level() {
            return player.serverLevel();
        }

        @Override
        Vec3 place() {
            return player.position();
        }
    }
}
