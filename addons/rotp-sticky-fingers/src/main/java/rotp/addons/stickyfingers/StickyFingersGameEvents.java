package rotp.addons.stickyfingers;

import java.util.ArrayList;

import rotp.core.api.entity.HostIdChangedEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import rotp.addons.stickyfingers.ability.StickyFingersHideInMobAbility;
import rotp.addons.stickyfingers.entity.DetachedBodyPartEntity;
import rotp.addons.stickyfingers.state.RecallSign;
import rotp.addons.stickyfingers.state.ZipperCloseReason;
import rotp.addons.stickyfingers.state.ZipperCombatCloseReason;
import rotp.addons.stickyfingers.state.ZipperCombatData;
import rotp.addons.stickyfingers.state.ZipperLeaseData;
import rotp.addons.stickyfingers.storage.ZipperStorageData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = StickyFingersAddon.MOD_ID)
public final class StickyFingersGameEvents {
    private StickyFingersGameEvents() {}

    // Sticky Fingers 1.0.2 GameplayEvents.onSwimSizeSet: a lying humanoid mob
    // is as tall as it is wide, with its eyes at 0.85 of that.
    @SubscribeEvent
    public static void onEntitySize(EntityEvent.Size event) {
        if (event.getPose() == Pose.SWIMMING
                && event.getEntity() instanceof LivingEntity target
                && !(target instanceof Player)
                && ZipperCombatData.isSupportedTarget(target)) {
            float width = event.getNewSize().width();
            event.setNewSize(EntityDimensions.fixed(width, width));
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            ZipperLeaseData.get(level).tick(level);
            ZipperCombatData.get(level).tick(level);
        }
        ZipperStorageData.get(event.getServer())
                .tick(event.getServer());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.tickCount % 20 != 0) {
            return;
        }
        if (!StickyFingersAddon.isStickyFingersActive(player)) {
            if (isHiddenInAMob(player)) {
                LivingComponentPossession.setPossessionTarget(
                        player, null, null);
            }
            ZipperStorageData.get(player.getServer())
                    .closeViewer(player);
        }
        if (!StickyFingersAddon.holdsStickyFingers(player)) {
            ZipperLeaseData.get(player.serverLevel())
                    .closeOwned(
                            player.serverLevel(),
                            player.getUUID(),
                            ZipperCloseReason.ABILITY_LOST);
            closeCombatAcrossServer(
                    player,
                    ZipperCombatCloseReason.ABILITY_LOST,
                    false);
        }
        RecallSign.update(player);
    }

    // Only the hide this addon began is its to end here: a player another
    // power holds (an Angelo rock, a Pillar Man host) stays held, and leaving
    // a rock kills him as rock_broken.
    private static boolean isHiddenInAMob(ServerPlayer player) {
        return LivingComponentPossession.getEntityPossessedBy(player) != null
                && StickyFingersHideInMobAbility.POSSESSION_TYPE.equals(
                        player.getData(ModDataAttachmentTypes
                                .ENTITY_POSSESSION.get()).possessionType);
    }

    @SubscribeEvent
    public static void onHostIdChanged(HostIdChangedEvent event) {
        ZipperStorageData.get(event.getHost().server)
                .playerGoesOnAs(event.getFormerId(), event.getHost().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerLogin(
            PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ZipperCombatData.get(player.serverLevel())
                    .reconcileLiving(
                            player.serverLevel(), player);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(
            PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer
                && event.getTarget()
                        instanceof LivingEntity target
                && target.level()
                        instanceof ServerLevel level) {
            ZipperCombatData.get(level)
                    .syncPresentationTo(
                            observer, target.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLivingEntityJoin(
            EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity()
                        instanceof LivingEntity target)) {
            return;
        }
        for (ServerLevel serverLevel :
                level.getServer().getAllLevels()) {
            if (serverLevel != level) {
                ZipperCombatData.get(serverLevel)
                        .closeTargeted(
                                serverLevel,
                                target.getUUID(),
                                ZipperCombatCloseReason
                                        .DIMENSION_CHANGE);
            }
        }
        ZipperCombatData.get(level)
                .reconcileLiving(level, target);
        ZipperStorageData.get(level.getServer())
                .closeEntitySessions(
                        level.getServer(), target.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerLogout(
            PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            closeAcrossServer(
                    player, ZipperCloseReason.OWNER_LOGOUT);
            closeCombatAcrossServer(
                    player,
                    ZipperCombatCloseReason.OWNER_LOGOUT,
                    true);
            closeStorageSessions(player, true);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(
            PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            closeAcrossServer(
                    player, ZipperCloseReason.DIMENSION_CHANGE);
            closeCombatAcrossServer(
                    player,
                    ZipperCombatCloseReason.DIMENSION_CHANGE,
                    true);
            closeStorageSessions(player, true);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(
            PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            closeAcrossServer(
                    player, ZipperCloseReason.OWNER_DEATH);
            closeCombatAcrossServer(
                    player,
                    ZipperCombatCloseReason.OWNER_DEATH,
                    true);
            closeStorageSessions(player, true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (entity instanceof ServerPlayer player) {
            closeAcrossServer(
                    player, ZipperCloseReason.OWNER_DEATH);
            closeCombatAcrossServer(
                    player,
                    ZipperCombatCloseReason.OWNER_DEATH,
                    true);
        } else if (entity.level() instanceof ServerLevel level) {
            for (ServerLevel serverLevel :
                    level.getServer().getAllLevels()) {
                ZipperCombatData.get(serverLevel)
                        .closeTargeted(
                                serverLevel,
                                entity.getUUID(),
                                ZipperCombatCloseReason
                                        .TARGET_DEATH);
            }
        }
        if (entity.level() instanceof ServerLevel level) {
            ZipperStorageData.get(level.getServer())
                    .onTargetDeath(level, entity);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingEntityLeave(
            EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity()
                        instanceof LivingEntity target)) {
            return;
        }
        ZipperStorageData data =
                ZipperStorageData.get(level.getServer());
        data.closeEntitySessions(
                level.getServer(), target.getUUID());
        if (target.getHealth() > 0.0F
                && target.getRemovalReason() != null
                && target.getRemovalReason().shouldDestroy()) {
            data.onTargetDiscarded(level, target);
        }
    }

    // 1.16 ZipperEffect.onEntityHurt: x1.5. A kill's Float.MAX_VALUE times
    // 1.5 is infinite, and the damage container's armour step (infinite
    // minus infinite) then left the mob with NaN health that never dies;
    // such a hit is lethal anyway and is left as it is.
    @SubscribeEvent
    public static void onLivingIncomingDamage(
            LivingIncomingDamageEvent event) {
        float amount = event.getAmount();
        if (event.getEntity().hasEffect(
                        StickyFingersAddon.ZIPPER_EFFECT)
                && amount > 0.0F
                && amount <= Float.MAX_VALUE
                        / StickyFingersPhase1Spec
                                .ZIPPER_EFFECT_DAMAGE_MULTIPLIER) {
            event.setAmount(
                    amount
                            * StickyFingersPhase1Spec
                                    .ZIPPER_EFFECT_DAMAGE_MULTIPLIER);
        }
    }

    @SubscribeEvent
    public static void onLivingDamage(
            LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        if (event.getNewDamage() > 0.0F) {
            var possessors = LivingComponentPossession
                    .getEntitiesPossessing(target);
            if (possessors != null) {
                for (LivingComponentPossession possession :
                        new ArrayList<>(possessors)) {
                    if (StickyFingersHideInMobAbility
                            .POSSESSION_TYPE
                            .equals(possession.possessionType)) {
                        possession.stopPossession();
                    }
                }
            }
        }
        if (event.getNewDamage()
                        > StickyFingersPhase1Spec
                                .ZIP_WOUNDS_BREAK_DAMAGE
                && target.level() instanceof ServerLevel level
                && target.hasEffect(
                        StickyFingersAddon.ZIP_WOUNDS_EFFECT)) {
            ZipperCombatData.get(level)
                    .breakWounds(level, target);
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(
            AttackEntityEvent event) {
        if (!(event.getEntity()
                instanceof ServerPlayer player)) {
            return;
        }
        if (ZipperCombatData.get(player.serverLevel())
                .isHandBlocked(
                        player, InteractionHand.MAIN_HAND)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onSwapHands(
            LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player
                && DetachedBodyPartEntity.releaseCarriedBy(
                        player, false)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ChunkPos chunkPosition = event.getChunk().getPos();
        // Vanilla unloads on the server thread; a chunk mod may not. The storage's closing menus and plain maps need it.
        if (level.getServer().isSameThread()) {
            ZipperStorageData.get(level.getServer())
                    .onChunkUnload(level, event.getChunk());
        } else {
            ChunkAccess chunk = event.getChunk();
            level.getServer().execute(
                    () -> ZipperStorageData.get(level.getServer())
                            .onChunkUnload(level, chunk));
        }
        level.getServer().execute(
                () -> ZipperLeaseData.get(level)
                        .onChunkUnload(level, chunkPosition));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBroken(
            BlockEvent.BreakEvent event) {
        if (!event.isCanceled()
                && event.getLevel()
                        instanceof ServerLevel level) {
            ZipperStorageData.get(level.getServer())
                    .onBlockBroken(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ChunkPos chunkPosition = event.getChunk().getPos();
        level.getServer().execute(
                () -> ZipperLeaseData.get(level)
                        .onChunkLoad(chunkPosition));
    }

    private static void closeAcrossServer(
            ServerPlayer player, ZipperCloseReason reason) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            ZipperLeaseData.get(level)
                    .closeOwned(
                            level, player.getUUID(), reason);
        }
    }

    private static void closeCombatAcrossServer(
            ServerPlayer player,
            ZipperCombatCloseReason reason,
            boolean includeTargeted) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            ZipperCombatData data =
                    ZipperCombatData.get(level);
            data.closeOwned(
                    level, player.getUUID(), reason);
            if (includeTargeted) {
                data.closeTargeted(
                        level, player.getUUID(), reason);
            }
        }
        if (includeTargeted) {
            ZipperCombatData.get(player.serverLevel())
                    .reconcileLiving(
                            player.serverLevel(), player);
        }
    }

    private static void closeStorageSessions(
            ServerPlayer player, boolean includeTargeted) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ZipperStorageData data =
                ZipperStorageData.get(server);
        data.closeViewer(player);
        if (includeTargeted) {
            data.closeEntitySessions(
                    server, player.getUUID());
        }
    }
}
