package rotp.addons.anubis.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.anubis.ground.GroundKeeper;

/**
 * Whoever lays a thing down keeps their own when the level says that it has not got it. The sword it has, only not as the item that was
 * brought. That item must not join and go by itself either: whoever keeps the world of this very tick, to turn time back to it, would
 * keep an empty one, and the game refuses to make that again.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @ModifyReturnValue(method = "addEntity", at = @At("RETURN"))
    private boolean anubis$hasTheSwordOfIt(boolean added, Entity thing) {
        return added || GroundKeeper.hasSetDown(thing);
    }
}
