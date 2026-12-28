package rotp.addons.twentiethcenturyboy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import rotp.addons.twentiethcenturyboy.RotationNail;

@Pseudo
@Mixin(targets = "rotp.addons.tusk.entity.NailEntity", remap = false)
abstract class RotationNailMixin implements RotationNail {
}
