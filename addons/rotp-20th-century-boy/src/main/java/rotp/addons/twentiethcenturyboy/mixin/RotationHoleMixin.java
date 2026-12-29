package rotp.addons.twentiethcenturyboy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import rotp.addons.twentiethcenturyboy.RotationHole;

@Pseudo
@Mixin(targets = "rotp.addons.tusk.entity.NailHoleEntity", remap = false)
abstract class RotationHoleMixin implements RotationHole {
}
