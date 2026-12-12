package rotp.addons.spin.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class StoneSphereItem extends SteelBallItem {
    public StoneSphereItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flags) {
        tooltip.add(Component.translatable("item.rotp_spin.stone_sphere.desc").withStyle(ChatFormatting.GRAY));
    }
}
