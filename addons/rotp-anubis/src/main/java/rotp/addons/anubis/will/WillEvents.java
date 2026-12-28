package rotp.addons.anubis.will;

import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The sword takes notice of the blows its holder deals and takes, and holds back the Stand it works from everybody else. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class WillEvents {
    private WillEvents() {}

    /** Some moves of a Stand reach whoever stands around it without having aimed at them. Ahead of whatever remembers a fight. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void passOthers(LivingIncomingDamageEvent event) {
        LivingEntity struck = event.getEntity();
        StandEntity stand = struck.level().isClientSide() ? null : standBehind(event.getSource());
        if (stand == null || !WorkedStand.is(stand)) {
            return;
        }
        if (WorkedStand.passes(stand, struck)) {
            event.setCanceled(true);
        } else {
            WorkedStand.hasStruck(struck);
        }
    }

    @Nullable
    private static StandEntity standBehind(DamageSource source) {
        Entity direct = source.getDirectEntity();
        return (direct instanceof StandEntity ? direct : source.getEntity()) instanceof StandEntity stand ? stand : null;
    }

    @SubscribeEvent
    static void breakNothing(LivingDestroyBlockEvent event) {
        if (event.getEntity() instanceof StandEntity stand && WorkedStand.is(stand)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void burstNothing(ExplosionEvent.Start event) {
        if (event.getExplosion().getDirectSourceEntity() instanceof StandEntity stand && WorkedStand.is(stand)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeAnybodyMoves(EntityTickEvent.Pre event) {
        if (!event.getEntity().level().isClientSide()) {
            WorkedStand.disarmThrown();
        }
    }

    /** The steps of players come between the ticks. */
    @SubscribeEvent
    static void beforePlayersMove(ServerTickEvent.Post event) {
        WorkedStand.disarmThrown();
    }

    @SubscribeEvent
    static void onBlow(LivingDamageEvent.Post event) {
        boolean landed = event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0;
        LivingEntity struck = event.getEntity();
        LivingEntity by = landed && !struck.level().isClientSide() ? CreatureBonds.attackOrigin(event.getSource()) : null;
        if (by == null || by == struck) {
            return;
        }
        ofThePlayerBehind(struck, Mind::wasStruck);
        withTheBlade(by, event.getSource(), Mind::hasStruck);
    }

    /** Last, and only for a death that nothing has prevented. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        LivingEntity by = dead.level().isClientSide() ? null : CreatureBonds.attackOrigin(event.getSource());
        if (by != null && by != dead) {
            withTheBlade(by, event.getSource(), Mind::hasKilled);
        }
    }

    /** Only what the body does that has the blade: a punch of the holder's Stand beside it is not the sword's. */
    private static void withTheBlade(LivingEntity by, DamageSource source, BiConsumer<Mind, Wielder> notice) {
        if (BladeBonds.applying()) return;
        Wielder wielder = Wielders.of(by);
        if (wielder != null && source.getDirectEntity() == wielder.body()) {
            ofThePlayer(wielder, notice);
        }
    }

    private static void ofThePlayerBehind(LivingEntity body, BiConsumer<Mind, Wielder> notice) {
        ofThePlayer(Wielders.of(body), notice);
    }

    private static void ofThePlayer(@Nullable Wielder wielder, BiConsumer<Mind, Wielder> notice) {
        if (wielder != null && wielder.holder() instanceof ServerPlayer) {
            notice.accept(AnubisWill.mind(wielder.grip()), wielder);
        }
    }
}
