package rotp.addons.twoh.overwrite.conversion.relations;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.google.common.collect.ImmutableList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.StartAttacking;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.conversion.relations.MorphRelations.Relation;
import rotp.core.api.entity.PlayerForms;

import static net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET;
import static net.minecraft.world.entity.ai.memory.MemoryModuleType.AVOID_TARGET;
import static net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_HOSTILE;
import static net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_TARGETABLE_PLAYER_NOT_WEARING_GOLD;
import static net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES;
import static net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET;

/** Supplies morph observations to supported native brains on the server thread. */
public final class MorphBrainRelations {
    private static final int SCAN_INTERVAL = 5;
    private static final int CUE_LIFETIME = 40;
    private static final double PIGLIN_ATTACK_RANGE = 16.0;
    private static final double PIGLIN_FLEE_RANGE = 12.0;
    private static final double VILLAGER_FLEE_RANGE = 8.0;
    private static final Set<Brain<?>> INSTALLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<ExpirableValue<?>> OWNED = Collections.newSetFromMap(new WeakHashMap<>());

    private MorphBrainRelations() {}

    static boolean handles(Mob mob) {
        if (!(mob instanceof Piglin || mob instanceof PiglinBrute || mob instanceof Hoglin || mob instanceof Zoglin
                || mob instanceof Axolotl || mob instanceof Villager || mob instanceof Frog)) {
            return false;
        }
        var brain = mob.getBrain();
        if (!registered(brain, NEAREST_VISIBLE_LIVING_ENTITIES) || !registered(brain, WALK_TARGET)) {
            return false;
        }
        if (mob instanceof Villager) {
            return registered(brain, NEAREST_HOSTILE);
        }
        if (!registered(brain, ATTACK_TARGET)) {
            return false;
        }
        if (mob instanceof Piglin) {
            return registered(brain, NEAREST_TARGETABLE_PLAYER_NOT_WEARING_GOLD) && registered(brain, AVOID_TARGET);
        }
        if (mob instanceof Frog && !registered(brain, MemoryModuleType.UNREACHABLE_TONGUE_TARGETS)) {
            return false;
        }
        return registered(brain, MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
    }

    /** Called before the entity tick. Brain behavior then runs after vanilla sensors and honors NoAI. */
    static void tick(Mob mob) {
        if (!(mob.level() instanceof ServerLevel) || mob.isNoAi() || !mob.isAlive()) {
            return;
        }
        var brain = mob.getBrain();
        if (!INSTALLED.add(brain)) {
            return;
        }
        brain.addActivity(Activity.CORE, -1, ImmutableList.of(new ObserveMorphs(mob)));
        if (!(mob instanceof Piglin) && !(mob instanceof Villager)) {
            // Let the native activity acquire its own target first.
            brain.addActivity(Activity.CORE, 99, ImmutableList.of(new AttackVisibleMorph()));
        }
    }

    private static final class ObserveMorphs extends OneShot<LivingEntity> {
        @Nullable private final Cue hostility;
        @Nullable private final Cue danger;
        @Nullable private ServerPlayer retreatFrom;
        @Nullable private WalkTarget retreatWalk;

        private ObserveMorphs(Mob mob) {
            hostility = mob instanceof Piglin ? new Cue(NEAREST_TARGETABLE_PLAYER_NOT_WEARING_GOLD, true) : null;
            danger = switch (mob) {
                case Piglin ignored -> new Cue(AVOID_TARGET, false);
                case Villager ignored -> new Cue(NEAREST_HOSTILE, false);
                default -> null;
            };
        }

        @Override
        public boolean trigger(ServerLevel level, LivingEntity entity, long time) {
            Mob mob = (Mob) entity;
            boolean scan = scanDue(mob, time);
            clearInvalidAttack(mob);
            if (!MorphRelations.anyoneTransformed() && !responding()) {
                return true;
            }
            if (mob instanceof Piglin piglin) {
                danger.offer(mob, Relation.FLEE, PIGLIN_FLEE_RANGE, scan, canPiglinRetreat(piglin));
                hostility.offer(mob, Relation.HOSTILE, PIGLIN_ATTACK_RANGE, scan, piglin.isAdult());
            } else if (mob instanceof Villager) {
                danger.offer(mob, Relation.FLEE, VILLAGER_FLEE_RANGE, scan, true);
            } else if (mob instanceof PathfinderMob pathfinder) {
                retreat(pathfinder, scan);
            }
            return true;
        }

        /** A response to a form that has just ended still has to be taken out of the brain. */
        private boolean responding() {
            return retreatFrom != null || danger != null && danger.observed != null || hostility != null && hostility.observed != null;
        }

        private void retreat(PathfinderMob mob, boolean scan) {
            var brain = mob.getBrain();
            double range = mob instanceof Axolotl ? 8.0 : 12.0;
            // Hoglins end AVOID according to herd counts. The core movement sink accepts a walk target independently.
            boolean canRetreat = canStartResponse(mob) && !brain.hasMemoryValue(AVOID_TARGET)
                    && !brain.hasMemoryValue(MemoryModuleType.NEAREST_REPELLENT);
            if (retreatFrom != null) {
                if (canRetreat && matches(mob, retreatFrom, Relation.FLEE, range)
                        && brain.isMemoryValue(WALK_TARGET, retreatWalk)) {
                    return;
                }
                if (brain.isMemoryValue(WALK_TARGET, retreatWalk)) {
                    brain.eraseMemory(WALK_TARGET);
                }
                retreatFrom = null;
                retreatWalk = null;
            }
            if (!scan || !canRetreat) {
                return;
            }
            var threat = nearest(mob, Relation.FLEE, range);
            if (threat == null) {
                return;
            }
            var walk = brain.getMemory(WALK_TARGET).orElse(null);
            if (walk != null && walk.getTarget().currentPosition().subtract(mob.position())
                    .dot(threat.position().subtract(mob.position())) < 0.0) {
                return;
            }
            Vec3 destination = mob instanceof Axolotl && mob.isInWaterOrBubble()
                    ? DefaultRandomPos.getPosAway(mob, 16, 7, threat.position())
                    : LandRandomPos.getPosAway(mob, 16, 7, threat.position());
            if (destination != null && destination.distanceToSqr(threat.position()) > mob.distanceToSqr(threat)) {
                retreatFrom = threat;
                retreatWalk = new WalkTarget(destination, mob instanceof Axolotl ? 0.6F : 1.3F, 0);
                brain.setMemory(WALK_TARGET, retreatWalk);
            }
        }
    }

    /** Restores a displaced sensor value only while this add-on still owns the memory slot. */
    private static final class Cue {
        private final MemoryModuleType<? super ServerPlayer> slot;
        private final boolean canDisplaceBlockedPlayer;
        @Nullable private ServerPlayer observed;
        @Nullable private ServerPlayer displaced;

        private Cue(MemoryModuleType<? super ServerPlayer> slot, boolean canDisplaceBlockedPlayer) {
            this.slot = slot;
            this.canDisplaceBlockedPlayer = canDisplaceBlockedPlayer;
        }

        private void offer(Mob mob, Relation relation, double range, boolean scan, boolean active) {
            var brain = mob.getBrain();
            boolean valid = active && observed != null && matches(mob, observed, relation, range);
            if (isOwned(brain, slot)) {
                if (valid && (displaced == null || MorphRelations.blocksAttack(mob, displaced))) {
                    return;
                }
                if (displaced != null && displaced.isAlive() && displaced.level() == mob.level()) {
                    brain.setMemory(slot, displaced);
                } else {
                    brain.eraseMemory(slot);
                }
            }
            if (!valid) {
                observed = null;
            }
            displaced = null;
            if (!active) {
                return;
            }

            var original = brain.getMemory(slot).orElse(null);
            if (original != null && !(canDisplaceBlockedPlayer && original instanceof ServerPlayer player
                    && brain.getTimeUntilExpiry(slot) == Long.MAX_VALUE && MorphRelations.blocksAttack(mob, player))) {
                observed = null;
                return;
            }
            if (observed == null && scan) {
                observed = nearest(mob, relation, range);
            }
            if (observed != null) {
                displaced = original instanceof ServerPlayer player ? player : null;
                brain.setMemoryWithExpiry(slot, observed, CUE_LIFETIME);
                rememberOwnership(brain, slot);
            }
        }
    }

    private static final class AttackVisibleMorph extends OneShot<LivingEntity> {
        @Override
        public boolean trigger(ServerLevel level, LivingEntity entity, long time) {
            if (!MorphRelations.anyoneTransformed()) {
                return false;
            }
            Mob mob = (Mob) entity;
            var brain = mob.getBrain();
            boolean huntingActivity = brain.isActive(Activity.IDLE)
                    || mob instanceof Frog && (brain.isActive(Activity.SWIM) || brain.isActive(Activity.LAY_SPAWN));
            if (!scanDue(mob, time) || !huntingActivity || !canStartResponse(mob)
                    || brain.hasMemoryValue(AVOID_TARGET) || brain.hasMemoryValue(MemoryModuleType.NEAREST_REPELLENT)) {
                return false;
            }
            var target = nearest(mob, Relation.HOSTILE, attackRange(mob));
            if (target == null || !StartAttacking.<Mob>create(ignored -> Optional.of(target)).tryStart(level, mob, time)) {
                return false;
            }
            if (brain.isMemoryValue(ATTACK_TARGET, target)) {
                rememberOwnership(brain, ATTACK_TARGET);
            }
            return true;
        }
    }

    private static void clearInvalidAttack(Mob mob) {
        var brain = mob.getBrain();
        if (!brain.hasMemoryValue(ATTACK_TARGET) || !(brain.getMemory(ATTACK_TARGET).orElse(null) instanceof ServerPlayer player)) {
            return;
        }
        if (MorphRelations.blocksAttack(mob, player) || isOwned(brain, ATTACK_TARGET)
                && !matches(mob, player, Relation.HOSTILE, attackRange(mob))) {
            brain.eraseMemory(ATTACK_TARGET);
            var walk = brain.getMemory(WALK_TARGET).orElse(null);
            if (walk != null && walk.getTarget() instanceof EntityTracker tracker && tracker.getEntity() == player) {
                brain.eraseMemory(WALK_TARGET);
            }
        }
    }

    private static boolean canStartResponse(Mob mob) {
        var brain = mob.getBrain();
        return !brain.hasMemoryValue(ATTACK_TARGET) && !brain.hasMemoryValue(MemoryModuleType.BREED_TARGET)
                && !brain.hasMemoryValue(MemoryModuleType.PACIFIED) && !brain.hasMemoryValue(MemoryModuleType.PLAY_DEAD_TICKS)
                && !brain.hasMemoryValue(MemoryModuleType.IS_PANICKING)
                && !brain.isActive(Activity.PLAY_DEAD) && !brain.isActive(Activity.LONG_JUMP);
    }

    private static boolean canPiglinRetreat(Piglin piglin) {
        var brain = piglin.getBrain();
        return !brain.hasMemoryValue(ATTACK_TARGET) && !brain.hasMemoryValue(MemoryModuleType.ADMIRING_ITEM)
                && !(piglin.isBaby() && brain.hasMemoryValue(MemoryModuleType.NEAREST_VISIBLE_NEMESIS))
                && (!brain.hasMemoryValue(MemoryModuleType.NEAREST_VISIBLE_ZOMBIFIED)
                        || brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_ZOMBIFIED).filter(threat -> piglin.closerThan(threat, 6.0)).isEmpty());
    }

    private static double attackRange(Mob mob) {
        return switch (mob) {
            case Axolotl ignored -> 8.0;
            case Frog ignored -> 10.0;
            case PiglinBrute ignored -> 12.0;
            default -> 16.0;
        };
    }

    private static boolean scanDue(Mob mob, long time) {
        return (time + mob.getId()) % SCAN_INTERVAL == 0;
    }

    @Nullable
    private static ServerPlayer nearest(Mob mob, Relation relation, double range) {
        return (ServerPlayer) mob.getBrain().getMemory(NEAREST_VISIBLE_LIVING_ENTITIES).orElse(NearestVisibleLivingEntities.empty())
                .findClosest(entity -> entity instanceof ServerPlayer player && matches(mob, player, relation, range)).orElse(null);
    }

    private static boolean matches(Mob mob, ServerPlayer player, Relation relation, double range) {
        if (player.isCreative() || player.isSpectator() || player.level() != mob.level() || !player.isAlive()
                || mob.distanceToSqr(player) > range * range || MorphRelations.relation(mob, player) != relation) {
            return false;
        }
        if (relation == Relation.FLEE) {
            return Sensor.isEntityTargetable(mob, player);
        }
        if (!Sensor.isEntityAttackable(mob, player)) {
            return false;
        }
        if (mob instanceof Axolotl) {
            return player.isInWaterOrBubble() && (!mob.getBrain().hasMemoryValue(MemoryModuleType.HAS_HUNTING_COOLDOWN)
                    || PlayerForms.form(player).filter(form -> form.entityType().is(EntityTypeTags.AXOLOTL_ALWAYS_HOSTILES)).isPresent());
        }
        if (mob instanceof Frog frog) {
            var brain = frog.getBrain();
            return !brain.hasMemoryValue(MemoryModuleType.HAS_HUNTING_COOLDOWN)
                    && brain.getMemory(MemoryModuleType.UNREACHABLE_TONGUE_TARGETS)
                            .filter(targets -> targets.contains(player.getUUID())).isEmpty()
                    && isFrogPrey(frog, player);
        }
        return true;
    }

    /** The native tongue uses this check for players after the Brain has selected a target. */
    public static boolean isFrogPrey(Frog frog, ServerPlayer player) {
        if (!(frog.level() instanceof ServerLevel) || player.isCreative() || player.isSpectator()
                || MorphRelations.relation(frog, player) != Relation.HOSTILE) {
            return false;
        }
        var form = PlayerForms.form(player).orElse(null);
        if (form == null || !form.speciesDimensions()) {
            return false;
        }
        var type = form.entityType();
        var dimensions = type.getDimensions();
        return (type == EntityType.SLIME || type == EntityType.MAGMA_CUBE) && type.is(EntityTypeTags.FROG_FOOD)
                && player.getBbWidth() <= dimensions.width() + 0.001F
                && player.getBbHeight() <= dimensions.height() + 0.001F;
    }

    private static boolean registered(Brain<?> brain, MemoryModuleType<?> slot) {
        return brain.checkMemory(slot, MemoryStatus.REGISTERED);
    }

    // Vanilla may replace a memory with the same target, so ownership follows the entry rather than its value.
    @SuppressWarnings("deprecation")
    private static boolean isOwned(Brain<?> brain, MemoryModuleType<?> slot) {
        return brain.getMemories().getOrDefault(slot, Optional.empty()).filter(OWNED::contains).isPresent();
    }

    @SuppressWarnings("deprecation")
    private static void rememberOwnership(Brain<?> brain, MemoryModuleType<?> slot) {
        brain.getMemories().getOrDefault(slot, Optional.empty()).ifPresent(OWNED::add);
    }
}
