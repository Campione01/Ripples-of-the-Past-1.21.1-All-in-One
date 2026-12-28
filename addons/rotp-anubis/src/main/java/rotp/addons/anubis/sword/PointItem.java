package rotp.addons.anubis.sword;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.grip.Grips;

/** The broken-off half of our blade, with Anubis in it or plain steel. In the hand it stabs; drawn back and let go it flies. */
public final class PointItem extends Item {
    private static final int LONGEST_USE_TICKS = 72000;
    /** As for a trident: a mere click does not throw it away. */
    private static final int LEAST_DRAWN_BACK_TICKS = 10;

    PointItem() {
        super(new Item.Properties().stacksTo(1).component(AntiqueSwordState.TYPE, AntiqueSwordState.NEW));
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        return Edge.inHand(SwordPart.POINT, AntiqueSwordState.of(stack).rustStage());
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    @Override
    public boolean canGrindstoneRepair(ItemStack stack) {
        return AntiqueSwordState.of(stack).rustStage() > 0;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return LONGEST_USE_TICKS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int ticksLeft) {
        if (!level.isClientSide() && LONGEST_USE_TICKS - ticksLeft >= LEAST_DRAWN_BACK_TICKS) {
            Grips.throwPoint(user, user.getUsedItemHand(), user.getLookAngle(), null);
        }
    }

    /** As the sword itself: it would be lost with its box. */
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || AntiqueSwordItem.risesAnew(oldStack, newStack);
    }
}
