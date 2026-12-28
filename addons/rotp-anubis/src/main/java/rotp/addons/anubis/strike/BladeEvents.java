package rotp.addons.anubis.strike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;

/** What shields and armour do against the blade, what its edge does in a Stand's own moves, and how its blows carry the fight on. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class BladeEvents {
    /** How much of an ordinary blow of the awake blade a shield still stops. */
    private static final float SHIELD_STOPS_SHARE = 0.5F;

    private BladeEvents() {}

    /** After the core has settled whom a blow hits, a user or their Stand. Our own strokes have it already. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void cutWithTheEdge(LivingIncomingDamageEvent event) {
        Wielder striker = AwakeBlows.lentStrikerOf(event.getSource());
        if (striker != null && event.getEntity().level() instanceof ServerLevel level) {
            event.setAmount(event.getAmount() * LentBlade.of(striker).edgeInABlow(level, event.getEntity(), event.getSource()));
        }
    }

    /** After the core has made the blow's own push of it. The core asks no Stand for its knockback. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void pushWithTheBlade(LivingKnockBackEvent event) {
        DamageSource blow = DamageSourceModified.currentKnockbackSource(event.getEntity());
        Wielder striker = blow == null ? null : AwakeBlows.lentStrikerOf(blow);
        if (striker != null && event.getEntity().level() instanceof ServerLevel level) {
            event.setStrength(event.getStrength() + LentBlade.of(striker).knockbackSteps(level, event.getEntity(), blow)
                    * BladeHit.PUSH_OF_A_KNOCKBACK_STEP * ((DamageSourceModified) blow).jojo_ripples$knockbackMultiplier());
        }
    }

    @SubscribeEvent
    static void thinArmour(LivingIncomingDamageEvent event) {
        if (event.getSource() instanceof BladeDamage blade) {
            event.addReductionModifier(DamageContainer.Reduction.ARMOR,
                    (container, reduction) -> reduction * (1 - blade.armourPassedShare()));
        }
    }

    @SubscribeEvent
    static void leaveArmourWhole(ArmorHurtEvent event) {
        if (BladeHit.leavesArmourWhole(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Late: a shield that another mod raises by itself is one as well. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void passShields(LivingShieldBlockEvent event) {
        if (!event.getBlocked()) {
            return;
        }
        if (event.getDamageSource() instanceof BladeDamage blade) {
            if (blade.passesMatter()) {
                event.setBlocked(false);
            } else {
                event.setBlockedDamage(event.getBlockedDamage() * SHIELD_STOPS_SHARE);
            }
        } else if (AwakeBlows.strikerOf(event.getDamageSource()) != null) {
            event.setBlockedDamage(event.getBlockedDamage() * SHIELD_STOPS_SHARE);
        }
    }

    @SubscribeEvent
    static void countBlow(LivingDamageEvent.Post event) {
        Wielder striker = event.getNewDamage() > 0 ? AwakeBlows.strikerOf(event.getSource()) : null;
        if (event.getSource().is(ModDamageTypes.HAMON)) {
            HamonBond.noteOil(event.getSource(), event.getEntity());
        }
        if (striker != null) {
            Vigor.landed(striker);
            if (!event.getEntity().level().isClientSide() && !event.getSource().is(ModDamageTypes.HAMON)
                    && (!striker.lent() || AwakeBlows.lentStrikerOf(event.getSource()) != null)) {
                BladeBonds.onBlow(striker, event.getEntity());
            }
        }
    }

    /** After the grips have lived through this tick. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void afterTheGrips(ServerTickEvent.Pre event) {
        Vigor.takeOffWhereItIsGone();
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        Vigor.forgetAll();
    }
}
