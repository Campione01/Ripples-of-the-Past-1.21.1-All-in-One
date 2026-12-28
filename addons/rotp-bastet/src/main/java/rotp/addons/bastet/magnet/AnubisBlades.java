package rotp.addons.bastet.magnet;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.sword.SwordSetup;

final class AnubisBlades {
    private AnubisBlades() {}

    static boolean isIron(ItemStack stack) {
        return SwordSetup.isOurs(stack) || Dwelling.of(stack) != null;
    }

    static boolean isBlade(Entity entity) {
        return entity instanceof FlyingBlade || entity instanceof LooseBlade;
    }
}
