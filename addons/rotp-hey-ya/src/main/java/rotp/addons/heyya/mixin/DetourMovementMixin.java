package rotp.addons.heyya.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.heyya.Detour;

@Mixin(Entity.class)
abstract class DetourMovementMixin {
    @Shadow protected Vec3 stuckSpeedMultiplier;
    @Unique private boolean heyYa$brush;

    // Vanilla stores the multiplier for the next move. Check the advice then, so activating
    // inside a web works immediately and unrelated traps retain their own multipliers.
    @Inject(method = "makeStuckInBlock", at = @At("TAIL"))
    private void heyYa$rememberBrush(BlockState state, Vec3 motionMultiplier, CallbackInfo info) {
        heyYa$brush = state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH);
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void heyYa$passThroughBrush(MoverType type, Vec3 movement, CallbackInfo info) {
        if (heyYa$brush) {
            heyYa$brush = false;
            if (Detour.assisted((Entity) (Object) this)) stuckSpeedMultiplier = Vec3.ZERO;
        }
    }

    @ModifyReturnValue(method = "getBlockSpeedFactor", at = @At("RETURN"))
    private float heyYa$ignoreSlowingGround(float factor) {
        return factor < 1.0F && Detour.assisted((Entity) (Object) this) ? 1.0F : factor;
    }
}
