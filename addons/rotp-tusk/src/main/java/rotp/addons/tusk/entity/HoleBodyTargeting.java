package rotp.addons.tusk.entity;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal.Flag;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.tusk.TuskAddon;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class HoleBodyTargeting {
    private static final Map<Level, Set<HoleBodyEntity>> BODIES = new IdentityHashMap<>();

    private HoleBodyTargeting() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof HoleBodyEntity body) {
            BODIES.computeIfAbsent(event.getLevel(), level -> new HashSet<>()).add(body);
        } else if (event.getEntity() instanceof Mob mob && mob instanceof Enemy
                && !(mob instanceof NeutralMob) && !(mob instanceof Piglin)
                && mob.targetSelector.getAvailableGoals().stream()
                        .noneMatch(wrapped -> wrapped.getGoal() instanceof ExposedTorsoGoal)) {
            mob.targetSelector.addGoal(2, new ExposedTorsoGoal(mob));
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof HoleBodyEntity body) {
            Set<HoleBodyEntity> bodies = BODIES.get(event.getLevel());
            if (bodies != null) {
                bodies.remove(body);
                if (bodies.isEmpty()) {
                    BODIES.remove(event.getLevel());
                }
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        BODIES.remove(event.getLevel());
    }

    @SubscribeEvent
    public static void target(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof HoleBodyEntity body && !body.canBeSeenAsEnemy()) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    public static final class ExposedTorsoGoal extends TargetGoal {
        private HoleBodyEntity chosen;

        public ExposedTorsoGoal(Mob mob) {
            super(mob, true);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        private double range() {
            double followRange = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
            return followRange > 0.0 ? followRange : 16.0;
        }

        private boolean eligible(HoleBodyEntity body) {
            LivingEntity owner = body.owner();
            double range = range();
            return owner != null
                    && body.stage() == 2
                    && body.isAlive()
                    && !body.isRemoved()
                    && owner.isAlive()
                    && mob.distanceToSqr(body) <= range * range
                    && mob.canAttack(owner)
                    && !mob.isAlliedTo(owner)
                    && TargetingConditions.forCombat().range(range).test(mob, body);
        }

        @Override
        public boolean canUse() {
            chosen = BODIES.getOrDefault(mob.level(), Set.of()).stream()
                    .filter(this::eligible)
                    .min(Comparator.comparingDouble(mob::distanceToSqr))
                    .orElse(null);
            return chosen != null;
        }

        @Override
        public boolean canContinueToUse() {
            return chosen != null && eligible(chosen) && mob.getTarget() == chosen && super.canContinueToUse();
        }

        @Override
        public void start() {
            targetMob = chosen;
            mob.setTarget(chosen);
            super.start();
        }

        @Override
        public void stop() {
            if (mob.getTarget() == chosen) {
                mob.setTarget(null);
            }
            targetMob = null;
            chosen = null;
        }
    }
}
