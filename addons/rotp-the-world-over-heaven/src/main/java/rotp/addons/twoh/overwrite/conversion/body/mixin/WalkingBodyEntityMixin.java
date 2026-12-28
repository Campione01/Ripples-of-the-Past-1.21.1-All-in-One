package rotp.addons.twoh.overwrite.conversion.body.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.body.BodyFooting;
import rotp.addons.twoh.overwrite.conversion.body.BodyGuest;
import rotp.addons.twoh.overwrite.conversion.body.BodyTouch;
import rotp.addons.twoh.overwrite.conversion.body.Ride;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;

/** What walks about as a block pushes nobody as a creature does; one stands on it, runs against it and is touched by it. */
@Mixin(Entity.class)
abstract class WalkingBodyEntityMixin implements BodyGuest {
    @Shadow public int tickCount;
    @Shadow private Vec3 position;
    @Shadow private AABB bb;
    @Shadow @Nullable private BlockState inBlockState;
    @Shadow public double xo;
    @Shadow public double yo;
    @Shadow public double zo;
    @Shadow public double xOld;
    @Shadow public double yOld;
    @Shadow public double zOld;

    @Unique private int twoh$touchedBlocksAt = -2;
    @Unique private int twoh$burntAt = -1;
    @Unique @Nullable private Ride twoh$ride;

    /** Whoever has its turn after the walking block felt its blocks in the last tick. */
    @Override
    public boolean twoh$touchesBlocks() {
        return tickCount - twoh$touchedBlocksAt <= 1;
    }

    @Override
    @Nullable
    public Ride twoh$ride() {
        return twoh$ride;
    }

    @Override
    public void twoh$ride(@Nullable Ride ride) {
        twoh$ride = ride;
    }

    @Override
    public void twoh$burn() {
        twoh$burntAt = tickCount;
    }

    @Override
    public void twoh$inCell(Vec3 way, BlockPos cell, BlockState block, Runnable deed) {
        Vec3 place = position;
        AABB box = bb;
        BlockState standsIn = inBlockState;
        Vec3 shifted = place.add(way);
        position = shifted;
        bb = box.move(way);
        twoh$shiftFormer(way, 1);
        if (cell.equals(BlockPos.containing(shifted))) inBlockState = block;
        try {
            deed.run();
        }
        finally {
            // The block may have put it somewhere else.
            boolean stays = position == shifted;
            bb = stays ? box : bb.move(way.reverse());
            position = stays ? place : position.subtract(way);
            inBlockState = stays ? standsIn : null;
            twoh$shiftFormer(way, -1);
        }
    }

    @Unique
    private void twoh$shiftFormer(Vec3 way, int sign) {
        xo += way.x * sign;
        yo += way.y * sign;
        zo += way.z * sign;
        xOld += way.x * sign;
        yOld += way.y * sign;
        zOld += way.z * sign;
    }

    @Inject(method = "checkInsideBlocks", at = @At("HEAD"))
    private void twoh$touchBlocks(CallbackInfo callback) {
        twoh$touchedBlocksAt = tickCount;
    }

    @Inject(method = "checkInsideBlocks", at = @At("TAIL"))
    private void twoh$touchWalkingBlocks(CallbackInfo callback) {
        BodyTouch.touch((Entity) (Object) this);
    }

    /** A settled block does nothing to the being it is: neither its water, its fire nor its thorns. */
    @WrapOperation(method = "checkInsideBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState twoh$isNotInItsOwnBlock(Level level, BlockPos pos, Operation<BlockState> original) {
        return Walkers.isOwnCell((Entity) (Object) this, pos) ? Blocks.AIR.defaultBlockState() : original.call(level, pos);
    }

    @WrapOperation(method = {"updateFluidOnEyes", "updateFluidHeightAndDoFluidPushing()V"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState twoh$isNotInItsOwnFluid(Level level, BlockPos pos, Operation<FluidState> original) {
        return Walkers.isOwnCell((Entity) (Object) this, pos) ? Fluids.EMPTY.defaultFluidState() : original.call(level, pos);
    }

    /** Nobody is the weight on the plate or the foot in the wire that he is himself. */
    @ModifyReturnValue(method = "isIgnoringBlockTriggers", at = @At("RETURN"))
    private boolean twoh$doesNotPressItself(boolean ignores) {
        return ignores || Walkers.isOwnCell((Entity) (Object) this, ((Entity) (Object) this).blockPosition());
    }

    /** The game takes the fire from whoever stands in none, and sees only the fire of the world. */
    @ModifyExpressionValue(method = "move", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;noneMatch(Ljava/util/function/Predicate;)Z"))
    private boolean twoh$standsInWalkingFire(boolean standsInNone) {
        return standsInNone && twoh$burntAt != tickCount;
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void twoh$blockPushesNobody(Entity other, CallbackInfo callback) {
        if (WalkingForms.of((Entity) (Object) this) != null || WalkingForms.of(other) != null) callback.cancel();
    }

    @Inject(method = "canBeHitByProjectile", at = @At("HEAD"), cancellable = true)
    private void twoh$stopsShotsWhenSolid(CallbackInfoReturnable<Boolean> result) {
        WalkingForm form = WalkingForms.of((Entity) (Object) this);
        if (form == null) return;
        WalkingBody body = Walkers.bodyOf((Entity) (Object) this);
        if (body == null || !body.holdsOthersUp()) result.setReturnValue(false);
    }

    @ModifyReturnValue(method = "canBeCollidedWith", at = @At("RETURN"))
    private boolean twoh$holdsOthersUp(boolean solid) {
        if (solid) return true;
        WalkingBody body = Walkers.bodyOf((Entity) (Object) this);
        return body != null && body.holdsOthersUp();
    }

    @ModifyReturnValue(method = "canCollideWith", at = @At("RETURN"))
    private boolean twoh$runsAgainstWalkingBlock(boolean collides, Entity other) {
        return collides && !BodyFooting.passes((Entity) (Object) this, other);
    }

    @Inject(method = "checkSupportingBlock", at = @At("TAIL"))
    private void twoh$standOnWalkingBlock(boolean onGround, @Nullable Vec3 movement, CallbackInfo callback) {
        BodyFooting.stand((Entity) (Object) this, onGround);
    }

    @ModifyExpressionValue(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState twoh$walksOnWalkingBlock(BlockState block) {
        return BodyFooting.under((Entity) (Object) this, block);
    }

    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;stepOn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V"))
    private void twoh$stepOnWalkingBlock(Block block, Level level, BlockPos pos, BlockState state, Entity entity, Operation<Void> original) {
        WalkingBody body = BodyFooting.carrier(entity);
        if (body == null) original.call(block, level, pos, state, entity);
        else BodyFooting.onItsBlock(body, entity, pos, () -> original.call(block, level, pos, state, entity));
    }

    @ModifyExpressionValue(method = {"getBlockJumpFactor", "getBlockSpeedFactor"}, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState twoh$slowedByWalkingBlock(BlockState below) {
        return BodyFooting.under((Entity) (Object) this, below);
    }
}
