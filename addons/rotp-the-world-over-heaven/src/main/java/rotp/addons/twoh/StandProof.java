package rotp.addons.twoh;

import java.util.Set;

import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jetbrains.annotations.Nullable;

/** Item protection common to destructive TWOH actions. */
public final class StandProof {
    public static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private StandProof() {}

    public static boolean protects(ItemStack stack) {
        return protects(stack, null);
    }

    /** @param asked the boxes looked into already, since one that shows a store elsewhere can lie in itself; null before the first */
    private static boolean protects(ItemStack stack, @Nullable Set<ItemStack> asked) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(ITEMS)) {
            return true;
        }
        var held = StackContents.of(stack);
        held.addAll(stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).getItems());
        if (held.isEmpty()) {
            return false;
        }
        var boxes = asked == null ? ItemStackLinkedSet.createTypeAndComponentsSet() : asked;
        return boxes.add(stack) && held.stream().anyMatch(one -> protects(one, boxes));
    }

    public static boolean carriesProtected(Entity entity) {
        if (entity instanceof ItemEntity dropped) {
            return protects(dropped.getItem());
        }
        if (entity instanceof ItemFrame frame) {
            return protects(frame.getItem());
        }
        if (entity instanceof AbstractArrow arrow && protects(arrow.getPickupItemStackOrigin())
                || entity instanceof ItemSupplier supplier && protects(supplier.getItem())) {
            return true;
        }
        if (entity instanceof Container inventory && containsProtected(inventory)) {
            return true;
        }
        if (entity instanceof LivingEntity living && livingCarriesProtected(living)) {
            return true;
        }
        var handler = entity.getCapability(Capabilities.ItemHandler.ENTITY);
        if (handler != null) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (protects(handler.getStackInSlot(slot))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean livingCarriesProtected(LivingEntity entity) {
        if (containsProtected(entity.getHandSlots()) || containsProtected(entity.getArmorSlots())) {
            return true;
        }
        if (entity instanceof Player player && containsProtected(player.getInventory())) {
            return true;
        }
        if (entity instanceof InventoryCarrier carrier && containsProtected(carrier.getInventory())) {
            return true;
        }
        return entity instanceof AbstractHorse horse && containsProtected(horse.getInventory());
    }

    private static boolean containsProtected(Iterable<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            if (protects(stack)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProtected(Container inventory) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (protects(inventory.getItem(i))) {
                return true;
            }
        }
        return false;
    }
}
