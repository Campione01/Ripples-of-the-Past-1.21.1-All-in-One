package rotp.addons.d4c;

import java.util.List;

import rotp.addons.d4c.item.SaintCorpseItem;
import rotp.addons.d4c.item.SaintCorpsePartItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class SaintCorpseHeartItem extends SaintCorpseItem {
    public SaintCorpseHeartItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    // R773 absorption, as the other parts
    @Override
    public net.minecraft.world.InteractionResultHolder<ItemStack> use(
            net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player player,
            net.minecraft.world.InteractionHand hand) {
        return SaintCorpsePartItem.startAbsorbing(player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack, net.minecraft.world.entity.LivingEntity entity) {
        return D4CConfig.absorbTicks();
    }

    @Override
    public net.minecraft.world.item.UseAnim getUseAnimation(ItemStack stack) {
        return net.minecraft.world.item.UseAnim.BOW;
    }

    @Override
    public ItemStack finishUsingItem(
            ItemStack stack,
            net.minecraft.world.level.Level level,
            net.minecraft.world.entity.LivingEntity entity) {
        return SaintCorpsePartItem.finishAbsorbing(stack, entity);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Item.TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        // same layout as the other parts (1.16 shared one item class)
        SaintCorpsePartItem.appendCorpseTooltip(
                getDescriptionId(), tooltip);
    }
}
