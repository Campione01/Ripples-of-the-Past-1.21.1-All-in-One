package rotp.addons.inasilentway;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.itemtracking.ItemTracking;

@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID)
public final class SoundEvents {
    private SoundEvents() {}

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity user) || user.level().isClientSide()
                || !user.hasData(SoundBank.TRAPS)) return;
        if (!InASilentWayAddon.isUser(user)) {
            SoundTraps.clear(user);
            user.removeData(SoundBank.TRAPS);
        } else {
            SoundTraps.expire(user);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide() && event.getEntity().hasData(SoundBank.TRAPS)) {
            SoundTraps.clear(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void mobTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() == null) return;
        SoundMark mark = SoundTraps.carrier(event.getEntity());
        if (mark != null && mark.user() == event.getNewAboutToBeSetTarget()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hit(LivingDamageEvent.Post event) {
        if (!event.getSource().isDirect() || event.getNewDamage() <= 0
                || !(event.getSource().getDirectEntity() instanceof LivingEntity attacker)
                || !(attacker.level() instanceof ServerLevel level)) return;
        SoundMark mark = SoundTraps.carrier(attacker);
        if (mark != null && mark.trigger(mark.user(), event.getEntity())) {
            var power = InASilentWayAddon.power(mark.user());
            if (power != null) power.addExp(0.1F);
        }
        var source = event.getSource();
        if (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || attacker instanceof StandEntity && source.is(ModDamageTypes.STAND_ATTACK)) {
            if (InASilentWayAddon.HAS_ANUBIS && AnubisBond.handlesBlow(attacker, source)) return;
            discharge(level, attacker.getMainHandItem(), event.getEntity());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent event) {
        if (!(event.getProjectile().level() instanceof ServerLevel level)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity target)) return;
        if (event.getProjectile() instanceof AbstractArrow arrow) {
            discharge(level, arrow.getPickupItemStackOrigin(), target, arrow);
        } else if (event.getProjectile() instanceof ThrowableItemProjectile thrown) {
            discharge(level, thrown.getItem(), target, thrown);
        } else if (level.hasData(SoundBank.ITEM_MARKS)) {
            // Some throws, including clackers, do not expose their item. Only local item marks can discharge.
            for (UUID id : level.getData(SoundBank.ITEM_MARKS).keySet()) {
                var tracker = ItemTracking.getItemTracker(id, level);
                if (tracker != null && tracker.getAtEntityId().orElse(-1) == event.getProjectile().getId()) {
                    discharge(level, tracker.getItem(), target, event.getProjectile());
                    break;
                }
            }
        }
    }

    @SubscribeEvent
    public static void pickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer().level() instanceof ServerLevel level) {
            discharge(level, event.getOriginalStack(), event.getPlayer());
        }
    }

    @SubscribeEvent
    public static void equip(LivingEquipmentChangeEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level) {
            discharge(level, event.getTo(), event.getEntity());
        }
    }

    static void discharge(ServerLevel level, ItemStack stack, LivingEntity target) {
        discharge(level, stack, target, null);
    }

    private static void discharge(ServerLevel level, ItemStack stack, LivingEntity target, Projectile shot) {
        if (stack == null || !ItemTracking.isProbablyTracked(stack)) return;
        SoundMark mark = SoundTraps.findItem(level, ItemTracking.getTrackerId(stack));
        if (mark == null || mark.user() == null) return;
        LivingEntity user = mark.user();
        if (mark.trigger(user, target, shot)) SoundTraps.remove(user, mark);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placementFace(UseItemOnBlockEvent event) {
        if (event.getFace() != null && event.getLevel() instanceof ServerLevel level
                && event.getItemStack().getItem() instanceof BlockItem) {
            SoundMark mark = SoundTraps.findItem(level, ItemTracking.getTrackerId(event.getItemStack()));
            if (mark != null) mark.face = event.getFace();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof LivingEntity builder)
                || !(builder.level() instanceof ServerLevel level)) return;
        // The main hand is tried first, so the first hand holding the placed block's item placed it. A wall torch or
        // a wall sign belongs to the same item as its standing block.
        Item placed = event.getPlacedBlock().getBlock().asItem();
        for (ItemStack stack : builder.getHandSlots()) {
            if (stack.getItem() instanceof BlockItem && stack.is(placed)) {
                SoundMark mark = SoundTraps.findItem(level, ItemTracking.getTrackerId(stack));
                if (mark != null) SoundTraps.transfer(mark, event.getPos());
                return;
            }
        }
    }

    @SubscribeEvent
    public static void travel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer user && user.hasData(SoundBank.TRAPS)) {
            SoundTraps.follow(user, event.getFrom());
        }
    }

    // A carrier that only unloaded, logged out or changed dimension keeps its mark until it returns or the mark expires.
    @SubscribeEvent
    public static void carrierGone(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity body && event.getLevel() instanceof ServerLevel
                && body.getRemovalReason() != null && body.getRemovalReason().shouldDestroy()) {
            SoundMark mark = SoundTraps.carrier(body);
            if (mark != null) SoundTraps.remove(mark.user(), mark);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void thunder(LivingIncomingDamageEvent event) {
        if (SoundKind.attributeThunder(event.getEntity(), event.getSource(), event.getAmount())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void nullify(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            SoundMark mark = SoundTraps.carrier(event.getTarget());
            if (mark != null && !event.isProtectedOwner(mark.owner)) SoundTraps.remove(mark.user(), mark);
            return;
        }
        for (SoundMark mark : event.getLevel().getEntitiesOfClass(SoundMark.class, event.getRegion())) {
            if (event.isInRange(mark) && !event.isProtectedOwner(mark.owner) && mark.user() != null) {
                SoundTraps.remove(mark.user(), mark);
            }
        }
    }
}
