package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(TridentItem.class)
public abstract class TridentItemTimeFlowMixin {
	@WrapOperation(method = "releaseUsing", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;push(DDD)V"), require = 1)
	private void jojo_ripples$riptideAtRate(Player player, double x, double y, double z, Operation<Void> original) {
		Vec3 push = TimeFlowPlayerActions.impulseInMotionUnits(player, new Vec3(x, y, z));
		original.call(player, push.x, push.y, push.z);
	}
}
