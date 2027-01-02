package rotp.addons.wired;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.api.world.FinishedChunks;

final class WiredHookTransit {
    private WiredHookTransit() {}

    static boolean transfer(Entity target, Vec3 exit) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) {
            return false;
        }
        // A wide passenger may need to land above the block containing the bait.
        Vec3 feet = exit.add(0, 0.2, 0);
        if (!clear(level, target, feet)) {
            feet = new Vec3(exit.x, Math.floor(exit.y) + 1.01, exit.z);
            if (!clear(level, target, feet)) {
                return false;
            }
        }
        if (target.isPassenger()) {
            target.stopRiding();
            if (target.isPassenger()) {
                return false;
            }
        }
        target.teleportTo(feet.x, feet.y, feet.z);
        target.setDeltaMovement(0, 0.2, 0);
        target.hurtMarked = true;
        target.resetFallDistance();
        if (target instanceof ItemEntity item) {
            item.setNoPickUpDelay();
        }
        level.sendParticles(ParticleTypes.SPLASH, feet.x, feet.y, feet.z, 12, 0.3, 0.1, 0.3, 0.15);
        level.playSound(null, BlockPos.containing(feet), SoundEvents.FISHING_BOBBER_SPLASH,
                target.getSoundSource(), 0.9F, 1.0F);
        return true;
    }

    private static boolean clear(ServerLevel level, Entity target, Vec3 feet) {
        Vec3 offset = feet.subtract(target.position());
        // A mount brings its riders through with it, and each of them needs room at the exit too.
        return target.getSelfAndPassengers().allMatch(body -> room(level, body, body.getBoundingBox().move(offset)))
                && !BlinkLanding.refusesLanding(level, target, feet);
    }

    private static boolean room(ServerLevel level, Entity body, AABB box) {
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(box)
                && FinishedChunks.areReadyForCollision(level, BlockPos.containing(box.minX, box.minY, box.minZ),
                    BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && level.noCollision(body, box);
    }
}
