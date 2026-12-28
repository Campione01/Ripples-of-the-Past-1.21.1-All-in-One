package rotp.addons.twoh.worldrules;

import static rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial.*;
import static rotp.core.api.entity.LivingRevivalKind.LETHAL_DAMAGE_RESCUE;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

@EventBusSubscriber(modid = "rotp_twoh")
public final class TwohWorldRuleHooks {
    private static final String KEEP_INVENTORY_ON_RESPAWN = "rotp_twoh:world_rule_keep_inventory";

    private TwohWorldRuleHooks() {}

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && !event.getAffectedBlocks().isEmpty()) {
            Explosion explosion = event.getExplosion();
            Entity attacker = damageActor(explosion.damageSource);
            Entity actor = attacker != null ? attacker : explosion.getDirectSourceEntity();
            event.getAffectedBlocks().removeIf(pos ->
                    TwohWorldRules.denies(level, pos, EXPLOSION_BLOCK_DAMAGE, actor, null, null));
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && deniesBlockChange(level, event.getPos(), BLOCK_BREAK, event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingDestroyBlock(LivingDestroyBlockEvent event) {
        if (deniesMobBlockChange(event.getEntity(), event.getPos(), BLOCK_BREAK)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Entity actor = event.getEntity();
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                for (BlockSnapshot snapshot : multi.getReplacedBlockSnapshots()) {
                    if (deniesBlockChange(level, snapshot.getPos(), BLOCK_PLACE, actor)) {
                        event.setCanceled(true);
                        return;
                    }
                }
            } else if (deniesBlockChange(level, event.getPos(), BLOCK_PLACE, actor)) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        Entity actor = event.getEntity();
        if (event.canGrief() && actor.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, actor.blockPosition(), MOB_GRIEFING, actor, null, null)) {
            event.setCanGrief(false);
        }
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && (TwohWorldRules.denies(level, event.getPos(), FARMLAND_TRAMPLING, event.getEntity(), null, null)
                || TwohWorldRules.denies(level, event.getPos(), MOB_GRIEFING, event.getEntity(), null, null))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCropGrowth(CropGrowEvent.Pre event) {
        if (event.getResult() == CropGrowEvent.Pre.Result.DO_NOT_GROW
                || !(event.getState().getBlock() instanceof CropBlock)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        int divisor = TwohWorldRules.cropGrowthDivisor(level, event.getPos());
        if (divisor > 1 && level.getRandom().nextInt(divisor) != 0) {
            event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMonsterDrops(LivingDropsEvent event) {
        if (deniesMonsterDeathReward(event.getEntity(), MONSTER_LOOT)) {
            event.getDrops().clear();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMonsterExperience(LivingExperienceDropEvent event) {
        if (deniesMonsterDeathReward(event.getEntity(), MONSTER_EXPERIENCE)) {
            event.setDroppedExperience(0);
        }
    }

    private static boolean deniesMonsterDeathReward(LivingEntity monster, Denial denial) {
        return isMonster(monster) && monster.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, monster.blockPosition(), denial, null, monster, null);
    }

    @SubscribeEvent
    public static void onAnimalBreeding(BabyEntitySpawnEvent event) {
        if (event.getParentA() instanceof Animal parent && event.getParentB() instanceof Animal mate
                && parent.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, parent.blockPosition(), ANIMAL_BREEDING, parent, mate, null)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFishingLoot(ItemFishedEvent event) {
        FishingHook hook = event.getHookEntity();
        if (hook.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, hook.blockPosition(), FISHING_LOOT, event.getEntity(), hook, null)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMonsterTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof Player target && deniesMonsterTarget(event.getEntity(), target)) {
            event.setCanceled(true);
        }
    }

    public static boolean deniesMonsterTarget(LivingEntity monster, Player target) {
        return isMonster(monster) && monster.level() instanceof ServerLevel level && target.level() == level
                && (deniesMonsterTargetAt(level, monster.blockPosition(), monster, target)
                        || deniesMonsterTargetAt(level, target.blockPosition(), monster, target));
    }

    private static boolean deniesMonsterTargetAt(ServerLevel level, BlockPos pos, LivingEntity monster, Player target) {
        return TwohWorldRules.denies(level, pos, MONSTER_TARGET_PLAYERS, monster, target, null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMonsterTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Mob monster && monster.level() instanceof ServerLevel && isMonster(monster)) {
            clearExistingPlayerTargets(monster);
        }
    }

    private static void clearExistingPlayerTargets(Mob monster) {
        var brain = monster.getBrain();
        var attackTarget = brain.getMemoryInternal(MemoryModuleType.ATTACK_TARGET);
        // Both ends, as on acquisition: a chase begun outside ends once the player stands in the area.
        if (attackTarget != null && attackTarget.orElse(null) instanceof Player target
                && deniesMonsterTarget(monster, target)) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
        if (monster.getTarget() instanceof Player target && deniesMonsterTarget(monster, target)) {
            monster.setTarget(null);
            // Ranged goals can keep their previous target while navigation is still active.
            monster.getNavigation().stop();
        }
    }

    static void onRuleActivated(ServerLevel level, WorldRuleZone zone) {
        WorldRuleDefinition definition = WorldRuleCatalog.get(zone.rule());
        if (definition == null || !definition.enabled() || definition.denial() != MONSTER_TARGET_PLAYERS) return;
        if (zone.scope() == Scope.UNIVERSE || zone.scope() == Scope.SERVER) {
            for (ServerLevel affected : level.getServer().getAllLevels()) {
                clearLoadedMonsterTargets(affected, zone);
            }
        } else {
            clearLoadedMonsterTargets(level, zone);
        }
    }

    private static void clearLoadedMonsterTargets(ServerLevel level, WorldRuleZone zone) {
        if (!TwohWorldRules.enforcing(level)) return;
        var column = switch (zone.scope()) {
            case AREA -> new WorldRuleEnvironment.Column(zone.center(), zone.radius());
            case REALM -> TwohWorldRules.realmColumn(level, zone.realm());
            default -> null;
        };
        Predicate<Mob> covered = monster -> {
            BlockPos pos = monster.blockPosition();
            return isMonster(monster) && zone.covers(level.dimension(), pos)
                    && (zone.realm() == null || TwohWorldRules.realmContains(level, pos, zone.realm()));
        };
        var monsters = column == null
                ? level.getEntities(EntityTypeTest.forClass(Mob.class), covered)
                : level.getEntitiesOfClass(Mob.class, monsterTargetColumnBounds(column), covered);
        for (Mob monster : monsters) {
            clearExistingPlayerTargets(monster);
        }
    }

    private static AABB monsterTargetColumnBounds(WorldRuleEnvironment.Column column) {
        // Scope covers block positions at any height. Include the full blocks on the horizontal boundary.
        double radius = column.radius() + 0.5;
        return new AABB(column.cx() - radius, Level.MIN_ENTITY_SPAWN_Y, column.cz() - radius,
                column.cx() + radius, Level.MAX_ENTITY_SPAWN_Y, column.cz() + radius);
    }

    public interface MonsterBrain {
        void twoh$setMonster(Mob monster);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHarmfulStatus(MobEffectEvent.Applicable event) {
        LivingEntity subject = event.getEntity();
        if (event.getResult() != MobEffectEvent.Applicable.Result.DO_NOT_APPLY
                && event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                && subject.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, subject.blockPosition(), HARMFUL_STATUS, event.getEffectSource(),
                        subject, null)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private static boolean isMonster(Entity entity) {
        return entity.getType().getCategory() == MobCategory.MONSTER;
    }

    @SubscribeEvent
    public static void onSpawnPlacement(MobSpawnEvent.SpawnPlacementCheck event) {
        if (event.getSpawnType() == MobSpawnType.NATURAL
                && deniesNaturalSpawn(event.getLevel().getLevel(), event.getPos(), event.getEntityType())) {
            event.setResult(MobSpawnEvent.SpawnPlacementCheck.Result.FAIL);
        }
    }

    @SubscribeEvent
    public static void onSpawnPosition(MobSpawnEvent.PositionCheck event) {
        if (event.getSpawnType() == MobSpawnType.NATURAL
                && deniesNaturalSpawn(event.getLevel().getLevel(), event.getEntity().blockPosition(),
                        event.getEntity().getType())) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    private static boolean deniesNaturalSpawn(ServerLevel level, BlockPos pos, EntityType<?> type) {
        return TwohWorldRules.denies(level, pos, SPAWN_ALL, null, null, null)
                || type.getCategory() == MobCategory.MONSTER
                && TwohWorldRules.denies(level, pos, SPAWN_HOSTILE, null, null, null);
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (LivingRevivalBlockers.isBlocked(event.getEntity(), LETHAL_DAMAGE_RESCUE)) {
            return;
        }
        if (deniesDamage(event.getEntity(), event.getSource())) {
            event.setCanceled(true);
        }
    }

    /**
     * Whether a rule turns this harm into healing. Of the rules about one harm the narrowest holds, then the one written
     * last; one that heals leaves no harm for sanctuary or peace to refuse. Server side.
     */
    public static boolean healsDamage(LivingEntity victim, DamageSource source) {
        if (source instanceof StandLinkDamageSource link) {
            source = link.actualSource;
        }
        return source != null && victim.level() instanceof ServerLevel level
                && HealingRules.hold(level, victim, damageActor(source), source);
    }

    public static boolean deniesDamage(LivingEntity victim, DamageSource source) {
        if (!(victim.level() instanceof ServerLevel level) || healsDamage(victim, source)) {
            return false;
        }
        // Stand links forward player health loss with a dedicated type. Zone rules use the original attack.
        if (source instanceof StandLinkDamageSource link) {
            if (link.actualSource == null) {
                return false;
            }
            source = link.actualSource;
        }
        BlockPos pos = victim.blockPosition();
        Entity attacker = damageActor(source);
        if (TwohWorldRules.denies(level, pos, EXPLOSION_ENTITY_DAMAGE, attacker, victim, source)
                || TwohWorldRules.denies(level, pos, DAMAGE_TYPE, attacker, victim, source)) {
            return true;
        }
        if (!(victim instanceof Player)) {
            return false;
        }
        if (!source.is(DamageTypes.FELL_OUT_OF_WORLD) && !source.is(DamageTypes.GENERIC_KILL)
                && TwohWorldRules.denies(level, pos, PLAYER_DAMAGE, attacker, victim, null)) {
            return true;
        }
        Entity responsible = TwohWorldRules.responsible(attacker);
        return responsible instanceof Player player && !player.getUUID().equals(victim.getUUID())
                && TwohWorldRules.denies(level, pos, PVP, attacker, victim, null);
    }

    @Nullable
    private static Entity damageActor(DamageSource source) {
        StandDamageContext.Owner owner = StandDamageContext.attackerOf(source);
        if (owner != null) {
            return owner.power().getUser();
        }
        return source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
    }

    @SubscribeEvent
    public static void onTeleport(EntityTeleportEvent event) {
        if (event instanceof EntityTeleportEvent.TeleportCommand
                || event instanceof EntityTeleportEvent.SpreadPlayersCommand) {
            return;
        }
        Entity actor = event.getEntity();
        if (actor.level() instanceof ServerLevel level
                && (TwohWorldRules.denies(level, actor.blockPosition(), TELEPORT, actor, actor, null)
                || TwohWorldRules.denies(level, BlockPos.containing(event.getTargetX(), event.getTargetY(), event.getTargetZ()), TELEPORT, actor, actor, null))) {
            event.setCanceled(true);
        }
    }

    public static boolean deniesBlockChange(Level level, BlockPos pos, Denial denial, @Nullable Entity actor) {
        return level instanceof ServerLevel serverLevel
                && TwohWorldRules.denies(serverLevel, pos, denial, actor, null, null);
    }

    public static boolean deniesMobBlockChange(Entity actor, BlockPos pos, Denial blockDenial) {
        return actor.level() instanceof ServerLevel level
                && (TwohWorldRules.denies(level, pos, MOB_GRIEFING, actor, null, null)
                || TwohWorldRules.denies(level, pos, blockDenial, actor, null, null));
    }

    public static boolean deniesFireSpread(Level level, BlockPos pos) {
        return level instanceof ServerLevel serverLevel
                && TwohWorldRules.denies(serverLevel, pos, FIRE_SPREAD, null, null, null);
    }

    public static boolean deniesPlayerProcess(Player player, Denial denial) {
        return player.level() instanceof ServerLevel level
                && TwohWorldRules.denies(level, player.blockPosition(), denial, null, player, null);
    }

    public static void recordDeathInventory(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (deniesPlayerProcess(player, DEATH_DROPS)) {
            data.putBoolean(KEEP_INVENTORY_ON_RESPAWN, true);
        } else {
            data.remove(KEEP_INVENTORY_ON_RESPAWN);
        }
    }

    public static boolean retainsDeathInventory(ServerPlayer player) {
        return player.getPersistentData().getBoolean(KEEP_INVENTORY_ON_RESPAWN);
    }
}
