package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;

final class FireworkReturn {
    private FireworkReturn() {}

    @Nullable
    static ItemStack launch(ReturnContext context, ItemStack stack) {
        var pos = context.origin();
        boolean aimed = context.target() != null;
        FireworkRocketEntity rocket = new FireworkRocketEntity(context.level(), stack, context.creator(), pos.x, pos.y, pos.z, aimed);
        if (aimed) {
            var aim = context.aim();
            rocket.shoot(aim.x, aim.y, aim.z, 1.6F, 1.0F);
        }
        return context.level().addFreshEntity(rocket) ? ItemStack.EMPTY : null;
    }
}
