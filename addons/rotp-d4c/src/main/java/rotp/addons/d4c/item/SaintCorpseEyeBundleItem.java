package rotp.addons.d4c.item;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CCorpseRegistry;

public final class SaintCorpseEyeBundleItem extends SaintCorpseItem {
    public SaintCorpseEyeBundleItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        SaintCorpsePartItem.appendCorpseTooltip(getDescriptionId(), tooltip);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResultHolder.success(stack);
        if (!D4CCorpseRegistry.get(serverPlayer.server).splitEyes(serverPlayer, hand)) {
            player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.eye_bundle_invalid"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.eye_bundle_split"), true);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return D4CConfig.absorbTicks();
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        return SaintCorpsePartItem.finishAbsorbing(stack, entity);
    }
}
