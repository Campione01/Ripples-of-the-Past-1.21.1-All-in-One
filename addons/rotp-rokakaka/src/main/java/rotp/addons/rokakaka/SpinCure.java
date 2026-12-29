package rotp.addons.rokakaka;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.compat.TuskSpinApi;

final class SpinCure {
    private SpinCure() {}

    static boolean spinning(LivingEntity eater) {
        return TuskSpinApi.isInfiniteSpinning(eater);
    }

    static void clear(LivingEntity eater) {
        TuskSpinApi.clearInfiniteSpin(eater);
    }
}
