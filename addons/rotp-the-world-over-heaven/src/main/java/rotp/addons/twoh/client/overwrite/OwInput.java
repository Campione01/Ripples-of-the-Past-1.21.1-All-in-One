package rotp.addons.twoh.client.overwrite;

import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.TwohStands;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;

import net.minecraft.client.Minecraft;

/**
 * What the core's controls say about the overwrite slot on this client. The four inputs of the slot are moveset
 * abilities the server lane registers (brief 2): touch, charge, page and wheel; the core's own control list shows them,
 * so we only ask which one is selected or held.
 */
public final class OwInput {
    /** The moveset names of the overwrite slot's four inputs (server brief 4 and 6.1). */
    static final Set<String> SLOT_ABILITIES = Set.of("overwrite_touch", "reality_overwrite", "overwrite_page",
            "overwrite_quick");

    private static final QuickWheelLatch<ClientKey> WHEEL = new QuickWheelLatch<>();

    private OwInput() {}

    /** Whether a hotbar of the core's active control scheme has the overwrite slot selected. */
    public static boolean overwriteSlotSelected() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !TwohStands.isTwoh(minecraft.player)) {
            return false;
        }
        try {
            ClientControlScheme scheme = InputHandler.getInstance().getActiveControlScheme();
            if (scheme == null) {
                return false;
            }
            for (ClientControlScheme.Hotbar hotbar : scheme.getCurGroup().hotbars) {
                ClientControlScheme.HotbarSlot slot = hotbar.getSelected();
                AbilityConditionCheck shown = slot != null ? slot.showAbility() : null;
                if (shown != null && isTwohAbility(shown.ability) && SLOT_ABILITIES.contains(name(shown.ability))) {
                    return true;
                }
            }
        }
        catch (RuntimeException e) {
            return false;
        }
        return false;
    }

    /**
     * The core pressed the quick-wheel input on this client (TwohOverwriteInputs.QuickAbility): it set the key of that
     * press as its last action key just before.
     */
    public static void quickWheelPressed() {
        WHEEL.press(InputHandler.lastActionKey);
    }

    /** The key to open the quick wheel with on this tick, once, while that key is still down; else null. */
    @Nullable
    public static ClientKey takeQuickWheel(boolean room) {
        InputHandler input = InputHandler.getInstance();
        return WHEEL.take(key -> input.isHeld(key, null), room);
    }

    private static boolean isTwohAbility(@Nullable Ability ability) {
        return ability != null && TwohStands.TWOH.equals(ability.abilityId.powerTypeId());
    }

    private static String name(Ability ability) {
        return ability.abilityId.nameInMoveset();
    }
}
