package rotp.addons.rokakaka;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** One treatment only. Vanilla advancement progress owns the one-time rewards. */
record Recovery(LivingEntity patient, int severeZones, boolean diseased) {
    static Recovery before(LivingEntity patient) {
        var state = RokakakaState.get(patient);
        return new Recovery(patient, severeZones(state), state.rockDiseaseStage > 0);
    }

    // Track permanent zones individually. Crazy Diamond can lift stage two in a single repair step.
    private static int severeZones(RokakakaState state) {
        int mask = 0;
        for (int i = 0; i < state.zoneSeverities.length; ++i) {
            if (state.zoneSeverities[i] == 2) mask |= 1 << i;
        }
        return mask;
    }

    void exchanged(LivingEntity subject) {
        if (subject == patient) award("recovery_exchange");
    }

    void repaired() {
        award("recovery_stand");
    }

    void shrine() {
        award("recovery_shrine");
    }

    private void award(String path) {
        if (!(patient instanceof ServerPlayer player) || !player.isAlive()) return;
        var state = RokakakaState.get(player);
        boolean lifted = (severeZones & ~severeZones(state)) != 0;
        boolean cured = diseased && state.rockDiseaseStage == 0;
        if (!lifted && !cured) return;
        var advancement = player.server.getAdvancements().get(RokakakaAddon.id(path));
        if (advancement != null) player.getAdvancements().award(advancement, "recovered");
    }
}
