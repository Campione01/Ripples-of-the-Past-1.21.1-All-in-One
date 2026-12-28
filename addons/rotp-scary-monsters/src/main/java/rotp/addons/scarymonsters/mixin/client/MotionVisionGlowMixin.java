package rotp.addons.scarymonsters.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.client.MotionVisionClient;
import rotp.addons.scarymonsters.vision.MotionVisionRules;

@Mixin(LevelRenderer.class)
abstract class MotionVisionGlowMixin {
    // Asked anew for each frame and nothing is set on the creature, so a glow it has for another reason outlasts this one.
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean scaryMonsters$outlineMovingCreatures(Minecraft minecraft, Entity entity, Operation<Boolean> original) {
        return original.call(minecraft, entity) || MotionVisionClient.outlines(entity);
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I"))
    private int scaryMonsters$outlineColour(Entity entity, Operation<Integer> original) {
        return MotionVisionClient.outlines(entity) ? MotionVisionRules.OUTLINE_RGB : original.call(entity);
    }
}
