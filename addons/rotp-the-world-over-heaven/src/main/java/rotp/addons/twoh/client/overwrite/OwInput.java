package rotp.addons.twoh.client.overwrite;

import java.util.Objects;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;

/** The keys he has saved for the inputs of the overwrite slot, as the core's own control list keeps them on this client. */
public final class OwInput {
    private OwInput() {}

    /** Once the controls are read: a key he saved for the input that is gone is changed and saved as what it is now. */
    public static void renewSavedKeys() {
        ClientControlScheme own = AllControlSchemes.getForPowerType(TheWorldOverHeavenAddon.TWOH.get());
        if (own == null) {
            return;
        }
        boolean renewed = false;
        for (ClientControlScheme.MoveGroup group : own.moveGroups.values()) {
            renewed |= OwBinds.renewHeld(group.binds, OwInput::sameKey);
        }
        if (renewed) {
            AllControlSchemes.save(own);
        }
    }

    private static boolean sameKey(Bind one, Bind other) {
        return one.input != null && other.input != null && Objects.equals(one.input.getKey(), other.input.getKey())
                && one.input.getKeyModifier() == other.input.getKeyModifier();
    }
}
