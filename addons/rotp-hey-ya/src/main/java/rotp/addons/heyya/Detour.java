package rotp.addons.heyya;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.joml.Vector3f;

/** Full-Speed Detour follows the rider for the duration of the advice. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public final class Detour {
    private static final AttributeModifier SPEED = new AttributeModifier(
            HeyYaMod.id("detour_speed"), 0.35D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(0.99F, 0.82F, 0.25F), 0.8F);

    private Detour() {}

    public static boolean canUse(LivingEntity user) {
        return user.isPassenger() ? user.getVehicle() instanceof LivingEntity mount && mount.isAlive() : user.isSprinting();
    }

    private static boolean active(LivingEntity user) {
        return user.isAlive() && DetourWrite.effective(user);
    }

    /** Local movement prediction uses the same rider snapshot and deadline as the server. */
    public static boolean assisted(Entity entity) {
        return entity instanceof LivingEntity living && assisted(living, null);
    }

    private static boolean assisted(LivingEntity mover, LivingEntity leaving) {
        if (mover != leaving && !mover.isPassenger() && mover.isSprinting() && active(mover)) return true;
        for (Entity passenger : mover.getPassengers()) {
            if (passenger != leaving && passenger instanceof LivingEntity rider && active(rider)) return true;
        }
        return false;
    }

    public static void tick(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level)) return;
        refresh(user);
        LivingEntity mover = user.getVehicle() instanceof LivingEntity mount ? mount : user;
        // For client-controlled horses, getDeltaMovement can be zero even at a gallop.
        if (level.getGameTime() % 3 == 0 && canUse(user) && active(user) && mover.onGround()
                && mover.getKnownMovement().horizontalDistanceSqr() > 0.001D) {
            double spread = mover.getBbWidth() * 0.3D;
            level.sendParticles(GOLD, mover.getX(), mover.getY() + 0.08D, mover.getZ(),
                    2, spread, 0.04D, spread, 0.01D);
        }
    }

    /** Whether the mover still has the speed although nobody assists it any more. */
    static boolean leftOver(LivingEntity mover) {
        AttributeInstance speed = mover.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(SPEED.id()) && !assisted(mover, null);
    }

    static void refresh(LivingEntity user) {
        refreshSpeed(user, null);
        if (user.getVehicle() instanceof LivingEntity mount) {
            refreshSpeed(mount, null);
        }
    }

    public static void clear(LivingEntity user) {
        if (user.level().isClientSide() || DetourWrite.granted(user)) return;
        refreshSpeed(user, user);
        if (user.getVehicle() instanceof LivingEntity mount) refreshSpeed(mount, user);
    }

    private static void refreshSpeed(LivingEntity mover, LivingEntity leaving) {
        AttributeInstance speed = mover.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        if (assisted(mover, leaving)) speed.addOrUpdateTransientModifier(SPEED);
        else speed.removeModifier(SPEED.id());
    }

    // The event precedes passenger removal. Another rider may still be cheering the same mount.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDismount(EntityMountEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntityMounting() instanceof LivingEntity rider)) return;
        DetourWrite.rideChanged(rider, event.isDismounting());
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof LivingEntity mount) {
            refreshSpeed(mount, rider);
        }
    }

    // Horses hurt themselves and each passenger directly, bypassing LivingFallEvent.
    // Cancel before the user's one-shot Lucky Break can be spent on the same landing.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFall(LivingIncomingDamageEvent event) {
        if (!event.getSource().is(DamageTypeTags.IS_FALL)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        LivingEntity target = event.getEntity();
        if (assisted(target) || target.getVehicle() instanceof LivingEntity && active(target)) {
            event.setCanceled(true);
        }
    }
}
