package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import rotp.core.api.damage.LimitBreakingHits;

@Pseudo
@Mixin(targets = "dev.xkmc.youkaishomecoming.content.entity.characters.rumia.RumiaEntity", remap = false)
abstract class YoukaiRumiaMixin {
	// The answer lent to a creature's own code would let the blow skip her EX form.
	@WrapOperation(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/damagesource/DamageSource;is(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean jojo_ripples$ownTag(DamageSource source, TagKey<DamageType> tag, Operation<Boolean> original) {
		return LimitBreakingHits.baseCheck(source, () -> original.call(source, tag));
	}
}
