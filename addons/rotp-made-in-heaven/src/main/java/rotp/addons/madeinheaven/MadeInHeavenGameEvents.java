package rotp.addons.madeinheaven;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.entity.HostIdChangedEvent;
import rotp.addons.madeinheaven.flight.FlightChunkSkip;

import rotp.addons.madeinheaven.state.TimeAccelerationService;
import rotp.addons.madeinheaven.state.TimeLagService;
import rotp.addons.madeinheaven.state.UniverseResetService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class MadeInHeavenGameEvents {
    private MadeInHeavenGameEvents() {}

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                MadeInHeavenAddon
                        .MADE_IN_HEAVEN_ENTITY.get(),
                StandEntity.createAttributes().build());
    }

    // The climb first: its end may start the cinematic in the same tick. A frozen server (/tick freeze) holds the climb,
    // the catch-up and the crossing as it holds the world; /tick step runs them one stepped tick at a time.
    @SubscribeEvent
    public static void onServerTick(
            ServerTickEvent.Post event) {
        if (!event.getServer().tickRateManager().runsNormally()) {
            return;
        }
        TimeAccelerationService.tick(event.getServer());
        UniverseResetService.tick(event.getServer());
        FlightChunkSkip.INSTANCE.tickEnd(event.getServer());
    }

    // Rule G3: a rewind between two ticks does not set the day time back.
    @SubscribeEvent
    public static void onServerTickStart(
            ServerTickEvent.Pre event) {
        FlightChunkSkip.INSTANCE.tickStart(event.getServer());
        TimeAccelerationService.reassertDayTime(event.getServer());
    }

    @SubscribeEvent
    public static void onHostIdChanged(HostIdChangedEvent event) {
        UniverseResetService.onHostIdChanged(event.getHost(), event.getFormerId());
    }

    @SubscribeEvent
    public static void onPlayerLogin(
            PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity()
                instanceof ServerPlayer player) {
            TimeLagService.onPlayerLogin(player);
            TimeAccelerationService.syncTo(player);
            UniverseResetService.onPlayerLogin(player);
        }
    }

    // The universe first: the user's death before T0 is the second reset,
    // and a death during the climb or the cinematic makes one of its dead.
    @SubscribeEvent
    public static void onLivingDeath(
            LivingDeathEvent event) {
        if (event.getEntity()
                instanceof ServerPlayer player) {
            FlightChunkSkip.INSTANCE.leaveBody(player);
            UniverseResetService.onPlayerDeath(player);
            TimeAccelerationService.clearIfOwner(
                    player,
                    TimeAccelerationService
                            .ClearReason.OWNER_DEATH);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(
            PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity()
                instanceof ServerPlayer player) {
            FlightChunkSkip.INSTANCE.logout(player);
            TimeAccelerationService.clearIfOwner(
                    player,
                    TimeAccelerationService
                            .ClearReason.OWNER_LOGOUT);
            TimeLagService.onPlayerLogout(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(
            PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity()
                instanceof ServerPlayer player) {
            FlightChunkSkip.INSTANCE.leaveBody(player);
            TimeAccelerationService.clearIfOwner(
                    player,
                    TimeAccelerationService
                            .ClearReason.DIMENSION_CHANGE);
            // The client starts the new level with an empty snapshot.
            TimeAccelerationService.syncTo(player);
            UniverseResetService.syncTo(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(
            PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity()
                instanceof ServerPlayer player) {
            TimeAccelerationService.syncTo(player);
            UniverseResetService.onPlayerRespawn(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer oldPlayer && event.getEntity() instanceof ServerPlayer player) {
            FlightChunkSkip.INSTANCE.copyPreference(oldPlayer, player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getDimension() != player.level().dimension()) {
            FlightChunkSkip.INSTANCE.leaveBody(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMount(EntityMountEvent event) {
        if (event.isMounting()) {
            if (event.getEntityMounting() instanceof ServerPlayer player) {
                FlightChunkSkip.INSTANCE.leaveBody(player);
            }
            if (event.getEntityBeingMounted() instanceof ServerPlayer player) {
                FlightChunkSkip.INSTANCE.leaveBody(player);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFlightDamage(LivingIncomingDamageEvent event) {
        if (PlayerFlightTransit.holdsBody(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // After the core's time stop, which cancels a frozen being's tick.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onEntityTickPre(
            EntityTickEvent.Pre event) {
        TimeLagService.onEntityTickPre(event);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onEntityTickPost(
            EntityTickEvent.Post event) {
        TimeLagService.onEntityTickPost(event);
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(
            EntityLeaveLevelEvent event) {
        TimeLagService.onEntityLeaveLevel(event.getEntity());
    }

    @SubscribeEvent
    public static void onUseItemTick(
            LivingEntityUseItemEvent.Tick event) {
        TimeLagService.onUseItemTick(event);
    }

    // Before the core stacks a stopped target's knockback.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onKnockBack(
            LivingKnockBackEvent event) {
        if (PlayerFlightTransit.holdsBody(event.getEntity())) {
            event.setCanceled(true);
        } else {
            TimeLagService.onKnockBack(event);
        }
    }

    @SubscribeEvent
    public static void onExplosionKnockback(
            ExplosionKnockbackEvent event) {
        if (PlayerFlightTransit.holdsBody(event.getAffectedEntity())) {
            event.setKnockbackVelocity(Vec3.ZERO);
        } else {
            TimeLagService.onExplosionKnockback(event);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(
            ServerStoppingEvent event) {
        FlightChunkSkip.INSTANCE.stop(event.getServer());
        TimeAccelerationService.clear(
                event.getServer().overworld(),
                TimeAccelerationService
                        .ClearReason.SERVER_STOP);
    }
}
