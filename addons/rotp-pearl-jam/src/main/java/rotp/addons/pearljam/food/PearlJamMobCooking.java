package rotp.addons.pearljam.food;

import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import rotp.addons.pearljam.PearlJamAddon;
import rotp.core.init.ModParticles;

public final class PearlJamMobCooking {
    private static final Set<Item> UNSAFE_FOODS = Set.of(
            Items.ROTTEN_FLESH, Items.PUFFERFISH, Items.SPIDER_EYE,
            Items.CHICKEN, Items.POISONOUS_POTATO, Items.SUSPICIOUS_STEW,
            Items.CHORUS_FRUIT, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);

    private PearlJamMobCooking() {}

    public static boolean hasDish(ServerPlayer owner) {
        return owner.getInventory().contains(PearlJamFoodService::isPrepared);
    }

    public static int ingredientSlot(IItemHandler inventory) {
        int bestSlot = -1;
        int bestTier = -1;
        int bestCount = Integer.MAX_VALUE;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            FoodProperties food = suitableFood(stack, null);
            if (food == null) {
                continue;
            }

            int tier = ingredientTier(stack, food);
            int count = stack.getCount();
            if (tier < bestTier || tier == bestTier && count >= bestCount
                    || inventory.extractItem(slot, 1, true).isEmpty()) {
                continue;
            }
            bestSlot = slot;
            bestTier = tier;
            bestCount = count;
        }
        return bestSlot;
    }

    public static boolean serve(Mob chef, IItemHandler inventory, int slot, ServerPlayer owner) {
        if (chef.level() != owner.level() || slot < 0 || slot >= inventory.getSlots()) {
            return false;
        }

        if (suitableFood(inventory.getStackInSlot(slot), owner) == null) {
            return false;
        }
        ItemStack ingredient = inventory.extractItem(slot, 1, false);
        FoodProperties food = suitableFood(ingredient, owner);
        if (food == null) {
            returnIngredient(chef, inventory, slot, ingredient);
            return false;
        }
        ItemStack dish = ingredient.copy();
        PearlJamFoodService.prepareMobDish(chef, owner, dish, food);

        ServerLevel level = owner.serverLevel();
        Inventory destination = owner.getInventory();
        // Vanilla scans the hotbar first, then the rest of the main inventory.
        int freeSlot = destination.getFreeSlot();
        if (freeSlot < 0) {
            ItemEntity drop = new ItemEntity(level, owner.getX(), owner.getY(), owner.getZ(), dish);
            drop.setNoPickUpDelay();
            if (!level.addFreshEntity(drop)) {
                returnIngredient(chef, inventory, slot, ingredient);
                return false;
            }
        } else {
            destination.setItem(freeSlot, dish);
            destination.setChanged();
        }
        level.sendParticles(ModParticles.HAMON_AURA_RED.get(),
                chef.getX(), chef.getY() + chef.getBbHeight() * 0.6D, chef.getZ(),
                12, 0.35D, 0.45D, 0.35D, 0.04D);
        level.playSound(null, chef.getX(), chef.getY(), chef.getZ(),
                PearlJamAddon.INJECT_SOUND.get(), chef.getSoundSource(), 1.0F, 1.0F);
        owner.displayClientMessage(Component.translatable(
                "rotp_pj.message.mob_served_dish", chef.getDisplayName()), true);
        return true;
    }

    private static void returnIngredient(Mob chef, IItemHandler inventory, int slot, ItemStack ingredient) {
        if (ingredient.isEmpty()) {
            return;
        }
        ItemStack remainder = inventory.insertItem(slot, ingredient, false);
        remainder = ItemHandlerHelper.insertItemStacked(inventory, remainder, false);
        if (tryDropAtFeet(chef, remainder)) {
            return;
        }

        // A spawn listener can refill the backpack during delivery or change it again during the raw drop.
        remainder = inventory.insertItem(slot, remainder, false);
        // An IItemHandler without slot replacement cannot restore the ingredient if both drops and insertion fail.
        if (!remainder.isEmpty() && inventory instanceof IItemHandlerModifiable modifiable) {
            ItemStack displaced = inventory.getStackInSlot(slot).copy();
            modifiable.setStackInSlot(slot, remainder);
            ItemStack displacedRemainder = ItemHandlerHelper.insertItemStacked(inventory, displaced, false);
            tryDropAtFeet(chef, displacedRemainder);
        }
    }

    private static boolean tryDropAtFeet(Mob chef, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        ItemEntity drop = new ItemEntity(chef.level(), chef.getX(), chef.getY(), chef.getZ(), stack.copy());
        drop.setDefaultPickUpDelay();
        return chef.level().addFreshEntity(drop);
    }

    @Nullable
    private static FoodProperties suitableFood(ItemStack stack, @Nullable ServerPlayer consumer) {
        if (stack.isEmpty() || PearlJamFoodService.isPrepared(stack) || UNSAFE_FOODS.contains(stack.getItem())) {
            return null;
        }
        FoodProperties food = stack.getFoodProperties(consumer);
        if (food == null || food.effects().stream().anyMatch(
                effect -> effect.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL)) {
            return null;
        }
        return food;
    }

    private static int ingredientTier(ItemStack stack, FoodProperties food) {
        if (stack.is(Tags.Items.FOODS_COOKED_MEAT) || stack.is(Tags.Items.FOODS_COOKED_FISH)
                || stack.is(Tags.Items.FOODS_SOUP)) {
            // Steak and comparable meals restore enough nutrition and saturation to rank higher.
            return food.nutrition() >= 6 && food.saturation() >= 9.0F ? 2 : 1;
        }
        if (stack.is(Tags.Items.FOODS_BREAD) || stack.is(Tags.Items.FOODS_PIE)
                || stack.is(Tags.Items.FOODS_COOKIE) || stack.is(Items.BAKED_POTATO) || stack.is(Items.DRIED_KELP)) {
            return 1;
        }
        return 0;
    }
}
