package rotp.addons.scarymonsters;

import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.DinosaurChoicesPayload;
import rotp.addons.scarymonsters.network.DinosaurKindsPayload;
import rotp.addons.scarymonsters.network.ScaryMonstersStatePayload;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.state.ScaryMonstersState;
import rotp.core.powersystem.standpower.entity.StandUserGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.addons.scarymonsters.attack.RangedCounter;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.projectile.AbstractArrow;
import rotp.addons.scarymonsters.network.DinosaurToolTuningPayload;
import rotp.addons.scarymonsters.tool.DinosaurToolChannel;
import rotp.addons.scarymonsters.tool.DinosaurToolRules;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.object.ExplosivePower;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureHideEvent;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.timestop.StoppedTime;

@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID)
public final class ScaryMonstersEvents {
    private ScaryMonstersEvents() {}

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(ScaryMonstersAddon.STAND_ENTITY.get(),
                ScaryMonstersStandEntity.createAttributes().build());
        event.put(ScaryMonstersAddon.DINOSAUR.get(),
                ScaryDinosaurEntity.createDinosaurAttributes().build());
        event.put(ScaryMonstersAddon.FLYING_DINOSAUR.get(), ScaryDinosaurEntity.createDinosaurAttributes().build());
        event.put(ScaryMonstersAddon.AQUATIC_DINOSAUR.get(), ScaryDinosaurEntity.createDinosaurAttributes().build());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ScaryMonstersState state = ScaryMonstersAddon.state(player);
        state.tickOwnedEffects();
        if (!ScaryMonstersAddon.isUser(player)) {
            if (state.dynamicVision() || state.dragonForm()
                    || state.dinosaurForm()
                    || state.controlledDinosaur() != null) {
                ScaryMonstersService.cleanupAll(player);
            }
            return;
        }
        ScaryMonstersService.tickDynamicVision(player);
        if (state.dinosaurForm() && state.controlledDinosaur() != null
                && player.serverLevel().getEntity(state.controlledDinosaur()) == null) {
            ScaryMonstersService.disableDinosaurForm(player, false);
        }
        ScaryMonstersService.lendGifts(player);
        if (player.tickCount % 40 == 0) ScaryMonstersService.sync(player);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new DinosaurKinds.ReloadListener());
        event.addListener(new ExplosivePower.ReloadListener());
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        DinosaurKindsPayload kinds = DinosaurKindsPayload.current();
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, kinds));
    }

    // A new client player (login, respawn, another dimension) learns its Make Dinosaur choices.
    @SubscribeEvent
    public static void onChoicesLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DinosaurChoicesPayload.send(player);
    }

    @SubscribeEvent
    public static void onChoicesRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DinosaurChoicesPayload.send(player);
    }

    @SubscribeEvent
    public static void onChoicesDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DinosaurChoicesPayload.send(player);
    }

    @SubscribeEvent
    public static void onInfectionTick(ServerTickEvent.Post event) {
        ScaryInfections.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onInfectedMobJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity living) {
            ScaryInfections.reconcileEffect(living, level);
        }
    }

    @SubscribeEvent
    public static void onCamouflagedDinosaurTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof ItemEntity stone && stone.getItem().is(Items.STONE)
                && stone.level() instanceof ServerLevel level) {
            ScaryMonstersService.revertStoneAfterOwnerDeath(stone, level);
        }
    }

    // 1.16 KnockdownEvents: the tail sweep's knockdown ticks from every living
    // entity's tick and again from a player's.
    @SubscribeEvent
    public static void onLivingTickKnockdown(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living) {
            ScaryMonstersService.tickKnockdowns(living);
        }
    }

    @SubscribeEvent
    public static void onPlayerTickKnockdown(PlayerTickEvent.Post event) {
        ScaryMonstersService.tickKnockdowns(event.getEntity());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ScaryMonstersService.clearKnockdowns();
    }

    // A knockdown ends with its target (any living entity); LOWEST and not
    // cancelled, so a death another mod stops keeps it. Server side only:
    // the maps belong to the server thread.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKnockdownTargetDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            ScaryMonstersService.forgetKnockdown(event.getEntity().getUUID());
        }
    }

    // Discarded or killed-and-removed; an unload or a portal keeps it.
    @SubscribeEvent
    public static void onKnockdownTargetLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()
                && event.getEntity() instanceof LivingEntity living
                && living.getRemovalReason() != null
                && living.getRemovalReason().shouldDestroy()) {
            ScaryMonstersService.forgetKnockdown(living.getUUID());
            ScaryInfections.cancelTarget(living);
        }
    }

    @SubscribeEvent
    public static void onDinosaurJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ScaryDinosaurEntity dinosaur && event.getLevel() instanceof ServerLevel level) {
            SourcePose.onJoin(level, dinosaur);
            ScaryMonstersService.trackLoadedPossession(dinosaur);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPossessionMount(EntityMountEvent event) {
        if (event.getEntityMounting() instanceof ServerPlayer player
                && event.getEntityBeingMounted() instanceof ScaryDinosaurEntity dinosaur) {
            ScaryPossessions.onRideChanged(player, dinosaur, event.isMounting());
        }
    }

    @SubscribeEvent
    public static void onDinosaurLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ScaryDinosaurEntity dinosaur
                && !event.getLevel().isClientSide()
                && dinosaur.getRemovalReason() != null && dinosaur.getRemovalReason().shouldDestroy()) {
            ScaryMonstersService.onPossessedDinosaurTerminal(dinosaur, null);
        }
    }

    // Owner 2026-11-25 (偽裝埋伏): a dinosaur sprung from hiding goes for whoever sprang it if its kind hunts.
    @SubscribeEvent
    public static void onDisguiseSprung(CreatureOrderEvent.Stopped event) {
        if (event.getReason() == OrderEndReason.TRIGGERED && event.getCreature() instanceof ScaryDinosaurEntity dinosaur
                && CoreOrders.DISGUISE.getId().equals(event.getOrder().id())) {
            ScaryMonstersService.ambush(dinosaur, event.getOrder().param());
        }
    }

    @SubscribeEvent
    public static void onMountedFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ScaryDinosaurEntity dinosaur && dinosaur.isOrdinaryMount()
                || event.getEntity().getVehicle() instanceof ScaryDinosaurEntity mount && mount.isOrdinaryMount()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSourceTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof ScaryDinosaurEntity dinosaur && dinosaur.isAttackBorn()
                || SourcePose.breakEntity(event.getEntity(), null)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRangedCounterImpact(ProjectileImpactEvent event) {
        RangedCounter.onImpact(event);
    }

    @SubscribeEvent
    public static void onSourceLost(CreatureHideEvent.Released event) {
        if (event.getCreature() instanceof ScaryDinosaurEntity dinosaur) SourcePose.placeLost(dinosaur);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSourceBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && SourcePose.breakBlock(level, event.getPos(), event.getPlayer())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onSourceBlast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !SourcePose.hasBoundBlocks(level)) return;
        var dinosaurs = new java.util.HashSet<ScaryDinosaurEntity>();
        event.getAffectedBlocks().removeIf(pos -> {
            if (!SourcePose.isBoundBlock(level, pos)) return false;
            var dinosaur = SourcePose.blockDinosaur(level, pos);
            if (dinosaur != null) dinosaurs.add(dinosaur);
            return true;
        });
        event.getAffectedEntities().removeAll(dinosaurs);
        for (ScaryDinosaurEntity dinosaur : dinosaurs) SourcePose.spring(dinosaur);
    }

    @SubscribeEvent
    public static void onSourcePiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !SourcePose.hasBoundBlocks(level)) return;
        var resolver = event.getStructureHelper();
        if (resolver != null && resolver.resolve() && (resolver.getToPush().stream().anyMatch(pos -> SourcePose.isBoundBlock(level, pos))
                || resolver.getToDestroy().stream().anyMatch(pos -> SourcePose.isBoundBlock(level, pos)))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onSourceChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) SourcePose.chunkLoad(level, event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onSourceChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SourcePose.chunkUnload(level, event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onSourceChunkEntitiesLoad(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) SourcePose.reconcileLoadedChunks(level);
    }

    // Burnt, blown up, fallen out of the world, killed or taken by a hopper; an unload or a portal keeps it.
    @SubscribeEvent
    public static void onCamouflageStoneLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ItemEntity stone
                && !event.getLevel().isClientSide()
                && stone.getRemovalReason() != null && stone.getRemovalReason().shouldDestroy()) {
            ScaryMonstersService.onCamouflageStoneDestroyed(stone);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaryMonstersState state = ScaryMonstersAddon.state(player);
            if (state.dragonForm()) {
                event.setAmount(event.getAmount()
                        * (float) (1.0D
                                - ScaryMonstersConfig
                                        .DRAGON_FORM_DAMAGE_REDUCTION.get()));
            }
        }
        // The block is the core Stand guard now (1.16 StandEntityBlock), which blocks the Stand's damage itself.
    }

    // 1.16 cancelled LivingHurtEvent, which fires inside actuallyHurt: only the damage went; the knockback, the hurt
    // flash, the invulnerability window (a crowd is not countered once per mob) and the attacker's on-hit effects
    // stayed. LivingDamageEvent.Pre is that point in 1.21, where the core ports its own LivingHurtEvent handlers;
    // LOWEST so the hit still counts toward resolve first, as it did in 1.16.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDynamicVisionCounter(LivingDamageEvent.Pre event) {
        if (StoppedTime.holds(event.getEntity())) return;
        if (event.getEntity() instanceof ServerPlayer player && RangedCounter.isRanged(event.getSource())) {
            if (!StandUserGuard.blockedWhole(event.getContainer())
                    && RangedCounter.onDamage(player, event.getSource(), event.getOriginalDamage())) {
                event.setNewDamage(0.0F);
            }
            return;
        }
        // 1.16 blockDamage cancelled a hit the Stand's guard took whole, so the counter never saw it
        if (event.getEntity() instanceof ServerPlayer player
                && !StandUserGuard.blockedWhole(event.getContainer())
                && ScaryMonstersService.counterMeleeAttack(player, event.getSource())) {
            event.setNewDamage(0.0F);
        }
    }

    @SubscribeEvent
    public static void onVirusCure(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player
                && (event.getItem().is(Items.GOLDEN_APPLE) || event.getItem().is(Items.ENCHANTED_GOLDEN_APPLE))) {
            ScaryInfections.cancelTarget(player);
        }
    }

    @SubscribeEvent
    public static void onInfectionHit(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0.0F || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0.0F) {
            ScaryInfections.onHit(event.getEntity(), event.getSource());
            ScaryInfections.onBite(event.getEntity(), event.getSource());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        ScaryInfections.cancelTarget(event.getEntity());
        if (event.getEntity() instanceof ServerPlayer player) {
            if (ScaryMonstersConfig.REVERT_ON_OWNER_DEATH.get()) {
                ScaryInfections.cancelOwner(player);
                ScaryMonstersService.restoreOwnedCreaturesOnDeath(player);
            } else {
                ScaryInfections.clearWindow(player);
            }
            ScaryMonstersService.cleanupAll(player);
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer original) {
            ScaryMonstersService.cleanupAll(original);
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            rotp.core.api.entity.PlayerForms.clear(player, ScaryMonstersAddon.DINOSAUR_FORM_SOURCE);
            // the new body has a copy of the state from before the old one was cleaned
            ScaryMonstersService.cleanupAll(player);
            ScaryMonstersAddon.state(player).setPossessedDinosaur(
                    ScaryMonstersAddon.state(event.getOriginal()).possessedDinosaur());
            ScaryMonstersService.sync(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaryMonstersService.recoverPossessionOnLogin(player);
            ScaryMonstersService.takeOverOldEffectsOnLogin(player);
            ScaryMonstersService.recoverDinosaurFormOnLogin(player);
            ScaryInfections.reconcileEffect(player, player.serverLevel());
            ScaryMonstersService.sync(player);
        }
    }

    @SubscribeEvent
    public static void onToolTuningLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DinosaurToolTuningPayload.send(player);
    }

    public static void onToolConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != ScaryMonstersConfig.SPEC) return;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(DinosaurToolTuningPayload::send));
    }

    @SubscribeEvent
    public static void onToolTags(TagsUpdatedEvent event) {
        DinosaurToolRules.enchantmentLookup(event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED,
                event.getRegistryAccess().lookup(Registries.ENCHANTMENT).orElse(null));
    }

    @SubscribeEvent
    public static void onDinosaurizedToolAttributes(ItemAttributeModifierEvent event) {
        var stack = event.getItemStack();
        if (!DinosaurTools.isDinosaurized(stack)) return;
        for (var modifier : DinosaurToolRules.bonuses(stack.has(DataComponents.TOOL),
                event.getDefaultModifiers().modifiers(), DinosaurTools.tuning())) {
            event.addModifier(modifier.attribute(), modifier.modifier(), modifier.slot());
        }
    }

    @SubscribeEvent
    public static void onDinosaurizedProjectile(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel)
                || !(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)) return;
        var stack = arrow.getWeaponItem();
        if (stack != null && DinosaurTools.isDinosaurized(stack)) {
            event.setAmount(event.getAmount() * (float) (1.0D + DinosaurTools.serverTuning().damage()));
        }
    }

    // A relog does not come back knocked down.
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaryMonstersService.cleanupOnLogout(player);
            ScaryMonstersService.forgetKnockdown(player.getUUID());
            MakeDinosaurChannel.forget(player);
            DinosaurToolChannel.forget(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaryMonstersService.cleanupAll(player);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer
                && event.getTarget() instanceof ServerPlayer target) {
            PacketDistributor.sendToPlayer(
                    observer, ScaryMonstersStatePayload.from(target));
            if (observer == target) {
                DinosaurChoicesPayload.send(observer);
            }
        }
    }
}
