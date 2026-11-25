package rotp.core.impl.stands.goldexperience.orders;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** What Gold Experience's orders do outside their creature's tick: venom on its hits, a lent saddle on its death. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GoldExperienceOrderEvents {
    private GoldExperienceOrderEvents() {}

    @SubscribeEvent
    public static void onVenomousHit(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0.0F && event.getSource().getDirectEntity() instanceof Mob creature
                && !creature.level().isClientSide() && CreatureOrders.has(creature, GoldExperienceOrders.VENOM.getId())) {
            event.getEntity().addEffect(new MobEffectInstance(MobEffects.POISON, LifeformModifiers.Venom.POISON_TICKS, 0), creature);
        }
    }

    // the saddle a Ride order lent is not the horse's to drop
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRiddenDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof AbstractHorse horse && !horse.level().isClientSide()
                && CreatureOrders.has(horse, GoldExperienceOrders.RIDE.getId())) {
            CreatureOrders.end(horse, GoldExperienceOrders.RIDE.getId(), OrderEndReason.CANCELLED);
        }
    }
}
