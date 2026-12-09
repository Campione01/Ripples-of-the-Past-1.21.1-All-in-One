package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.ForeignMotion;

/** A player's tick and travel, for {@link ForeignMotion}: its rate before PlayerTickEvent.Pre, its travel held apart. */
@Mixin(Player.class)
public abstract class PlayerForeignMotionMixin implements ForeignMotion.Tracked {
	@Unique private final ForeignMotion.State jojo_ripples$foreignMotion = new ForeignMotion.State();

	@Override
	public ForeignMotion.State jojo_ripples$foreignMotion() {
		return jojo_ripples$foreignMotion;
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void jojo_ripples$beginForeignMotionTick(CallbackInfo ci) {
		ForeignMotion.beginTick((Player) (Object) this);
	}

	@WrapMethod(method = "travel")
	private void jojo_ripples$holdTravelApart(Vec3 input, Operation<Void> original) {
		Player self = (Player) (Object) this;
		ForeignMotion.enterTravel(self);
		try {
			original.call(input);
		}
		finally {
			ForeignMotion.exitTravel(self);
		}
	}
}
