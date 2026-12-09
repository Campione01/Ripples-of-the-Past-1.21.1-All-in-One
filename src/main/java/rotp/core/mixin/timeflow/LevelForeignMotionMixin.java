package rotp.core.mixin.timeflow;

import java.util.Arrays;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import rotp.core.subsystems.time.ForeignMotion;

/**
 * Whose tick a motion call happens in, for {@link ForeignMotion}: an entity's, or the block entities'. Each entity's tick
 * only notes itself in the level's fields, and puts back the one it ran within.
 */
@Mixin(Level.class)
public abstract class LevelForeignMotionMixin implements ForeignMotion.TickContext {
	@Unique private Entity jojo_ripples$tickingEntity;
	@Unique private Entity[] jojo_ripples$outerTicks;
	@Unique private int jojo_ripples$outerTickDepth;
	@Unique private int jojo_ripples$blockEntityTicks;

	@Override
	public Entity jojo_ripples$tickingEntity() {
		return jojo_ripples$tickingEntity;
	}

	@Override
	public boolean jojo_ripples$tickingBlockEntities() {
		return jojo_ripples$blockEntityTicks > 0;
	}

	@ModifyVariable(method = "guardEntityTick", at = @At("HEAD"), argsOnly = true)
	private Entity jojo_ripples$enterEntityTick(Entity entity) {
		if (jojo_ripples$outerTicks == null) {
			jojo_ripples$outerTicks = new Entity[4];
		}
		else if (jojo_ripples$outerTickDepth == jojo_ripples$outerTicks.length) {
			jojo_ripples$outerTicks = Arrays.copyOf(jojo_ripples$outerTicks, jojo_ripples$outerTickDepth * 2);
		}
		jojo_ripples$outerTicks[jojo_ripples$outerTickDepth++] = jojo_ripples$tickingEntity;
		jojo_ripples$tickingEntity = entity;
		return entity;
	}

	// guardEntityTick takes any Throwable of the tick, so it returns unless it crashes the game.
	@ModifyVariable(method = "guardEntityTick", at = @At("RETURN"), argsOnly = true)
	private Entity jojo_ripples$exitEntityTick(Entity entity) {
		if (jojo_ripples$outerTickDepth > 0) {
			jojo_ripples$tickingEntity = jojo_ripples$outerTicks[--jojo_ripples$outerTickDepth];
			jojo_ripples$outerTicks[jojo_ripples$outerTickDepth] = null;
		}
		return entity;
	}

	@WrapMethod(method = "tickBlockEntities")
	private void jojo_ripples$noteBlockEntities(Operation<Void> original) {
		// The level's entities have ticked: one a caught crash cut short does not stay noted.
		if (jojo_ripples$outerTickDepth > 0) {
			Arrays.fill(jojo_ripples$outerTicks, null);
			jojo_ripples$outerTickDepth = 0;
			jojo_ripples$tickingEntity = null;
		}
		jojo_ripples$blockEntityTicks++;
		try {
			original.call();
		}
		finally {
			jojo_ripples$blockEntityTicks--;
		}
	}
}
