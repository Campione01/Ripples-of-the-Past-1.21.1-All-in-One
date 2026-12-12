package rotp.addons.lonesomeme.client;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyModifier;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.powersystem.standpower.StandPower;

/**
 * While the player looks through the detached arm, the action bar says so and how to go back: Arm View's own key when
 * it has one, else the skill bar's use key with Arm View picked on it.
 */
final class ArmViewHint {
    private static final String ARM_VIEW = "lonesome_me_arm_view";
    private static boolean shown;
    private static int age;

    private ArmViewHint() {}

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        RopeArmEntity arm = mc.player != null ? RopeArmEntity.getArmOf(mc.player) : null;
        boolean viewing = arm != null && arm.isViewing() && !arm.isReturning();
        age++;
        if (LonesomeHudRules.showArmView(shown, viewing, age)) {
            mc.gui.setOverlayMessage(line(mc), false);
            age = 0;
        }
        shown = viewing;
    }

    private static Component line(Minecraft mc) {
        ClientControlScheme scheme = null;
        StandPower power = StandPower.get(mc.player);
        if (power != null && power.hasPower()) {
            scheme = AllControlSchemes.getForPowerType(power.getPowerType());
        }
        if (scheme != null) {
            for (ClientControlScheme.MoveGroup group : scheme.moveGroups.values()) {
                for (ClientControlScheme.Bind bind : group.binds) {
                    if (bind.ability != null && isArmView(bind.ability.abilityName()) && bind.input != null) {
                        return Component.translatable("rotp_lonesomeme.hud.arm_view.return_key", name(bind.input));
                    }
                }
                for (ClientControlScheme.Hotbar hotbar : group.hotbars) {
                    for (ClientControlScheme.HotbarSlot slot : hotbar.slots) {
                        if (slot.hasAbility(ARM_VIEW) && hotbar.useAbilityKey != null) {
                            return Component.translatable("rotp_lonesomeme.hud.arm_view.return_bar",
                                    name(hotbar.useAbilityKey));
                        }
                    }
                }
            }
        }
        return Component.translatable("rotp_lonesomeme.hud.arm_view.return");
    }

    private static boolean isArmView(@Nullable String ability) {
        return ability != null && (ability.equals(ARM_VIEW) || ability.endsWith(":" + ARM_VIEW));
    }

    private static Component name(ClientInputBind input) {
        KeyModifier modifier = input.getKeyModifier();
        Component key = input.getKey().keyName();
        return modifier == null || modifier == KeyModifier.NONE ? key
                : modifier.getCombinedName(input.getVanillaKey(), () -> key);
    }
}
