package rotp.addons.twoh.overwrite;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import rotp.addons.twoh.NeverConsumedUse;

public final class ProtectedAmmo {
    private static final int AMMO_COOLDOWN_TICKS = 20;

    private ProtectedAmmo() {}

    public static boolean qualifies(ItemStack ammo) {
        return ammo.is(ItemTags.ARROWS) || ammo.is(Items.FIREWORK_ROCKET);
    }

    public static boolean protects(ItemStack weapon, ItemStack ammo, LivingEntity shooter) {
        return !shooter.level().isClientSide() && !ammo.isEmpty()
                && qualifies(ammo)
                && (!ammo.is(Items.FIREWORK_ROCKET) || weapon.getItem() instanceof CrossbowItem)
                && NeverConsumedUse.canPreserve(ammo);
    }

    public static boolean onCooldown(LivingEntity shooter, ItemStack ammo) {
        return shooter instanceof ServerPlayer player && player.getCooldowns().isOnCooldown(ammo.getItem());
    }

    public static boolean preserves(LivingEntity shooter, ItemStack ammo, boolean virtual) {
        return virtual || ammo.get(NeverConsumed.TYPE.get()).rollPreserve(shooter.getRandom());
    }

    public static ItemStack take(LivingEntity shooter, ItemStack ammo, boolean virtual) {
        ItemStack projectile = ammo.copyWithCount(1);
        projectile.remove(NeverConsumed.TYPE.get());
        // The arrow constructor consumes this marker and sets CREATIVE_ONLY.
        projectile.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
        if (!virtual && shooter instanceof ServerPlayer player) {
            NeverConsumedUse.applyCooldown(player, ammo.getItem(), AMMO_COOLDOWN_TICKS);
        }
        return projectile;
    }
}
