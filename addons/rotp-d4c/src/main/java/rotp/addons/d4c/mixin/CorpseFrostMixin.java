package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.d4c.D4CCorpseTravel;

@Mixin(LivingEntity.class)
abstract class CorpseFrostMixin {
    @WrapWithCondition(method = "tryAddFrost", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/attributes/AttributeInstance;addTransientModifier("
                    + "Lnet/minecraft/world/entity/ai/attributes/AttributeModifier;)V"))
    private boolean d4c$allowFrostSlowdown(AttributeInstance speed, AttributeModifier frost) {
        return !D4CCorpseTravel.ignoresBlockDrag((LivingEntity) (Object) this);
    }
}
