package rotp.addons.twoh;

import java.util.function.IntSupplier;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.ProtectedAmmo;

/** Eligibility and the vanilla use points for an already-written never-consumed grant. */
public final class NeverConsumedUse {
    public static final TagKey<Item> THROWABLES = TagKey.create(Registries.ITEM,
            TheWorldOverHeavenAddon.id("overwrite/throwables"));
    public static final TagKey<Item> FORBIDDEN = TagKey.create(Registries.ITEM,
            TheWorldOverHeavenAddon.id("overwrite/never_consumed_forbidden"));
    public static final int MIN_COOLDOWN_TICKS = 20;
    private static IntSupplier instantCooldownSeconds = () -> 30;

    private NeverConsumedUse() {}

    /** Successful native food effects from the current completion, observed by the food mixin. */
    public interface FoodEffects {
        int twoh$foodCooldownTicks();
    }

    public static void register(IEventBus bus, IntSupplier cooldownSeconds) {
        instantCooldownSeconds = cooldownSeconds;
        bus.addListener(EventPriority.LOWEST, NeverConsumedUse::finish);
        bus.addListener(EventPriority.HIGHEST, NeverConsumedUse::stripNewVanillaProjectileGrant);
    }

    /** The caller handles operation enablement, removal, identity and pricing. */
    public static Code eligibility(ItemStack stack) {
        if (stack.isEmpty()) {
            return Code.WRONG_TARGET;
        }
        if (forbidden(stack)) {
            return Code.SPECIAL;
        }
        if (stack.getCount() != 1) {
            return Code.WRONG_TARGET;
        }
        return edibleOrDrinkable(stack) || ProtectedAmmo.qualifies(stack) || stack.is(THROWABLES) || fuel(stack)
                ? Code.OK : Code.WRONG_TARGET;
    }

    private static boolean forbidden(ItemStack stack) {
        return StandProof.protects(stack) || stack.is(ItemCreation.NOT_CREATABLE) || stack.is(FORBIDDEN)
                || stack.getItem() instanceof BucketItem || stack.getItem() instanceof SolidBucketItem;
    }

    static boolean edibleOrDrinkable(ItemStack stack) {
        return stack.has(DataComponents.FOOD)
                || stack.getItem() instanceof PotionItem && !(stack.getItem() instanceof ThrowablePotionItem);
    }

    static boolean fuel(ItemStack stack) {
        return stack.getBurnTime(RecipeType.SMELTING) > 0 || stack.getBurnTime(RecipeType.BLASTING) > 0
                || stack.getBurnTime(RecipeType.SMOKING) > 0;
    }

    public static boolean canPreserve(ItemStack stack) {
        return stack.getCount() == 1 && NeverConsumed.isPresent(stack)
                && (TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing()) && !forbidden(stack);
    }

    public static boolean protectsThrow(ItemStack stack) {
        return stack.is(THROWABLES) && canPreserve(stack);
    }

    public static boolean preservesFuel(Level level, AbstractFurnaceBlockEntity furnace, ItemStack stack) {
        var type = furnace.getType();
        return !level.isClientSide() && (type == BlockEntityType.FURNACE || type == BlockEntityType.BLAST_FURNACE
                || type == BlockEntityType.SMOKER) && canPreserve(stack)
                && stack.get(NeverConsumed.TYPE.get()).rollPreserve(level.getRandom());
    }

    private static void finish(LivingEntityUseItemEvent.Finish event) {
        ItemStack original = event.getItem();
        LivingEntity consumer = event.getEntity();
        if (consumer.level().isClientSide() || !canPreserve(original) || !edibleOrDrinkable(original)
                || ItemStack.matches(original, event.getResultStack())
                || !original.get(NeverConsumed.TYPE.get()).rollPreserve(consumer.getRandom())) {
            return;
        }
        event.setResultStack(original);
        if (consumer instanceof ServerPlayer player) {
            int ticks = original.getItem() instanceof PotionItem ? potionCooldown(original)
                    : consumer instanceof FoodEffects food ? food.twoh$foodCooldownTicks() : MIN_COOLDOWN_TICKS;
            applyCooldown(player, original.getItem(), ticks);
        }
    }

    public static int potionCooldown(ItemStack stack) {
        int ticks = MIN_COOLDOWN_TICKS;
        for (MobEffectInstance effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                .getAllEffects()) {
            ticks = Math.max(ticks, effectCooldown(effect));
        }
        for (MobEffectInstance effect : ItemMealUse.drinkGrantEffects(stack)) {
            ticks = Math.max(ticks, effectCooldown(effect));
        }
        return ticks;
    }

    public static int effectCooldown(MobEffectInstance effect) {
        if (effect.getEffect().value().isInstantenous()) {
            return Math.max(MIN_COOLDOWN_TICKS, (int) Math.min(Integer.MAX_VALUE,
                    20L * instantCooldownSeconds.getAsInt()));
        }
        return Math.max(MIN_COOLDOWN_TICKS, effect.getDuration());
    }

    public static void applyCooldown(ServerPlayer player, Item item, int ticks) {
        var cooldown = player.getCooldowns();
        // An existing cooldown that still has time left just before our deadline is at least as long.
        if (cooldown.getCooldownPercent(item, ticks - 1.0F) == 0.0F) {
            cooldown.addCooldown(item, ticks);
        }
    }

    public static ItemStack projectileStack(ItemStack stack) {
        if (!NeverConsumed.isPresent(stack)) {
            return stack;
        }
        ItemStack launched = stack.copy();
        launched.remove(NeverConsumed.TYPE.get());
        return launched;
    }

    private static void stripNewVanillaProjectileGrant(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        // These native constructors store a copy, including dispenser shots and firework boosts.
        if (event.getEntity() instanceof AbstractArrow arrow
                && (arrow.getType() == EntityType.ARROW || arrow.getType() == EntityType.SPECTRAL_ARROW)) {
            stripOwnedProjectileStack(arrow.getPickupItemStackOrigin());
        } else if (event.getEntity() instanceof FireworkRocketEntity rocket
                && rocket.getType() == EntityType.FIREWORK_ROCKET) {
            stripOwnedProjectileStack(rocket.getItem());
        }
    }

    private static void stripOwnedProjectileStack(ItemStack stack) {
        if (NeverConsumed.isPresent(stack)) {
            stack.remove(NeverConsumed.TYPE.get());
        }
    }
}
