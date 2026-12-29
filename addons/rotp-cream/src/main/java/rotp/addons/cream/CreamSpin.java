package rotp.addons.cream;

import rotp.addons.cream.entity.CreamEntity;
import rotp.addons.tusk.compat.TuskSpinApi;

final class CreamSpin {
    private CreamSpin() {}

    static void register() {
        // The dash flies the same closed ball, for a second.
        TuskSpinApi.registerInfiniteSpinShelter(user -> {
            var mode = CreamEntity.voidModeOf(user);
            return mode == CreamEntity.VoidMode.BALL || mode == CreamEntity.VoidMode.DASH;
        });
    }
}
