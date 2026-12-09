package rotp.core.mixin.timeflow;

import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import rotp.core.subsystems.time.ForeignMotion;

/** Whose tick a motion call happens in, for {@link ForeignMotion}: an entity's, or the block entities'. */
@Mixin(Level.class)
public abstract class LevelForeignMotionMixin {
	@WrapMethod(method = "guardEntityTick")
	private void jojo_ripples$noteTickingEntity(Consumer<Entity> tick, Entity entity, Operation<Void> original) {
		Entity previous = ForeignMotion.enterEntityTick(entity);
		try {
			original.call(tick, entity);
		}
		finally {
			ForeignMotion.exitEntityTick(previous);
		}
	}

	@WrapMethod(method = "tickBlockEntities")
	private void jojo_ripples$noteBlockEntities(Operation<Void> original) {
		ForeignMotion.enterBlockEntities();
		try {
			original.call();
		}
		finally {
			ForeignMotion.exitBlockEntities();
		}
	}
}
