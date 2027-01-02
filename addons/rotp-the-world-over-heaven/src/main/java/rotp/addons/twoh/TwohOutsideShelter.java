package rotp.addons.twoh;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.time.TwohPowerImmunity;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.power.OutsideForces.Shelter;

/** The owner, R778: commands sent by others and kills by other mods' code are negated, whoever is proof against others' powers. */
final class TwohOutsideShelter implements OutsideForces.Provider {
    @Override
    public @Nullable Shelter shelter(ServerPlayer player) {
        return TwohPowerImmunity.hasPowerImmunity(player) ? Shelter.HARM : null;
    }

    /**
     * As a negation is shown, with its cue, but by nobody: of a write on oneself only the flame flares up, which nobody can
     * tell from the aura he wears with his Stand out. Without a writer the air round him is bent too.
     */
    @Override
    public void show(ServerPlayer player) {
        TwohWriteFx.show(player.serverLevel(), player, player.position(), "negation", null);
        TwohVoice.overwriteSound(player.serverLevel(), player.position(), TwohVoice.WriteSound.NEGATE);
    }
}
