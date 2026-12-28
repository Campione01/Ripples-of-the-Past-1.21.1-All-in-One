package rotp.addons.tubularbells;

import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

/** Loaded only when Stand-Bearing Creatures is installed. */
final class MobIntegration {
    private MobIntegration() {}

    static void register() {
        MobStandTactics.register(TubularBellsAddon.STAND_ID, new MobBellTactic());
    }
}
