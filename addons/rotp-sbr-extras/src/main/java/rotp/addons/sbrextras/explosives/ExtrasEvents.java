package rotp.addons.sbrextras.explosives;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.addons.sbrextras.explosives.ExtrasComponents.Detonative;
import rotp.core.util.functions.DamageUtil;

final class ExtrasEvents {
    private ExtrasEvents() {}

    static void onDeath(LivingDeathEvent event) {
        triggerWorn(event.getEntity());
    }

    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity living && living.getRemovalReason() == Entity.RemovalReason.KILLED) {
            triggerWorn(living);
        }
    }

    private static void triggerWorn(LivingEntity wearer) {
        if (wearer.level().isClientSide() || wearer.isInWater()) return;
        ItemStack belt = wearer.getItemBySlot(EquipmentSlot.CHEST);
        Detonative charge = belt.get(ExtrasComponents.ITEM_DETONATIVE.get());
        if (belt.is(ExtrasItems.KAMIKAZE_BELT.get()) && charge != null) {
            consumeCharge(wearer, belt, charge, wearer);
        }
    }

    static void consumeCharge(Entity target, ItemStack stack, Detonative charge, Entity initiator) {
        float scale = target instanceof Player player && !visible(player, stack) ? 0.5F : 1.0F;
        // Resolve the inventory change before a nested death event can trigger the same belt.
        stack.shrink(1);
        if (target instanceof ItemEntity drop) drop.setItem(stack.copy());
        var source = new DamageSource(DamageUtil.type(target.level(), DamageTypes.EXPLOSION), target, initiator);
        target.level().explode(target, source, new BeltDamage(scale), target.position(),
                charge.explosionPower() * scale, false, interaction(target));
    }

    private static boolean visible(Player player, ItemStack stack) {
        for (ItemStack equipped : player.getAllSlots()) {
            if (equipped == stack) return true;
        }
        return false;
    }

    static Level.ExplosionInteraction interaction(Entity source) {
        return source instanceof Mob ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.TNT;
    }

    // Vanilla excludes the direct source. Put a living carrier in the normal damage pass,
    // so cancelling the explosion also cancels carrier damage.
    static void includeWearer(ExplosionEvent.Detonate event) {
        Explosion explosion = event.getExplosion();
        if (explosion.damageCalculator instanceof BeltDamage
                && explosion.getDirectSourceEntity() instanceof LivingEntity wearer && wearer.isAlive()) {
            event.getAffectedEntities().add(wearer);
        }
    }

    private static final class BeltDamage extends ExplosionDamageCalculator {
        private final float scale;

        BeltDamage(float scale) {
            this.scale = scale;
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return 0.85F;
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity target) {
            float area = explosion.radius() * explosion.radius();
            double distance = Math.sqrt(target.distanceToSqr(explosion.center()));
            double exposure = scale * (1 - distance / area) * Explosion.getSeenPercent(explosion.center(), target);
            float damage = (float) ((exposure * exposure + exposure) * 3.5 * area + 1);
            return target instanceof Player && target == explosion.getDirectSourceEntity()
                    ? damage / (2 * scale * scale) : damage;
        }
    }
}
