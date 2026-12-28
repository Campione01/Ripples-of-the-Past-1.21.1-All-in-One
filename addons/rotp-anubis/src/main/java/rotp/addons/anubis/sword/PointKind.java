package rotp.addons.anubis.sword;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HandTime;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.host.Hosts;

/** The broken-off half of our blade: without a scabbard, so it is out as soon as somebody holds it on purpose. */
final class PointKind implements HostKind {
    @Override
    public boolean includes(ItemStack stack) {
        return stack.getItem() instanceof PointItem;
    }

    @Override
    public boolean isDrawn(LivingEntity holder, InteractionHand hand, ItemStack stack, HandTime time) {
        return Hosts.ORDINARY.isDrawn(holder, hand, stack, time);
    }

    @Override
    public SwordPart part(ItemStack stack) {
        return SwordPart.POINT;
    }

    @Override
    public boolean rust(ItemStack stack) {
        return AntiqueSwordState.rustFurther(stack);
    }
}
