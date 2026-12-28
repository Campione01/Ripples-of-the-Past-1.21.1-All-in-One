package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.stand.StandUserSize;

/** A temporary morph changes the player's box and Stand placement, not the innate species used for reach. */
@Mixin(value = StandUserSize.class, remap = false)
abstract class MorphStandScaleMixin {
    @ModifyExpressionValue(method = "measure", at = @At(value = "INVOKE",
            target = "Lrotp/core/mixin/entity_like_player/npc/LivingEntityAccessor;jojo_ripples$defaultDimensions(Lnet/minecraft/world/entity/Pose;)Lnet/minecraft/world/entity/EntityDimensions;"))
    private static EntityDimensions twoh$playerSpecies(EntityDimensions dimensions,
            @Local(argsOnly = true) LivingEntity user) {
        if (user instanceof Player player && PlayerForms.form(player).filter(form -> form.speciesDimensions()
                && ConversionMorphs.SOURCE.equals(form.source())).isPresent()) {
            return player.getType().getDimensions();
        }
        return dimensions;
    }
}
