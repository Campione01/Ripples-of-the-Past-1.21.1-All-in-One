package rotp.addons.twentiethcenturyboy;

import rotp.addons.tusk.compat.TuskSpinApi;

final class SpinPause {
    private SpinPause() {}

    static void register() {
        TuskSpinApi.registerInfiniteSpinPause(TwentiethCenturyBoyAddon::defending);
    }
}
