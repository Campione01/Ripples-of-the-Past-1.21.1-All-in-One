package rotp.addons.anubis.strike;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.UseAnim;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;

/** The moment in which somebody is about to strike and stands open to whoever is faster. */
final class WindUps {
    private WindUps() {}

    static boolean isWindingUp(LivingEntity being) {
        return isBeginning(LivingComponentAction.getCurEntityAction(being))
                || isBeginning(LivingComponentAction.getCurEntityAction(being, PowerClass.STAND))
                || being.isUsingItem() && draws(being.getUseItem().getUseAnimation())
                || being instanceof Creeper creeper && creeper.getSwellDir() > 0;
    }

    private static boolean isBeginning(@Nullable EntityActionInstance action) {
        return action != null && !action.isOver()
                && (action.getPhase() == ActionPhase.BUTTON_CHARGE || action.getPhase() == ActionPhase.WINDUP);
    }

    private static boolean draws(UseAnim animation) {
        return animation == UseAnim.BOW || animation == UseAnim.CROSSBOW || animation == UseAnim.SPEAR;
    }
}
