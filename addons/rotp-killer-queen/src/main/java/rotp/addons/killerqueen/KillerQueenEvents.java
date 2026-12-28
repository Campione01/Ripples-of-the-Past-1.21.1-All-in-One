package rotp.addons.killerqueen;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.btd.BitesTheDustAwakening;
import rotp.addons.killerqueen.btd.BitesTheDustService;
import rotp.addons.killerqueen.state.KillerQueenStateService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.addons.killerqueen.btd.BitesTheDustDisablerAnswers;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID)
public final class KillerQueenEvents {
    private KillerQueenEvents() {}

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                KillerQueenAddon.KILLER_QUEEN_ENTITY.get(),
                rotp.core.powersystem.standpower.entity
                        .StandEntity.createAttributes().build());
        event.put(
                KillerQueenAddon.SHEER_HEART_ENTITY.get(),
                rotp.addons.killerqueen.entity
                        .SheerHeartAttackEntity.createAttributes()
                        .build());
        event.put(
                KillerQueenAddon.GUARD_ENTITY.get(),
                rotp.addons.killerqueen.entity.KillerQueenGuardEntity
                        .createAttributes()
                        .build());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player
                && player.hasData(
                        KillerQueenAddon.KILLER_QUEEN_STATE)) {
            BitesTheDustAwakening.enforceStandArrowGate(player);
            KillerQueenStateService.validateOwner(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        BitesTheDustService.tick(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onIncomingDamage(
            LivingIncomingDamageEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            BitesTheDustAwakening.unlockFromStandArrowHit(
                    player, event.getSource().getDirectEntity());
        }
        BitesTheDustService.handleIncomingDamage(event);
    }

    // owner G11: before the shot lands, Killer Queen may catch it and throw it back
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!event.isCanceled()) {
            BitesTheDustService.onProjectileImpact(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onStandArrowUse(
            PlayerInteractEvent.RightClickItem event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            BitesTheDustAwakening.unlockFromStandArrowUse(
                    player, event.getItemStack());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()
                || entity.getServer() == null) {
            return;
        }
        BitesTheDustService.entityDied(entity);
        if (entity instanceof Player player) {
            KillerQueenStateService.clearAll(player);
        }
    }

    // pass 4d: a player killed inside a Bites the Dust loop comes back with it; what his death dropped goes then
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) {
            BitesTheDustService.playerDropped(player, event.getDrops());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity entity) {
            BitesTheDustService.creatureJoined(level, entity, event.loadedFromDisk());
            BitesTheDustService.hostJoined(level, entity);
        }
    }

    // A dead player respawns under the same UUID, and the donor bomb is a bare UUID that only detonation, the quit
    // action or a new plant changes; 1.16 PunchBomb.entityInRange still found a killed mob's body, so a dead mob
    // frees its owner only once the body leaves the level.
    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()
                && event.getEntity() instanceof LivingEntity entity
                && !(entity instanceof Player)
                && entity.isDeadOrDying()) {
            KillerQueenStateService.clearPrimaryBombReferences(
                    entity.getServer(), entity.getUUID());
        }
        if (!event.getLevel().isClientSide()) {
            BitesTheDustService.hostRemoved(event.getEntity());
        }
    }

    // DESIGN 3.7: one the blast kills is held, not killed, until the rewind takes him back; held before the death, after
    // every other handler had the hit, so no death effect runs for it (HELD-DEATH-RUNS-DEATH-EFFECTS)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlastDamage(LivingDamageEvent.Pre event) {
        if (!event.getEntity().level().isClientSide()) {
            BitesTheDustService.onDamagePre(event);
        }
    }

    // the hold behind it, at the death event; logged when it is used
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlastDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            BitesTheDustService.onLivingDeath(event);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            BitesTheDustService.hostTargeted(event.getEntity(), event.getNewAboutToBeSetTarget());
        }
    }

    @SubscribeEvent
    public static void onRewindApplied(RewindAppliedEvent event) {
        BitesTheDustService.onRewindApplied(event);
    }

    @SubscribeEvent
    public static void onNullificationTime(StandNullificationEvent.Time event) {
        BitesTheDustService.onNullificationTime(event);
    }

    @SubscribeEvent
    public static void onNullificationOthers(StandNullificationEvent.Others event) {
        BitesTheDustDisablerAnswers.answer(event);
    }

    // owner G3: King Crimson's erasers stay out of a Bites the Dust rewind and its fate
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTimeEraseRunning(rotp.core.api.time.event.TimeEraseRunningEvent event) {
        BitesTheDustService.onTimeEraseRunning(event);
    }

    // DESIGN 3.12 T9: during a Bites the Dust hold and the second after its landing the server takes no interaction
    private static void holdStill(net.neoforged.bus.api.ICancellableEvent event, @Nullable Entity actor) {
        if (actor instanceof ServerPlayer player && BitesTheDustService.isHeldStill(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldRightClickItem(PlayerInteractEvent.RightClickItem event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldEntityInteract(PlayerInteractEvent.EntityInteract event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldAttack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        holdStill(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        holdStill(event, event.getPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHeldPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        holdStill(event, event.getEntity());
    }

    // DESIGN 3.14: the PvP form is gone; its saved instances are dropped once
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        java.nio.file.Path saved = event.getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data").resolve("rotp_zkq_bite_the_dust.dat");
        try {
            if (java.nio.file.Files.deleteIfExists(saved)) {
                org.slf4j.LoggerFactory.getLogger(KillerQueenEvents.class).info(
                        "Dropped the saved instances of the removed Bite the Dust PvP form ({})", saved);
            }
        }
        catch (java.io.IOException exception) {
            org.slf4j.LoggerFactory.getLogger(KillerQueenEvents.class).warn(
                    "Could not drop the removed Bite the Dust PvP form's saved instances", exception);
        }
        // DESIGN 3.17: method 2 rewinds on the core's checkpoint chain
        BitesTheDustService.openChain(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player player = event.getEntity();
        // the Arrow's awakening is the user's progress, as his Stand's is; the state is not copied on death
        if (!player.level().isClientSide()
                && original.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)
                && KillerQueenAddon.state(original).bitesTheDustAwakened()) {
            KillerQueenAddon.state(player).setBitesTheDustAwakened(true);
        }
        KillerQueenStateService.clearAll(original);
        KillerQueenStateService.clearAll(player);
    }

    @SubscribeEvent
    public static void onPlayerLogin(
            PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            KillerQueenStateService.validateOwner(player);
            BitesTheDustService.reconnectOwner(player);
            BitesTheDustService.trackPlayerAcrossMarkers(player);
            rotp.addons.killerqueen.entity.BubbleBombSettings.sendTo(player);
            if (player.hasData(
                    KillerQueenAddon.KILLER_QUEEN_STATE)) {
                KillerQueenAddon.syncState(player);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(
            PlayerEvent.PlayerChangedDimensionEvent event) {
        Player player = event.getEntity();
        if (player instanceof ServerPlayer serverPlayer) {
            BitesTheDustService.trackPlayerAcrossMarkers(
                    serverPlayer);
            BitesTheDustService.playerChangedDimension(
                    serverPlayer);
        }
        boolean synced =
                KillerQueenStateService.clearSessionState(player);
        // The client's new player starts with an empty state
        if (!synced
                && player instanceof ServerPlayer serverPlayer
                && serverPlayer.hasData(
                        KillerQueenAddon.KILLER_QUEEN_STATE)) {
            KillerQueenAddon.syncState(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(
            PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player instanceof ServerPlayer serverPlayer) {
            BitesTheDustService.playerLoggedOut(serverPlayer);
        }
        KillerQueenStateService.clearSessionState(player);
    }

    @SubscribeEvent
    public static void onStartTracking(
            PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer) {
            Entity target = event.getTarget();
            BitesTheDustService.syncCracks(observer, target);
            if (target instanceof Player owner && owner.hasData(KillerQueenAddon.KILLER_QUEEN_STATE)) {
                KillerQueenAddon.syncState(observer, owner);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BitesTheDustService.levelUnloaded(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(
            ServerStoppingEvent event) {
        BitesTheDustService.clear(event.getServer());
    }
}
