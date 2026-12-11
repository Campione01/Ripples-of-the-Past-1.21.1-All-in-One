package rotp.addons.softandwet.shooting;

import static rotp.addons.softandwet.SoftAndWetTuning.WATER_SHIELD_BOTTLE_COOLDOWN;
import static rotp.addons.softandwet.SoftAndWetTuning.WATER_SHIELD_BUCKET_COOLDOWN;
import static rotp.addons.softandwet.SoftAndWetTuning.WATER_SHIELD_CAP;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.core.customobjects.entity_projectile.DamagingEntity;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID)
public final class WaterShield {
    private WaterShield() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (event.isCanceled() || projectile.isRemoved() || !(projectile.level() instanceof ServerLevel level)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity user) || !Shooting.hasWaterShield(user)
                || projectile instanceof DamagingEntity
                || !(projectile instanceof AbstractArrow || projectile instanceof ThrowableItemProjectile)) {
            return;
        }

        List<CombatBubbleEntity> held = Shooting.captures(level, user.getUUID());
        CombatBubbleEntity bubble = Shooting.newBubble(level, user, SoftAndWetAddon.ITEM_BUBBLE.get(),
                hit.getLocation());
        if (!bubble.capture(projectile) || !level.addFreshEntity(bubble)) {
            return;
        }
        for (int i = 0; i <= held.size() - WATER_SHIELD_CAP; i++) {
            if (!held.get(i).releaseInPlace()) {
                bubble.discard();
                return;
            }
        }
        projectile.discard();
        event.setCanceled(true);
    }

    static int cooldown(LivingEntity user) {
        WaterSource source = findWater(user);
        return source == null ? 0 : source.cooldown();
    }

    static int consumeWater(LivingEntity user) {
        WaterSource source = findWater(user);
        if (source == null) {
            return 0;
        }
        ItemStack empty = new ItemStack(source.emptyContainer);
        if (source.stack.getCount() == 1) {
            if (source.hand != null) {
                user.setItemInHand(source.hand, empty);
            } else {
                ((Player) user).getInventory().setItem(source.slot, empty);
            }
        } else {
            source.stack.shrink(1);
            if (!(user instanceof Player player) || !player.getInventory().add(empty)) {
                user.spawnAtLocation(empty);
            }
        }
        return source.cooldown();
    }

    @Nullable
    private static WaterSource findWater(LivingEntity user) {
        for (InteractionHand hand : InteractionHand.values()) {
            WaterSource source = waterSource(user.getItemInHand(hand), hand, -1);
            if (source != null) {
                return source;
            }
        }
        if (user instanceof Player player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
                WaterSource source = waterSource(inventory.getItem(slot), null, slot);
                if (source != null) {
                    return source;
                }
            }
        }
        return null;
    }

    @Nullable
    private static WaterSource waterSource(ItemStack stack, @Nullable InteractionHand hand, int slot) {
        Item emptyContainer = emptyContainer(stack);
        if (emptyContainer == null || stack.is(SoftAndWetAddon.STAND_PROOF)
                || emptyContainer.builtInRegistryHolder().is(SoftAndWetAddon.STAND_PROOF)) {
            return null;
        }
        return new WaterSource(hand, slot, stack, emptyContainer);
    }

    @Nullable
    private static Item emptyContainer(ItemStack stack) {
        if (stack.is(Items.WATER_BUCKET)) {
            return Items.BUCKET;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return stack.is(Items.POTION) && contents != null && contents.is(Potions.WATER) ? Items.GLASS_BOTTLE : null;
    }

    private record WaterSource(@Nullable InteractionHand hand, int slot, ItemStack stack, Item emptyContainer) {
        int cooldown() {
            return emptyContainer == Items.BUCKET ? WATER_SHIELD_BUCKET_COOLDOWN : WATER_SHIELD_BOTTLE_COOLDOWN;
        }
    }
}
