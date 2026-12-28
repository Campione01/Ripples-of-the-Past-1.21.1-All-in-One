package rotp.addons.sbrextras.camp;

import java.util.Comparator;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.sbrextras.ExtrasAddon;

public final class CampEvents {
    public static final String RESIDENT = ExtrasAddon.MOD_ID + ".camp_mob";
    public static final String RIDER = ExtrasAddon.MOD_ID + ".rides_horse";
    public static final ResourceLocation RIDER_SPEED = ExtrasAddon.id("camp_rider_speed");
    public static final String HOME = ExtrasAddon.MOD_ID + ".camp_home";

    private CampEvents() {}

    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof PathfinderMob mob)
                || !mob.getTags().contains(RESIDENT)) {
            return;
        }
        var data = mob.getPersistentData();
        if (!data.contains(HOME)) {
            data.putLong(HOME, mob.blockPosition().asLong());
        }
        mob.restrictTo(BlockPos.of(data.getLong(HOME)), 12);
        if (mob.goalSelector.getAvailableGoals().stream().noneMatch(goal -> goal.getGoal() instanceof ReturnHome)) {
            mob.goalSelector.addGoal(5, new ReturnHome(mob));
        }
    }

    private static final class ReturnHome extends MoveTowardsRestrictionGoal {
        ReturnHome(PathfinderMob mob) {
            super(mob, 1.0);
        }
    }

    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) {
            return;
        }
        if (mob.tickCount % 20 == 1 && mob.getTags().contains(RIDER) && !mob.isPassenger() && !mob.isSleeping()) {
            mob.level().getEntitiesOfClass(AbstractHorse.class, mob.getBoundingBox().inflate(3.0),
                    horse -> horse.isAlive() && !horse.isVehicle() && horse.getOwnerUUID() == null)
                    .stream().min(Comparator.comparingDouble(horse -> mob.distanceToSqr(horse)))
                    .ifPresent(mob::startRiding);
        }
        if (mob instanceof AbstractHorse horse) {
            rideHorse(horse);
        }
    }

    private static void rideHorse(AbstractHorse horse) {
        var speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
        var current = speed.getModifier(RIDER_SPEED);
        if (!(horse.getControllingPassenger() instanceof Mob rider) || !rider.getTags().contains(RIDER)) {
            if (current != null) {
                speed.removeModifier(RIDER_SPEED);
            }
            return;
        }
        var target = rider.getTarget();
        double bonus = target != null && rider.distanceToSqr(target) > 100.0 ? 1.4 : 1.0;
        if (current == null || current.amount() != bonus) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(RIDER_SPEED, bonus,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        if (!horse.onGround()) {
            return;
        }
        var motion = horse.getDeltaMovement();
        if (horse.isJumping() && motion.y <= 0) {
            horse.setIsJumping(false);
        }
        if (!horse.isJumping() && horse.horizontalCollision && horse.getNavigation().isInProgress()) {
            float jump = (float) horse.getAttributeValue(Attributes.JUMP_STRENGTH) + horse.getJumpBoostPower();
            float yaw = horse.getYRot() * Mth.DEG_TO_RAD;
            horse.setDeltaMovement(motion.x - 0.4F * Mth.sin(yaw), jump, motion.z + 0.4F * Mth.cos(yaw));
            horse.setIsJumping(true);
            horse.hasImpulse = true;
            CommonHooks.onLivingJump(horse);
            horse.playSound(SoundEvents.HORSE_JUMP, 0.4F, 1.0F);
        }
    }
}
