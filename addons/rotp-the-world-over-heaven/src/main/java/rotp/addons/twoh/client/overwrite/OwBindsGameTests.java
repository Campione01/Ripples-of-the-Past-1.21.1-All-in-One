package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.KeyActiveType;
import rotp.core.powersystem.ability.controls.InputMethod;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwBindsGameTests {
    private static final String BATCH = "twoh_own_keys";

    private OwBindsGameTests() {}

    /** Up to R774 a world write was held on an input of its own. A key saved for that taps now, as the slot does. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aKeySavedForTheRemovedHoldTapsNow(GameTestHelper helper) {
        var held = own("reality_overwrite", InputMethod.HOLD, KeyActiveType.ALWAYS);
        var beside = own("reality_overwrite", InputMethod.HOLD, KeyActiveType.INSIDE_HUD);
        var touch = own("overwrite_touch", InputMethod.CLICK, KeyActiveType.INSIDE_HUD);
        var page = own("overwrite_page", InputMethod.CLICK, KeyActiveType.INSIDE_HUD);
        var keys = Map.of(held, "G", beside, "H", touch, "H", page, "G");
        var binds = new ArrayList<>(List.of(page, held, beside, touch));
        helper.assertTrue(OwBinds.renewHeld(binds, (one, other) -> keys.get(one).equals(keys.get(other))),
                "The key saved for the removed input stayed dead");
        helper.assertTrue(binds.equals(List.of(page, held, touch)), "A key that taps already must not stand there twice");
        helper.assertTrue(held.ability.equals(touch.ability) && held.inputMethod == InputMethod.CLICK && held.custom
                && held.activeType == KeyActiveType.ALWAYS && page.ability.abilityName().equals("overwrite_page"),
                "The key must tap Overwrite Touch wherever it worked before: " + held.ability);
        helper.assertFalse(OwBinds.renewHeld(binds, (one, other) -> false), "Nothing is left to change, so nothing is saved");
        helper.succeed();
    }

    // Without a key: the client's key classes do not load on this server.
    private static Bind own(String ability, InputMethod method, KeyActiveType active) {
        var bind = new Bind(null, method, new AbilityControlsEntry(PowerClass.STAND, ability));
        bind.custom = true;
        bind.activeType = active;
        return bind;
    }
}
