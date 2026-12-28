package rotp.addons.scarymonsters.tool;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.state.DinosaurToolData.Location;

final class DinosaurToolTracking {
    static final EquipmentSlot[] EQUIPMENT = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY};
    private static final int MAX_CONTAINER_SLOTS = 54;

    record Found(ItemStack stack, Location location, boolean removable, Runnable changed) {
        void restore() {
            DinosaurTools.restore(stack);
            changed.run();
        }
    }

    private DinosaurToolTracking() {}

    static void applied(ServerPlayer owner, ItemStack stack, DinosaurizedTool mark) {
        ServerLevel level = owner.serverLevel();
        DinosaurToolData data = DinosaurToolData.get(level);
        data.recordResolve(mark.owner(), DinosaurTools.resolve(owner));
        ToolPlace place = owner.getMainHandItem() == stack ? ToolPlace.MAIN_HAND
                : owner.getOffhandItem() == stack ? ToolPlace.OFF_HAND : ToolPlace.UNKNOWN;
        data.observe(mark.id(), mark.owner(), stack, level.getGameTime(), Location.of(place));
    }

    static void equipment(ServerLevel level, LivingEntity wearer, EquipmentSlot slot, ItemStack stack) {
        var mark = DinosaurTools.get(stack);
        if (mark == null) return;
        observe(level, stack, onWearer(wearer, slot, mark.owner()), () -> {});
    }

    static void repair(ServerPlayer player, EquipmentSlot slot, int repair) {
        ItemStack stack = player.getItemBySlot(slot);
        var mark = DinosaurTools.get(stack);
        if (mark == null) return;
        ServerLevel level = player.serverLevel();
        var data = DinosaurToolData.get(level);
        if (!reconcile(level, data, stack, mark, () -> {})) return;
        int kills = mark.kills() == Integer.MAX_VALUE ? mark.kills() : mark.kills() + 1;
        stack.set(rotp.addons.scarymonsters.ScaryMonstersAddon.DINOSAURIZED_TOOL.get(),
                new DinosaurizedTool(mark.id(), mark.owner(), mark.since(), kills, mark.ownMaxDamage()));
        if (!DinosaurToolRules.hostsAnubis(stack)) stack.setDamageValue(Math.max(0, stack.getDamageValue() - repair));
        data.observe(mark.id(), mark.owner(), stack, level.getGameTime(), onWearer(player, slot, mark.owner()));
    }

    static void pickup(ServerPlayer player, ItemStack original) {
        var mark = DinosaurTools.get(original);
        if (mark == null) return;
        Inventory inventory = player.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (sameId(stack, mark.id())) {
                observe(player.serverLevel(), stack, inInventory(player, index, mark.owner()), inventory::setChanged);
                break;
            }
        }
    }

    static void ground(ServerLevel level, ItemEntity entity) {
        ItemStack stack = entity.getItem();
        if (!DinosaurTools.isDinosaurized(stack)) return;
        observe(level, stack, Location.entity(ToolPlace.GROUND, entity, Component.empty()), () -> entity.setItem(stack.copy()));
    }

    static void close(ServerPlayer player, AbstractContainerMenu menu, @Nullable Location compoundLocation) {
        int checked = 0;
        for (var slot : menu.slots) {
            Container container = slot.container;
            if (container instanceof Inventory) continue;
            if (checked++ >= MAX_CONTAINER_SLOTS) break;
            ItemStack stack = slot.getItem();
            if (!DinosaurTools.isDinosaurized(stack)) continue;
            if (container instanceof BlockEntity block) {
                observe(player.serverLevel(), stack, Location.block(player.serverLevel(), block.getBlockPos()), slot::setChanged);
            } else if (container instanceof net.minecraft.world.entity.Entity entity) {
                observe(player.serverLevel(), stack, Location.entity(ToolPlace.CONTAINER, entity, Component.empty()), slot::setChanged);
            } else if (container instanceof CompoundContainer && compoundLocation != null) {
                observe(player.serverLevel(), stack, compoundLocation, slot::setChanged);
            }
        }
    }

    static Map<UUID, Found> find(ServerPlayer owner) {
        Map<UUID, Found> found = new HashMap<>();
        scanPlayer(owner, owner, found);
        var ender = owner.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            match(owner, owner.serverLevel(), ender.getItem(i), Location.of(ToolPlace.ENDER_CHEST),
                    false, ender::setChanged, found);
        }
        for (ServerPlayer other : owner.server.getPlayerList().getPlayers()) {
            if (other != owner) scanPlayer(owner, other, found);
        }
        var data = DinosaurToolData.get(owner.serverLevel());
        for (var row : data.owned(owner.getUUID())) {
            if (!found.containsKey(row.getKey())) findLast(owner, row.getKey(), row.getValue().location(), found);
        }
        return found;
    }

    private static void scanPlayer(ServerPlayer owner, ServerPlayer player, Map<UUID, Found> found) {
        var inventory = player.getInventory();
        boolean onOwner = player == owner;
        var level = player.serverLevel();
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            var stack = inventory.getItem(index);
            match(owner, level, stack, inInventory(player, index, owner.getUUID()), onOwner, inventory::setChanged, found);
            scanInside(owner, player, stack, found);
        }
        var cursor = player.containerMenu.getCarried();
        match(owner, level, cursor, onOwner ? Location.of(ToolPlace.INVENTORY) : otherPlayer(player),
                onOwner, () -> player.containerMenu.broadcastChanges(), found);
        scanInside(owner, player, cursor, found);
    }

    private static void scanInside(ServerPlayer owner, ServerPlayer player, ItemStack outer, Map<UUID, Found> found) {
        var contents = outer.get(DataComponents.CONTAINER);
        if (contents != null && contents.nonEmptyItems().iterator().hasNext()) {
            scanContents(owner, player, contents.stream().toList(),
                    items -> outer.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items)), found);
        }
        var bundle = outer.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            scanContents(owner, player, bundle.itemCopyStream().toList(),
                    items -> outer.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(items)), found);
        }
    }

    private static void scanContents(ServerPlayer owner, ServerPlayer player, List<ItemStack> items,
            java.util.function.Consumer<List<ItemStack>> write, Map<UUID, Found> found) {
        boolean onOwner = owner == player;
        Location location = onOwner ? Location.of(ToolPlace.INSIDE_ITEM) : otherPlayer(player);
        List<ItemStack> contents = new ArrayList<>(items);
        for (int i = 0; i < contents.size(); i++) {
            var item = contents.get(i);
            var mark = DinosaurTools.get(item);
            if (mark == null || !mark.owner().equals(owner.getUUID()) || found.containsKey(mark.id())) continue;
            // Component payloads are immutable values. Replace the nested stack and then the component.
            ItemStack copy = item.copy();
            contents.set(i, copy);
            match(owner, player.serverLevel(), copy, location, onOwner, () -> {
                write.accept(contents.stream().map(ItemStack::copy).toList());
                player.containerMenu.broadcastChanges();
            }, found);
        }
    }

    private static void findLast(ServerPlayer owner, UUID id, Location location, Map<UUID, Found> found) {
        if (location.dimension() == null) return;
        ServerLevel level = owner.server.getLevel(location.dimension());
        if (level == null) return;
        var entity = location.entity() == null ? null : level.getEntity(location.entity());
        if (entity instanceof ItemEntity drop && location.place() == ToolPlace.GROUND) {
            var stack = drop.getItem();
            if (sameId(stack, id)) match(owner, level, stack, Location.entity(ToolPlace.GROUND, drop, Component.empty()), false,
                    () -> drop.setItem(stack.copy()), found);
        } else if (entity instanceof LivingEntity mob && location.place() == ToolPlace.MOB) {
            for (EquipmentSlot slot : EQUIPMENT) {
                var stack = mob.getItemBySlot(slot);
                if (sameId(stack, id)) match(owner, level, stack, onWearer(mob, slot, owner.getUUID()), false, () -> {}, found);
            }
        } else if (location.place() == ToolPlace.CONTAINER) {
            var container = entity instanceof Container held ? held : containerAt(level, location.pos());
            if (container == null) return;
            for (int slot = 0; slot < Math.min(container.getContainerSize(), MAX_CONTAINER_SLOTS); slot++) {
                var stack = container.getItem(slot);
                if (sameId(stack, id)) match(owner, level, stack, location, false, container::setChanged, found);
            }
        }
    }

    @Nullable
    private static Container containerAt(ServerLevel level, @Nullable BlockPos pos) {
        if (pos == null || !level.hasChunkAt(pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && level.hasChunkAt(pos.relative(ChestBlock.getConnectedDirection(state)))) {
            return ChestBlock.getContainer(chest, state, level, pos, true);
        }
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    private static boolean sameId(ItemStack stack, UUID id) {
        var mark = DinosaurTools.get(stack);
        return mark != null && id.equals(mark.id());
    }

    private static void match(ServerPlayer owner, ServerLevel level, ItemStack stack, Location location, boolean removable,
            Runnable changed, Map<UUID, Found> found) {
        var mark = DinosaurTools.get(stack);
        if (mark != null && mark.owner().equals(owner.getUUID()) && !found.containsKey(mark.id())
                && observe(level, stack, location, changed)) {
            found.put(mark.id(), new Found(stack, location, removable, changed));
        }
    }

    private static boolean observe(ServerLevel level, ItemStack stack, Location location, Runnable changed) {
        var mark = DinosaurTools.get(stack);
        if (mark == null) return false;
        var data = DinosaurToolData.get(level);
        if (!reconcile(level, data, stack, mark, changed)) return false;
        data.observe(mark.id(), mark.owner(), stack, level.getGameTime(), location);
        return true;
    }

    private static boolean reconcile(ServerLevel level, DinosaurToolData data, ItemStack stack,
            DinosaurizedTool mark, Runnable changed) {
        var entry = data.get(mark.id());
        if (entry != null && !entry.owner().equals(mark.owner())) return false;
        if (entry != null && entry.revoked()) {
            DinosaurTools.restore(stack);
            changed.run();
            data.remove(mark.id());
            return false;
        }
        if (entry == null) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(mark.owner());
            int resolve = owner == null ? data.lastResolve(mark.owner()) : DinosaurTools.resolve(owner);
            if (data.used(mark.owner()) >= DinosaurToolRules.cap(resolve, DinosaurTools.serverTuning())) {
                DinosaurTools.restore(stack);
                changed.run();
                return false;
            }
            data.recordResolve(mark.owner(), resolve);
        }
        int previous = stack.getMaxDamage();
        DinosaurTools.calibrate(stack);
        if (stack.getMaxDamage() != previous) changed.run();
        return true;
    }

    private static Location inInventory(ServerPlayer player, int index, UUID owner) {
        if (!player.getUUID().equals(owner)) return otherPlayer(player);
        if (index == player.getInventory().selected) return Location.of(ToolPlace.MAIN_HAND);
        return Location.of(switch (index) {
            case Inventory.SLOT_OFFHAND -> ToolPlace.OFF_HAND;
            case 36 -> ToolPlace.FEET;
            case 37 -> ToolPlace.LEGS;
            case 38 -> ToolPlace.CHEST;
            case 39 -> ToolPlace.HEAD;
            default -> ToolPlace.INVENTORY;
        });
    }

    private static Location onWearer(LivingEntity wearer, EquipmentSlot slot, UUID owner) {
        if (!(wearer instanceof ServerPlayer player)) {
            return holder(ToolPlace.MOB, wearer);
        }
        if (!player.getUUID().equals(owner)) return otherPlayer(player);
        return Location.of(switch (slot) {
            case MAINHAND -> ToolPlace.MAIN_HAND;
            case OFFHAND -> ToolPlace.OFF_HAND;
            case HEAD -> ToolPlace.HEAD;
            case CHEST -> ToolPlace.CHEST;
            case LEGS -> ToolPlace.LEGS;
            case FEET -> ToolPlace.FEET;
            case BODY -> ToolPlace.INVENTORY;
        });
    }

    private static Location otherPlayer(ServerPlayer player) {
        return holder(ToolPlace.OTHER_PLAYER, player);
    }

    private static Location holder(ToolPlace place, LivingEntity entity) {
        var name = entity.getDisplayName().copy().withStyle(style -> style.withHoverEvent(null).withInsertion(null));
        return Location.entity(place, entity, name);
    }
}
