package rotp.addons.tusk.state;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.SurfacePath;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.api.world.StandingPlaces;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class HoleRecall {
    public static final double RANGE = 2.0;

    private static LivingEntity clientUser;
    private static Entity clientTarget;
    private static Level clientLevel;
    private static long clientTick = Long.MIN_VALUE;
    private static int clientHole = -1;
    private static int clientStage;

    private HoleRecall() {}

    public static void clearClientSelection() {
        clientUser = null;
        clientTarget = null;
        clientLevel = null;
        clientTick = Long.MIN_VALUE;
        clientHole = -1;
    }

    private static HoleControl control(LivingEntity user) {
        TuskState state = TuskAddon.state(user);
        StandPower power = StandPower.get(user);
        if (state == null || state.getAct() != TuskAddon.ACT_3 || state.isChangingAct()
                || !user.isAlive() || power == null || power.getPowerType() != TuskAddon.TUSK.get() || !power.isSummoned()) {
            return null;
        }
        boolean client = user.level().isClientSide();
        if (!client && !(power.getSummonedStandEntity() instanceof TuskEntity stand && !stand.isManuallyControlled())) {
            return null;
        }
        HoleControl control = state.holes();
        NailHoleEntity hole = control.hole();
        if (!control.active() || hole == null || hole.isRemoved() || hole.level() != user.level()
                || hole.getAct() != TuskAddon.ACT_3 || !hole.ownedBy(user) || !HoleControl.withinRange(user, hole, control.anchor())) {
            return null;
        }
        NailHoleEntity entry = control.entryHole();
        return (client ? control.entryId() >= 0 : entry != null && !entry.isRemoved()) ? control : null;
    }

    private static boolean eligible(LivingEntity user, Entity target) {
        return target != user && target.isAlive() && !target.isRemoved() && !target.isSpectator()
                && !(target instanceof NailHoleEntity) && !(target instanceof NailEntity)
                && !(target instanceof HoleBodyEntity) && !(target instanceof StandEntity)
                && (target instanceof LivingEntity || target instanceof ItemEntity || target.isPickable())
                && (user.level().isClientSide() || !HoleRecallTransit.busy(target));
    }

    public static Entity selected(LivingEntity user) {
        HoleControl control = control(user);
        Level level = user.level();
        if (control == null) {
            if (level.isClientSide()) {
                clearClientSelection();
            }
            return null;
        }
        if (level.isClientSide() && clientUser == user && clientLevel == level && clientTick == level.getGameTime()
                && clientHole == control.id() && clientStage == control.stage()) {
            return clientTarget != null && !clientTarget.isRemoved() ? clientTarget : null;
        }

        NailHoleEntity hole = control.hole();
        Vec3 start = control.eye();
        double range = RANGE * StandUserSize.moveSizeScale(user);
        Vec3 end = start.add(control.look().scale(2.0 * range));
        BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        if (block.getType() == HitResult.Type.BLOCK) {
            end = block.getLocation();
        }
        Entity best = null;
        double nearest = start.distanceToSqr(end);
        for (Entity target : level.getEntities(user, hole.getBoundingBox().inflate(range),
                candidate -> eligible(user, candidate) && SurfacePath.distanceToBox(hole.position(), candidate.getBoundingBox()) <= range)) {
            AABB box = target.getBoundingBox().inflate(Math.max(0.08, target.getPickRadius()));
            double distance = box.contains(start) ? 0.0 : box.clip(start, end).map(start::distanceToSqr).orElse(Double.POSITIVE_INFINITY);
            if (distance < nearest) {
                nearest = distance;
                best = target;
            }
        }
        if (level.isClientSide()) {
            clientUser = user;
            clientLevel = level;
            clientTick = level.getGameTime();
            clientHole = control.id();
            clientStage = control.stage();
            clientTarget = best;
        }
        return best;
    }

    public static Vec3 destination(LivingEntity user, Entity target, NailHoleEntity entry) {
        Level level = user.level();
        EntityDimensions dimensions = target.getDimensions(Pose.STANDING);
        double radius = Math.max(1.15 + dimensions.width() / 2.0F, (user.getBbWidth() + dimensions.width()) / 2.0F + 0.2);
        for (double extra : new double[]{0.0, 0.75, 1.5}) {
            for (int direction = 0; direction < 8; direction++) {
                double angle = direction * Math.PI / 4.0;
                Vec3 candidate = entry.position().add(Math.sin(angle) * (radius + extra), 0.3, Math.cos(angle) * (radius + extra));
                if (!FinishedChunks.isReady(level, BlockPos.containing(candidate))) {
                    continue;
                }
                BlockHitResult ground = level.clip(new ClipContext(candidate, candidate.add(0.0, -2.0, 0.0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
                if (ground.getType() != HitResult.Type.BLOCK || ground.getDirection() != Direction.UP) {
                    continue;
                }
                Vec3 surface = ground.getLocation();
                Vec3 pos = surface.add(0.0, 0.02, 0.0);
                AABB box = dimensions.makeBoundingBox(pos);
                if (SurfacePath.distanceToBox(entry.position(), box) > 1.05 && !box.intersects(user.getBoundingBox())
                        && StandingPlaces.canStand(level, target, dimensions, surface, target.getY())
                        && StandingPlaces.isClear(level, target, dimensions, pos, target.getY())) {
                    return pos;
                }
            }
        }
        return null;
    }

    public static boolean recall(LivingEntity user) {
        if (user.level().isClientSide()) {
            return false;
        }
        HoleControl control = control(user);
        if (control == null) {
            return false;
        }
        Entity target = selected(user);
        if (target == null) {
            return false;
        }
        NailHoleEntity hole = control.hole();
        NailHoleEntity entry = control.entryHole();
        Vec3 exit = destination(user, target, entry);
        if (exit == null || !HoleRecallTransit.begin(user, target, hole, entry, exit)) {
            return false;
        }
        Vec3 origin = hole.position();
        user.level().playSound(null, origin.x, origin.y, origin.z, TuskAddon.TUSK_HOLE_GRAB.get(), user.getSoundSource());
        return true;
    }

    public static void commit(LivingEntity user, Entity target, NailHoleEntity hole, Vec3 exit) {
        if (target instanceof Player player && player.hasData(TuskAddon.TUSK_STATE)) {
            TuskAddon.state(player).holes().stop(true);
        }
        target.stopRiding();
        target.ejectPassengers();
        if (target instanceof ServerPlayer player) {
            player.connection.teleport(exit.x, exit.y, exit.z, player.getYRot(), player.getXRot());
        } else {
            target.teleportTo(exit.x, exit.y, exit.z);
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0F;
        target.hurtMarked = true;
        if (target instanceof LivingEntity living) {
            for (int hit = 0; hit < 3 && living.isAlive(); hit++) {
                hole.hurtContact(user, living);
            }
        }
        user.level().playSound(null, exit.x, exit.y, exit.z, TuskAddon.TUSK_HOLE_WARP.get(), user.getSoundSource());
    }
}
