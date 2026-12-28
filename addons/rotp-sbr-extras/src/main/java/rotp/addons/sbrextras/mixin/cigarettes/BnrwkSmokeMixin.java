package rotp.addons.sbrextras.mixin.cigarettes;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sbrextras.ExtrasMixinPlugin;
import rotp.addons.sbrextras.cigarettes.SmokeOriginBridge;

@Pseudo
@Mixin(targets = "rotp.addons.bnrwk.BnrwkAbility", remap = false)
public abstract class BnrwkSmokeMixin {
    @WrapOperation(method = ExtrasMixinPlugin.SMOKE_BOMB,
            at = @At(value = "INVOKE", ordinal = 0, target = ExtrasMixinPlugin.ADD_ENTITY))
    private static boolean extras$smokeOrigin(ServerLevel level, Entity entity, Operation<Boolean> add) {
        boolean added = add.call(level, entity);
        if (added && entity instanceof AreaEffectCloud cloud && cloud.getOwner() instanceof Player player) {
            SmokeOriginBridge.onCast(player, cloud.position());
        }
        return added;
    }
}
