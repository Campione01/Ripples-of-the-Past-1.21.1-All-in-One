package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDrownEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class Stasis {
    private static final ResourceKey<MobEffect> ROTATION = ResourceKey.create(Registries.MOB_EFFECT,
            ResourceLocation.fromNamespaceAndPath("rotp_t", "infinite_spin"));

    @SubscribeEvent
    public static void tick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity user)) {
            return;
        }
        if (!user.level().isClientSide()) {
            GroundLayers.tick(user);
        }
        DefenseState state = DefenseState.find(user);
        if (state == null) {
            return;
        }
        if (!state.worn && state.activeMode(user).isEmpty() && releaseTicks(user) == 0) {
            user.removeData(STATE);
            return;
        }
        if (user.level() instanceof ServerLevel level && state.worn) {
            StandPower power = StandPower.get(user);
            if (!user.isAlive() || power == null || power.getPowerType() != STAND.get() || !power.isSummoned()) {
                DefenseState.release(user);
                return;
            }
            if (state.hold != null) {
                if (!AbilityInput.isHeldByKey(user, state.hold)
                        || !power.getAbility(ANCHOR).checkConditions(power).isPositive()) {
                    state.hold = null;
                } else if (level.getGameTime() >= state.anchorDue) {
                    state.hold = null;
                    state.anchored = true;
                    PowerEffectImmunity.protect(AnchorLock.ID, user);
                    state.send(user);
                    EnergyRedirection.anchorSettle(level, user);
                }
            }
        }
        if (user.level() instanceof ServerLevel level && worn(user)) {
            EnergyRedirection.ripple(level, user, impactTicks(user));
        }
        if (user instanceof Mob mob && movementLocked(user)) {
            mob.getNavigation().stop();
        }
        if (defending(user)) {
            user.clearFire();
            user.setTicksFrozen(0);
            user.resetFallDistance();
        }
        if (fixedByWrite(user)) {
            user.setDeltaMovement(Vec3.ZERO);
        } else if (worn(user) && movementLocked(user)) {
            Vec3 velocity = user.getDeltaMovement();
            // Bracing stops input, not a current or a cable. Only the latched anchor resists a pull.
            double vertical = velocity.y;
            if (state.anchored) {
                vertical = Math.min(0, vertical);
            }
            if (vertical <= 0 && !supported(user)) {
                vertical = Math.min(-0.12, velocity.y);
            }
            user.setDeltaMovement(velocity.x, vertical, velocity.z);
        }
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent event) {
        if (defending(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void breathe(LivingBreatheEvent event) {
        if (defending(event.getEntity())) {
            event.setCanBreathe(true);
            event.setRefillAirAmount(0);
            event.setConsumeAirAmount(0);
        }
    }

    @SubscribeEvent
    public static void drown(LivingDrownEvent event) {
        if (defending(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void effect(MobEffectEvent.Applicable event) {
        var effect = event.getEffectInstance().getEffect();
        if (defending(event.getEntity()) && effect.value().getCategory() == MobEffectCategory.HARMFUL
                && !effect.is(ROTATION)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent event) {
        if (locked(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static <E extends PlayerInteractEvent & ICancellableEvent> void interact(E event) {
        if (locked(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        interact(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        interact(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        interact(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        interact(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        interact(event);
    }
}
