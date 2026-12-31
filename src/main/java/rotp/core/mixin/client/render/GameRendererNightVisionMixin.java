package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import rotp.core.client.NightVisionView;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;

/**
 * How bright Night Vision is for whoever has it by nature: as much as a potion's until its last ten seconds. Iris asks this
 * for its nightVision uniform without asking for the effect, so every shader pack gets it too.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererNightVisionMixin {
	// vanilla reads the effect's rest of time, and there is no effect
	@WrapMethod(method = "getNightVisionScale")
	private static float jojo_ripples$nativeNightVision(LivingEntity being, float partialTick, Operation<Float> original) {
		return NightVisionView.seesInTheDark(being) ? 1.0F : original.call(being, partialTick);
	}
}
