package rotp.addons.milagroman;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

/** Where money that has left the host's hands was seen last: the block of a container, or an entity that is or holds it. */
record Place(ResourceKey<Level> dimension, @Nullable BlockPos block, @Nullable UUID entity) {
    static Place of(Entity entity) {
        return new Place(entity.level().dimension(), null, entity.getUUID());
    }

    static Place of(Level level, BlockPos block) {
        return new Place(level.dimension(), block.immutable(), null);
    }

    /** Takes this money away from here, if this is loaded now. What is not loaded is worth nothing all the same. */
    void clear(MinecraftServer server, MoneyMark mark) {
        ServerLevel level = server.getLevel(dimension);
        if (level == null) return;
        if (block != null) {
            if (!level.isLoaded(block)) return;
            Container container = HopperBlockEntity.getContainerAt(level, block);
            if (container != null) clear(container, mark);
        } else if (entity != null) {
            clear(level.getEntity(entity), mark);
        }
    }

    static void clear(Container container, MoneyMark mark) {
        boolean changed = false;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (mark.equals(Money.mark(container.getItem(i)))) {
                container.setItem(i, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (changed) container.setChanged();
    }

    private static void clear(@Nullable Entity holder, MoneyMark mark) {
        switch (holder) {
            case ItemEntity lying when mark.equals(Money.mark(lying.getItem())) -> lying.discard();
            case ItemFrame frame when mark.equals(Money.mark(frame.getItem())) -> frame.setItem(ItemStack.EMPTY);
            case Container container -> clear(container, mark);
            case LivingEntity living -> {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    if (mark.equals(Money.mark(living.getItemBySlot(slot)))) living.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
            case null, default -> {}
        }
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Dimension", dimension.location().toString());
        if (block != null) tag.putLong("Block", block.asLong());
        if (entity != null) tag.putUUID("Entity", entity);
        return tag;
    }

    static Place load(CompoundTag tag) {
        return new Place(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("Dimension"))),
                tag.contains("Block") ? BlockPos.of(tag.getLong("Block")) : null, tag.hasUUID("Entity") ? tag.getUUID("Entity") : null);
    }
}
