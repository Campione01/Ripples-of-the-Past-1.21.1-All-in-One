package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;

/** A server-side item write stays attached to the stack seen when it was armed. */
record TwohItemWriteTarget(UUID owner, ResourceKey<Level> dimension, TargetKind kind, int selected,
        @Nullable UUID drop, ItemStack reference, ItemStack snapshot) {

    static @Nullable TwohItemWriteTarget capture(ServerPlayer player, TargetKind kind, @Nullable Entity target) {
        var stack = switch (kind) {
            case HELD_MAIN -> player.getMainHandItem();
            case HELD_OFF -> player.getOffhandItem();
            case CROSSHAIR -> target instanceof ItemEntity item && item.isAlive() && item.level() == player.level()
                    ? item.getItem() : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
        if (stack.isEmpty()) {
            return null;
        }
        int selected = kind == TargetKind.HELD_MAIN ? player.getInventory().selected : -1;
        UUID drop = kind == TargetKind.CROSSHAIR ? target.getUUID() : null;
        return new TwohItemWriteTarget(player.getUUID(), player.level().dimension(), kind, selected,
                drop, stack, stack.copy());
    }

    ItemStack current(ServerPlayer player, @Nullable Entity target) {
        if (!owner.equals(player.getUUID()) || !dimension.equals(player.level().dimension())) {
            return ItemStack.EMPTY;
        }
        var current = switch (kind) {
            case HELD_MAIN -> player.getInventory().selected == selected ? player.getMainHandItem() : ItemStack.EMPTY;
            case HELD_OFF -> player.getOffhandItem();
            case CROSSHAIR -> target instanceof ItemEntity item && item.isAlive() && item.level() == player.level()
                    && item.getUUID().equals(drop) && player.serverLevel().getEntity(drop) == item
                    ? item.getItem() : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
        return current == reference && ItemStack.matches(snapshot, current) ? current : ItemStack.EMPTY;
    }

    boolean replace(ServerPlayer player, @Nullable Entity target, ItemStack replacement) {
        if (current(player, target).isEmpty() || replacement.isEmpty()) {
            return false;
        }
        switch (kind) {
            case HELD_MAIN -> player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            case HELD_OFF -> player.setItemInHand(InteractionHand.OFF_HAND, replacement);
            case CROSSHAIR -> ((ItemEntity) target).setItem(replacement);
            default -> throw new IllegalStateException("Unsupported item target " + kind);
        }
        return true;
    }
}
