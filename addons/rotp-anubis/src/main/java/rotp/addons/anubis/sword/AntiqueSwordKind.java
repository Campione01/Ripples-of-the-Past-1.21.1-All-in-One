package rotp.addons.anubis.sword;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HandTime;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordPart;

/** Our own blade: only the hand that pulls it out of its scabbard has drawn it. */
final class AntiqueSwordKind implements HostKind {
    @Override
    public boolean includes(ItemStack stack) {
        return stack.getItem() instanceof AntiqueSwordItem;
    }

    @Override
    public boolean isDrawn(LivingEntity holder, InteractionHand hand, ItemStack stack, HandTime time) {
        return time.awake() && isBare(stack);
    }

    @Override
    public boolean hasScabbard() {
        return true;
    }

    @Override
    public boolean isBare(ItemStack stack) {
        return AntiqueSwordState.of(stack).bare();
    }

    @Override
    public void setBare(ItemStack stack, boolean bare) {
        AntiqueSwordState.of(stack).withBare(bare).writeTo(stack);
    }

    @Override
    public SwordPart part(ItemStack stack) {
        return AntiqueSwordItem.part(stack);
    }

    @Override
    public ItemStack breakOff(ItemStack stack) {
        AntiqueSwordState state = AntiqueSwordState.of(stack);
        if (state.broken()) {
            return ItemStack.EMPTY;
        }
        ItemStack point = SwordSetup.POINT.toStack();
        AntiqueSwordState.NEW.withRust(state.rustStage()).writeTo(point);
        state.withBroken(true).writeTo(stack);
        return point;
    }

    @Override
    public boolean rust(ItemStack stack) {
        return AntiqueSwordState.rustFurther(stack);
    }
}
