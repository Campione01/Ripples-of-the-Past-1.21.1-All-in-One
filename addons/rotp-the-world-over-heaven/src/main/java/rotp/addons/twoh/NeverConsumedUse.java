package rotp.addons.twoh;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.ProtectedAmmo;

/** Eligibility and the vanilla use points for an already-written never-consumed grant. */
public final class NeverConsumedUse {
    /** A bucket leaves another item behind. The other four stay out: asked on 2026-12-12, the owner lifted other limits. */
    public static final TagKey<Item> FORBIDDEN = TagKey.create(Registries.ITEM,
            TheWorldOverHeavenAddon.id("overwrite/never_consumed_forbidden"));

    private NeverConsumedUse() {}

    public static void register(IEventBus bus) {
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
        return edibleOrDrinkable(stack) || ProtectedAmmo.qualifies(stack) || thrown(stack) || fuel(stack)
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

    /** What is gone from the hand that throws it. What a bow or a crossbow shoots, what is lit and what comes back worn is not. */
    static boolean thrown(ItemStack stack) {
        var item = stack.getItem();
        return !stack.isDamageableItem() && (item instanceof EnderpearlItem || item instanceof ProjectileItem
                && !(item instanceof ArrowItem || item instanceof FireworkRocketItem || item instanceof FireChargeItem));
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
        return thrown(stack) && canPreserve(stack);
    }

    public static boolean preservesFuel(Level level, ItemStack stack) {
        return !level.isClientSide() && canPreserve(stack)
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
    }

    public static ItemStack projectileStack(ItemStack stack) {
        if (!NeverConsumed.isPresent(stack)) {
            return stack;
        }
        ItemStack launched = stack.copy();
        NeverConsumed.strip(launched);
        return launched;
    }

    private static void stripNewVanillaProjectileGrant(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        // These native constructors store a copy, including dispenser shots and firework boosts.
        if (event.getEntity() instanceof AbstractArrow arrow && !(arrow instanceof ThrownTrident)) {
            stripOwnedProjectileStack(arrow.getPickupItemStackOrigin());
        } else if (event.getEntity() instanceof FireworkRocketEntity rocket) {
            stripOwnedProjectileStack(rocket.getItem());
        }
    }

    private static void stripOwnedProjectileStack(ItemStack stack) {
        if (NeverConsumed.isPresent(stack)) {
            NeverConsumed.strip(stack);
        }
    }
}
