package rotp.addons.twoh.overwrite.conversion.relations;

import java.util.EnumSet;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.conversion.interop.mixin.MorphPhantomFlightAccessor;

final class MorphRelationGoals {
    private MorphRelationGoals() {}

    static void install(Mob mob) {
        if (!(mob instanceof IronGolem) && mob.targetSelector.getAvailableGoals().stream()
                .noneMatch(wrapped -> wrapped.getGoal() instanceof AttackMorph)) {
            mob.targetSelector.addGoal(3, new AttackMorph(mob));
        }
        if (mob instanceof PathfinderMob pathfinder && mob.goalSelector.getAvailableGoals().stream()
                .noneMatch(wrapped -> wrapped.getGoal() instanceof AvoidMorph)) {
            mob.goalSelector.addGoal(1, new AvoidMorph(pathfinder));
        } else if (mob instanceof Phantom phantom && mob.goalSelector.getAvailableGoals().stream()
                .noneMatch(wrapped -> wrapped.getGoal() instanceof AvoidFlyingMorph)) {
            mob.goalSelector.addGoal(0, new AvoidFlyingMorph(phantom));
        }
    }

    private static final class AttackMorph extends NearestAttackableTargetGoal<ServerPlayer> {
        private AttackMorph(Mob mob) {
            super(mob, ServerPlayer.class, 8, true, false, target -> target instanceof ServerPlayer player
                    && !player.isCreative() && !player.isSpectator()
                    && MorphRelations.relation(mob, player) == MorphRelations.Relation.HOSTILE);
        }

        @Override
        public boolean canUse() {
            return MorphRelations.anyoneTransformed() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return mob.getTarget() instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()
                    && MorphRelations.relation(mob, player) == MorphRelations.Relation.HOSTILE
                    && super.canContinueToUse();
        }
    }

    private static final class AvoidMorph extends AvoidEntityGoal<ServerPlayer> {
        private AvoidMorph(PathfinderMob mob) {
            super(mob, ServerPlayer.class, 8, 1.1, 1.4, target -> target instanceof ServerPlayer player
                    && !player.isCreative() && !player.isSpectator()
                    && MorphRelations.relation(mob, player) == MorphRelations.Relation.FLEE);
        }

        @Override
        public boolean canUse() {
            return MorphRelations.anyoneTransformed() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return toAvoid != null && !toAvoid.isCreative() && !toAvoid.isSpectator()
                    && MorphRelations.relation(mob, toAvoid) == MorphRelations.Relation.FLEE
                    && super.canContinueToUse();
        }

        @Override
        public void stop() {
            if (pathNav.getPath() == path) {
                pathNav.stop();
            }
            super.stop();
        }
    }

    private static final class AvoidFlyingMorph extends Goal {
        private static final double FEAR_RANGE = 16.0;
        private final Phantom phantom;
        private ServerPlayer threat;

        private AvoidFlyingMorph(Phantom phantom) {
            this.phantom = phantom;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            threat = MorphRelations.anyoneTransformed()
                    ? MorphRelations.nearby(phantom, MorphRelations.Relation.FLEE, FEAR_RANGE) : null;
            return threat != null;
        }

        @Override
        public boolean canContinueToUse() {
            return threat != null && !threat.isCreative() && !threat.isSpectator()
                    && phantom.distanceToSqr(threat) < FEAR_RANGE * FEAR_RANGE
                    && MorphRelations.relation(phantom, threat) == MorphRelations.Relation.FLEE;
        }

        @Override
        public void start() {
            tick();
        }

        @Override
        public void tick() {
            Vec3 displacement = phantom.position().subtract(threat.position());
            Vec3 away = new Vec3(displacement.x, 0.0, displacement.z).normalize();
            if (away.lengthSqr() < 1.0E-6) {
                away = new Vec3(1.0, 0.0, 0.0);
            }
            ((MorphPhantomFlightAccessor) phantom).twoh$setMorphFlightTarget(
                    phantom.position().add(away.scale(12.0)).add(0.0, 2.0, 0.0));
        }

        @Override
        public void stop() {
            threat = null;
        }
    }
}
