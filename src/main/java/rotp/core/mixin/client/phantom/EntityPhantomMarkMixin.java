package rotp.core.mixin.client.phantom;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.Entity;
import rotp.core.client.phantom.PhantomMark;

/** A phantom of a moment equals only itself: the game calls two entities equal when their int ids are. */
@Mixin(Entity.class)
public abstract class EntityPhantomMarkMixin implements PhantomMark.Marked {
	@Unique
	private boolean jojo_ripples$phantom;

	@Override
	public void jojo_ripples$markPhantom() {
		jojo_ripples$phantom = true;
	}

	@Override
	public boolean jojo_ripples$isPhantom() {
		return jojo_ripples$phantom;
	}

	@Inject(method = "equals", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$phantomEqualsItself(Object other, CallbackInfoReturnable<Boolean> cir) {
		if (!PhantomMark.any) {
			return;
		}
		if (jojo_ripples$phantom || PhantomMark.isMarked(other)) {
			cir.setReturnValue((Object) this == other);
		}
	}
}
