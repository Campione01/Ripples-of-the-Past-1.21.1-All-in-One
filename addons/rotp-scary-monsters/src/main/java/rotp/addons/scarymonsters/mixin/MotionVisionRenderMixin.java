package rotp.addons.scarymonsters.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.scarymonsters.client.MotionVisionClient;

@Mixin(EntityRenderDispatcher.class)
abstract class MotionVisionRenderMixin {
    // Skipped here rather than in a render event, so a still creature leaves no shadow, name or hitbox behind either.
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void scaryMonsters$hideStillCreatures(E entity, Frustum frustum, double cameraX,
            double cameraY, double cameraZ, CallbackInfoReturnable<Boolean> callback) {
        if (MotionVisionClient.hides(entity)) callback.setReturnValue(false);
    }
}
