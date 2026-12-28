package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.function.BiPredicate;

import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.OnKeyPress;
import rotp.core.powersystem.ability.controls.InputMethod;

/** The keys he gave Overwrite Touch himself in the core's controls. The keys themselves are for the callers to read. */
final class OwBinds {
    private static final String TOUCH = "overwrite_touch";
    private static final String HELD_UP_TO_R774 = "reality_overwrite";

    private OwBinds() {}

    private static boolean tapsTouch(Bind bind) {
        return bind.custom && bind.inputMethod == InputMethod.CLICK && bind.onKeyPress == OnKeyPress.PERFORM
                && bind.ability.abilityName().equals(TOUCH);
    }

    /**
     * A key saved for the input that was held for a world write up to R774 taps Overwrite Touch now, as the slot does. It
     * goes when another of his keys on the same button does so already.
     *
     * @return whether anything changed
     */
    static boolean renewHeld(List<Bind> binds, BiPredicate<Bind, Bind> sameKey) {
        var held = binds.stream().filter(bind -> bind.custom && bind.ability.abilityName().equals(HELD_UP_TO_R774)).toList();
        for (var bind : held) {
            if (binds.stream().anyMatch(other -> tapsTouch(other) && sameKey.test(bind, other))) {
                binds.remove(bind);
            } else {
                bind.ability = new AbilityControlsEntry(bind.ability.powerClass(), TOUCH);
                bind.inputMethod = InputMethod.CLICK;
            }
        }
        return !held.isEmpty();
    }
}
